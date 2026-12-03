package com.credi.store.application;

import com.credi.audit.AuditLogService;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.validation.InputValidation;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.application.dto.ProductItemResponse;
import com.credi.store.application.dto.SaveProductRequest;
import com.credi.store.domain.model.ProductStatus;
import com.credi.store.domain.model.ProductoServicio;
import com.credi.store.domain.repository.ProductoServicioRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Application service managing store-scoped catalog products, pricing rules, and image uploads.
 */
@Service
public class ProductCatalogService {

    private static final long MAX_IMAGE_BYTES = 2L * 1024L * 1024L;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern DATA_IMAGE_PREFIX = Pattern.compile(
            "^data:image/(png|jpeg|jpg);base64,", Pattern.CASE_INSENSITIVE);

    private final ProductoServicioRepository productoRepository;
    private final AuditLogService auditLogService;

    /**
     * Constructs the store catalog application service.
     *
     * @param productoRepository store catalog product repository
     * @param auditLogService sanitized audit trail service
     */
    public ProductCatalogService(
            ProductoServicioRepository productoRepository,
            AuditLogService auditLogService) {
        this.productoRepository = Objects.requireNonNull(
                productoRepository, "ProductoServicioRepository must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
    }

    /**
     * Lists catalog products belonging to the authenticated store tenant.
     *
     * @param search optional search term matching code, description, brand, or supplier
     * @param category optional category filter
     * @param includeInactive whether {@code BAJA} items are included when {@code status} is omitted
     * @return filtered store product DTOs ordered by code
     */
    @Transactional(readOnly = true)
    public List<ProductItemResponse> listProducts(String search, String category, boolean includeInactive) {
        return listProducts(search, category, includeInactive, null);
    }

    /**
     * Lists catalog products belonging to the authenticated store tenant with optional status filter.
     *
     * @param search optional search term matching code, description, brand, or supplier
     * @param category optional category filter
     * @param includeInactive whether {@code BAJA} items are included when {@code status} is {@code null}
     * @param status optional exact {@link ProductStatus} filter ({@code ACTIVO}, {@code AGOTADO}, or {@code BAJA})
     * @return filtered store product DTOs ordered by code
     */
    @Transactional(readOnly = true)
    public List<ProductItemResponse> listProducts(
            String search,
            String category,
            boolean includeInactive,
            ProductStatus status) {
        UUID storeId = TenantContext.requireStoreId(null);
        String normalizedSearch = search != null && !search.isBlank()
                ? normalizeText(search)
                : null;
        String normalizedCat = category != null && !category.isBlank() && !"Todos".equalsIgnoreCase(category.trim())
                ? normalizeText(category)
                : null;

        return productoRepository.findByStoreIdOrderByCodigoAsc(storeId).stream()
                .filter(p -> matchesStatusFilter(p, includeInactive, status))
                .filter(p -> normalizedCat == null || normalizeText(p.getCategoria()).equals(normalizedCat))
                .filter(p -> normalizedSearch == null
                        || normalizeText(p.getCodigo()).contains(normalizedSearch)
                        || normalizeText(p.getDescripcion()).contains(normalizedSearch)
                        || (p.getMarca() != null
                        && normalizeText(p.getMarca()).contains(normalizedSearch))
                        || (p.getProveedor() != null
                        && normalizeText(p.getProveedor()).contains(normalizedSearch)))
                .map(this::toDto)
                .toList();
    }

    private boolean matchesStatusFilter(
            ProductoServicio product,
            boolean includeInactive,
            ProductStatus status) {
        if (status != null) {
            return product.getEstado() == status;
        }
        return includeInactive || product.getEstado() != ProductStatus.BAJA;
    }

    /**
     * Creates a new catalog product within the authenticated store enforcing pricing invariants.
     *
     * @param request product creation payload
     * @return persisted product DTO
     * @throws BusinessRuleViolationException if pricing or duplicate code rules fail
     */
    @Transactional
    public ProductItemResponse createProduct(SaveProductRequest request) {
        UUID storeId = TenantContext.requireStoreId(null);
        String code = InputValidation.requireValidProductCode(request.code()).toUpperCase(Locale.ROOT);
        if (productoRepository.existsByStoreIdAndCodigoIgnoreCase(storeId, code)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_PRODUCT_CODE",
                    "Ya existe un producto registrado con el código " + code + " en tu tienda.");
        }

        validateSafeCatalogFields(request);
        validatePriceScale(request.cashPrice(), request.creditPrice());
        BigDecimal cashPrice = request.cashPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal creditPrice = request.creditPrice().setScale(2, RoundingMode.HALF_UP);
        validatePrices(cashPrice, creditPrice);

        boolean allowsSingle = request.allowsSinglePayment() == null || request.allowsSinglePayment();
        boolean allowsInstallments = Boolean.TRUE.equals(request.allowsInstallments());
        if (!allowsSingle && !allowsInstallments) {
            throw new BusinessRuleViolationException(
                    "MODALITY_REQUIRED",
                    "El producto debe permitir al menos una modalidad de crédito.");
        }
        String imageUrl = validateAndNormalizeImageUrl(request.imageUrl());

        ProductoServicio entity = new ProductoServicio(
                storeId,
                code,
                request.description().trim(),
                trimToNull(request.brand()),
                trimToNull(request.provider()),
                request.category().trim(),
                request.unitOfMeasure().trim(),
                imageUrl,
                cashPrice,
                creditPrice,
                allowsSingle,
                allowsInstallments,
                ProductStatus.ACTIVO);
        ProductoServicio saved = productoRepository.save(entity);

        auditLogService.logCurrent(
                "CREAR_PRODUCTO",
                "PRODUCTO_SERVICIO",
                saved.getIdProducto(),
                Map.of(
                        "codigo", saved.getCodigo(),
                        "precioContado", saved.getPrecioContado(),
                        "precioCredito", saved.getPrecioCredito()));

        return toDto(saved);
    }

    /**
     * Updates an existing catalog product after verifying strict store tenant ownership.
     *
     * @param productId product UUID
     * @param request updated product fields
     * @return updated product DTO
     * @throws ResourceNotFoundException if the product does not exist
     * @throws BusinessRuleViolationException if code uniqueness or pricing rules fail
     */
    @Transactional
    public ProductItemResponse updateProduct(UUID productId, SaveProductRequest request) {
        ProductoServicio product = loadOwnedProduct(productId);
        String newCode = InputValidation.requireValidProductCode(request.code()).toUpperCase(Locale.ROOT);
        if (!product.getCodigo().equalsIgnoreCase(newCode)
                && productoRepository.existsByStoreIdAndCodigoIgnoreCase(product.getStoreId(), newCode)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_PRODUCT_CODE",
                    "Ya existe otro producto con el código " + newCode + " en tu tienda.");
        }

        validateSafeCatalogFields(request);
        validatePriceScale(request.cashPrice(), request.creditPrice());
        BigDecimal cashPrice = request.cashPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal creditPrice = request.creditPrice().setScale(2, RoundingMode.HALF_UP);
        validatePrices(cashPrice, creditPrice);

        boolean allowsSingle = request.allowsSinglePayment() == null || request.allowsSinglePayment();
        boolean allowsInstallments = Boolean.TRUE.equals(request.allowsInstallments());
        if (!allowsSingle && !allowsInstallments) {
            throw new BusinessRuleViolationException(
                    "MODALITY_REQUIRED",
                    "El producto debe permitir al menos una modalidad de crédito.");
        }

        product.setCodigo(newCode);
        product.setDescripcion(request.description().trim());
        product.setMarca(trimToNull(request.brand()));
        product.setProveedor(trimToNull(request.provider()));
        product.setCategoria(request.category().trim());
        product.setUnidadMedida(request.unitOfMeasure().trim());
        if (request.imageUrl() != null) {
            product.setImagenUrl(validateAndNormalizeImageUrl(request.imageUrl()));
        }
        product.setPrecioContado(cashPrice);
        product.setPrecioCredito(creditPrice);
        product.setPermitePagoUnico(allowsSingle);
        product.setPermiteCuotas(allowsInstallments);

        ProductoServicio saved = productoRepository.save(product);
        auditLogService.logCurrent(
                "ACTUALIZAR_PRODUCTO",
                "PRODUCTO_SERVICIO",
                saved.getIdProducto(),
                Map.of(
                        "codigo", saved.getCodigo(),
                        "precioContado", saved.getPrecioContado(),
                        "precioCredito", saved.getPrecioCredito()));
        return toDto(saved);
    }

    /**
     * Updates a catalog product's availability status across {@code ACTIVO}, {@code AGOTADO}, and {@code BAJA}.
     *
     * @param productId product UUID
     * @param status target availability status
     * @return updated product DTO
     * @throws ResourceNotFoundException if the product does not exist
     */
    @Transactional
    public ProductItemResponse updateProductStatus(UUID productId, ProductStatus status) {
        Objects.requireNonNull(status, "ProductStatus must not be null.");
        ProductoServicio product = loadOwnedProduct(productId);
        product.setEstado(status);
        ProductoServicio saved = productoRepository.save(product);

        auditLogService.logCurrent(
                "CAMBIAR_ESTADO_PRODUCTO",
                "PRODUCTO_SERVICIO",
                saved.getIdProducto(),
                Map.of("codigo", saved.getCodigo(), "estado", status.name()));
        return toDto(saved);
    }

    /**
     * Validates PNG/JPG magic bytes (max 2 MB) and saves the image as a base64 data URI.
     *
     * @param productId product UUID
     * @param file uploaded multipart image file
     * @return updated product DTO carrying the stored {@code imageUrl}
     * @throws ResourceNotFoundException if the product does not exist
     * @throws BusinessRuleViolationException if the file is empty, exceeds 2 MB, or is not PNG/JPG
     */
    @Transactional
    public ProductItemResponse uploadProductImage(UUID productId, MultipartFile file) {
        ProductoServicio product = loadOwnedProduct(productId);
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleViolationException(
                    "EMPTY_IMAGE", "Debes seleccionar un archivo de imagen JPG o PNG.");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new BusinessRuleViolationException(
                    "FILE_TOO_LARGE", "La imagen supera el límite máximo permitido de 2 MB.");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessRuleViolationException(
                    "IMAGE_READ_ERROR", "No se pudo leer el archivo de imagen enviado.");
        }

        String mimeType = detectImageMimeType(bytes);
        if (mimeType == null) {
            throw new BusinessRuleViolationException(
                    "INVALID_IMAGE_FORMAT",
                    "Formato no admitido. Solo se permiten imágenes válidas JPG o PNG.");
        }

        String dataUri = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
        product.setImagenUrl(dataUri);
        ProductoServicio saved = productoRepository.save(product);

        auditLogService.logCurrent(
                "SUBIR_IMAGEN_PRODUCTO",
                "PRODUCTO_SERVICIO",
                saved.getIdProducto(),
                Map.of("codigo", saved.getCodigo(), "mimeType", mimeType, "sizeBytes", bytes.length));
        return toDto(saved);
    }

    private ProductoServicio loadOwnedProduct(UUID productId) {
        ProductoServicio product = productoRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Producto no encontrado."));
        TenantContext.requireStoreOwnership(product.getStoreId());
        return product;
    }

    private void validateSafeCatalogFields(SaveProductRequest request) {
        rejectHtmlTags(request.description(), "descripción");
        rejectHtmlTags(request.brand(), "marca");
        rejectHtmlTags(request.provider(), "proveedor");
        rejectHtmlTags(request.category(), "categoría");
    }

    private void rejectHtmlTags(String value, String fieldLabel) {
        if (value != null && HTML_TAG_PATTERN.matcher(value).find()) {
            throw new BusinessRuleViolationException(
                    "INVALID_TEXT_CONTENT",
                    "El campo " + fieldLabel + " no puede contener etiquetas HTML.");
        }
    }

    private void validatePriceScale(BigDecimal rawCashPrice, BigDecimal rawCreditPrice) {
        if (rawCashPrice == null || rawCreditPrice == null) {
            return;
        }
        if (rawCashPrice.scale() > 2 || rawCreditPrice.scale() > 2) {
            throw new BusinessRuleViolationException(
                    "INVALID_PRICE_PRECISION",
                    "Los precios admiten como máximo 2 decimales.");
        }
    }

    private void validatePrices(BigDecimal cashPrice, BigDecimal creditPrice) {
        if (cashPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException(
                    "INVALID_CASH_PRICE", "El precio al contado debe ser mayor a 0.00.");
        }
        if (creditPrice.compareTo(cashPrice) < 0) {
            throw new BusinessRuleViolationException(
                    "INVALID_CREDIT_PRICE",
                    "El precio a crédito (" + creditPrice
                            + ") debe ser mayor o igual al precio al contado (" + cashPrice + ").");
        }
    }

    private String detectImageMimeType(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && (bytes[1] & 0xFF) == 0x50
                && (bytes[2] & 0xFF) == 0x4E
                && (bytes[3] & 0xFF) == 0x47
                && (bytes[4] & 0xFF) == 0x0D
                && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A
                && (bytes[7] & 0xFF) == 0x0A) {
            return "image/png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    private String validateAndNormalizeImageUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.contains("..") || trimmed.contains("\\")) {
            throw new BusinessRuleViolationException(
                    "INVALID_IMAGE_URL",
                    "La URL de imagen no es segura o tiene un formato no permitido.");
        }
        if (lower.startsWith("/assets/products/") || lower.startsWith("/uploads/")) {
            return trimmed;
        }
        var matcher = DATA_IMAGE_PREFIX.matcher(trimmed);
        if (matcher.find()) {
            String base64Payload = trimmed.substring(matcher.end()).trim();
            if (base64Payload.isEmpty()) {
                throw new BusinessRuleViolationException(
                        "INVALID_IMAGE_CONTENT",
                        "La imagen Base64 está vacía.");
            }
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(base64Payload);
            } catch (IllegalArgumentException ex) {
                throw new BusinessRuleViolationException(
                        "INVALID_IMAGE_CONTENT",
                        "La imagen Base64 tiene un formato inválido.");
            }
            if (bytes.length > MAX_IMAGE_BYTES) {
                throw new BusinessRuleViolationException(
                        "IMAGE_TOO_LARGE",
                        "La imagen supera el límite máximo permitido de 2 MB.");
            }
            String detectedMime = detectImageMimeType(bytes);
            if (detectedMime == null) {
                throw new BusinessRuleViolationException(
                        "INVALID_IMAGE_CONTENT",
                        "El contenido de la imagen no corresponde a un PNG o JPG válido.");
            }
            return "data:" + detectedMime + ";base64," + Base64.getEncoder().encodeToString(bytes);
        }
        throw new BusinessRuleViolationException(
                "INVALID_IMAGE_URL",
                "La URL de imagen debe ser /assets/products/..., /uploads/... o data:image/(png|jpeg|jpg);base64.");
    }

    private String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private ProductItemResponse toDto(ProductoServicio entity) {
        return new ProductItemResponse(
                entity.getIdProducto(),
                entity.getStoreId(),
                entity.getCodigo(),
                entity.getDescripcion(),
                entity.getMarca(),
                entity.getProveedor(),
                entity.getCategoria(),
                entity.getUnidadMedida(),
                entity.getImagenUrl(),
                entity.getPrecioContado(),
                entity.getPrecioCredito(),
                entity.isPermitePagoUnico(),
                entity.isPermiteCuotas(),
                entity.getEstado());
    }
}
