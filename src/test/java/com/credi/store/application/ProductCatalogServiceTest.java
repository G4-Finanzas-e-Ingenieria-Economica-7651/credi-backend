package com.credi.store.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.application.dto.ProductItemResponse;
import com.credi.store.application.dto.SaveProductRequest;
import com.credi.store.domain.model.ProductStatus;
import com.credi.store.domain.model.ProductoServicio;
import com.credi.store.domain.repository.ProductoServicioRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * Unit tests for {@link ProductCatalogService} covering CRUD, pricing invariants,
 * tenant ownership, image magic-byte validation, and filtering.
 */
@ExtendWith(MockitoExtension.class)
class ProductCatalogServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock
    private ProductoServicioRepository productoRepository;

    @Mock
    private AuditLogService auditLogService;

    private ProductCatalogService productCatalogService;

    @BeforeEach
    void setUp() {
        productCatalogService = new ProductCatalogService(productoRepository, auditLogService);
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_A, null, "admin@store.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for product creation, updates, status toggles, and image uploads.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that a valid product with creditPrice >= cashPrice is persisted and audited.
         */
        @Test
        void createProductPersistsValidProduct() {
            // Arrange
            SaveProductRequest request = new SaveProductRequest(
                    "aba-001", "Arroz Extra 5kg", "Costeno", "Distribuidora Sur",
                    "Abarrotes", "BOLSA", new BigDecimal("22.50"), new BigDecimal("24.00"),
                    true, true);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-001")).thenReturn(false);
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            ProductItemResponse response = productCatalogService.createProduct(request);

            // Assert
            assertThat(response.code()).isEqualTo("ABA-001");
            assertThat(response.cashPrice()).isEqualByComparingTo("22.50");
            assertThat(response.creditPrice()).isEqualByComparingTo("24.00");
            verify(auditLogService).logCurrent(
                    eq("CREAR_PRODUCTO"), eq("PRODUCTO_SERVICIO"), any(), any());
        }

        /**
         * Verifies updating a product and toggling its status update fields and log audit entries.
         */
        @Test
        void updateProductAndStatusPersistChanges() {
            // Arrange
            UUID productId = UUID.randomUUID();
            ProductoServicio existing = new ProductoServicio(
                    STORE_A, "ABA-001", "Arroz 5kg", "Costeno", null, "Abarrotes", "BOLSA",
                    null, new BigDecimal("22.50"), new BigDecimal("24.00"), true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(existing, "idProducto", productId);
            SaveProductRequest updateReq = new SaveProductRequest(
                    "ABA-002", "Arroz Extra 5kg", "Costeno", "Norte",
                    "Abarrotes", "BOLSA", new BigDecimal("23.00"), new BigDecimal("25.00"),
                    true, false);

            when(productoRepository.findById(productId)).thenReturn(Optional.of(existing));
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-002")).thenReturn(false);
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            ProductItemResponse updated = productCatalogService.updateProduct(productId, updateReq);
            ProductItemResponse outOfStock = productCatalogService.updateProductStatus(
                    productId, ProductStatus.AGOTADO);
            ProductItemResponse deactivated = productCatalogService.updateProductStatus(productId, ProductStatus.BAJA);
            ProductItemResponse reactivated = productCatalogService.updateProductStatus(
                    productId, ProductStatus.ACTIVO);

            // Assert
            assertThat(updated.code()).isEqualTo("ABA-002");
            assertThat(updated.creditPrice()).isEqualByComparingTo("25.00");
            assertThat(updated.allowsInstallments()).isFalse();
            assertThat(outOfStock.status()).isEqualTo(ProductStatus.AGOTADO);
            assertThat(deactivated.status()).isEqualTo(ProductStatus.BAJA);
            assertThat(reactivated.status()).isEqualTo(ProductStatus.ACTIVO);
        }

        /**
         * Verifies PNG and JPEG image uploads validate magic bytes and store base64 data URIs.
         */
        @Test
        void uploadProductImageAcceptsValidPngAndJpeg() {
            // Arrange
            UUID productId = UUID.randomUUID();
            ProductoServicio product = new ProductoServicio(
                    STORE_A, "ABA-001", "Arroz", null, null, "Abarrotes", "BOLSA",
                    null, new BigDecimal("10.00"), new BigDecimal("10.50"), true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);
            byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01};
            byte[] jpgBytes = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
            MockMultipartFile pngFile = new MockMultipartFile("file", "img.png", "image/png", pngBytes);
            MockMultipartFile jpgFile = new MockMultipartFile("file", "img.jpg", "image/jpeg", jpgBytes);
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            ProductItemResponse pngRes = productCatalogService.uploadProductImage(productId, pngFile);
            ProductItemResponse jpgRes = productCatalogService.uploadProductImage(productId, jpgFile);

            // Assert
            assertThat(pngRes.imageUrl()).startsWith("data:image/png;base64,");
            assertThat(jpgRes.imageUrl()).startsWith("data:image/jpeg;base64,");
        }

        /**
         * Verifies createProduct and updateProduct accept safe local paths and validated Base64 PNG/JPG URIs.
         */
        @Test
        void createAndUpdateProductPersistSafeImageUrls() {
            // Arrange
            UUID productId = UUID.randomUUID();
            byte[] validPng = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01};
            String pngDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(validPng);
            ProductoServicio existing = new ProductoServicio(
                    STORE_A, "ABA-022", "Azucar rubia", "Cartavio", null, "Abarrotes", "Bolsa",
                    "/assets/products/azucar-rubia.jpg", new BigDecimal("4.20"), new BigDecimal("4.50"),
                    true, false, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(existing, "idProducto", productId);
            SaveProductRequest createReq = new SaveProductRequest(
                    "ABA-030", "Lentejas bebe x Kg", "Costeno", null, "Abarrotes", "Kg",
                    new BigDecimal("9.00"), new BigDecimal("9.50"), true, true,
                    "/uploads/lentejas-bebe.jpg");
            SaveProductRequest updateReq = new SaveProductRequest(
                    "ABA-022", "Azucar rubia", "Cartavio", null, "Abarrotes", "Bolsa",
                    new BigDecimal("4.20"), new BigDecimal("4.50"), true, false,
                    pngDataUri);

            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-030")).thenReturn(false);
            when(productoRepository.findById(productId)).thenReturn(Optional.of(existing));
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            ProductItemResponse created = productCatalogService.createProduct(createReq);
            ProductItemResponse updated = productCatalogService.updateProduct(productId, updateReq);

            // Assert
            assertThat(created.imageUrl()).isEqualTo("/uploads/lentejas-bebe.jpg");
            assertThat(updated.imageUrl()).isEqualTo(pngDataUri);
        }
    }

    /**
     * Error-path tests for pricing invariants, duplicate codes, invalid uploads, and cross-tenant isolation.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that creditPrice less than cashPrice and non-positive cashPrice are rejected.
         */
        @Test
        void createProductRejectsCreditPriceBelowCashPriceAndNonPositiveCashPrice() {
            // Arrange
            SaveProductRequest belowCash = new SaveProductRequest(
                    "ABA-002", "Aceite Vegetal 1L", "Primor", null, "Abarrotes", "BOTELLA",
                    new BigDecimal("12.00"), new BigDecimal("11.50"), true, false);
            SaveProductRequest zeroCash = new SaveProductRequest(
                    "ABA-003", "Azucar", null, null, "Abarrotes", "KG",
                    BigDecimal.ZERO, new BigDecimal("5.00"), true, false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(any(), any())).thenReturn(false);

            // Act
            Throwable belowThrown = catchThrowable(() -> productCatalogService.createProduct(belowCash));
            Throwable zeroCashThrown = catchThrowable(() -> productCatalogService.createProduct(zeroCash));

            // Assert
            assertThat(belowThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("crédito");
            assertThat(zeroCashThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_CASH_PRICE");
        }

        /**
         * Verifies invalid product codes (too short or containing invalid characters) are rejected.
         */
        @Test
        void createProductRejectsInvalidCodeFormat() {
            // Arrange
            SaveProductRequest shortCode = new SaveProductRequest(
                    "A", "Arroz", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.00"), new BigDecimal("5.50"), true, false);
            SaveProductRequest badCharsCode = new SaveProductRequest(
                    "ELE 001!", "Licuadora", null, null, "Otros", "Unidad",
                    new BigDecimal("225.00"), new BigDecimal("240.00"), true, true);

            // Act
            Throwable shortThrown = catchThrowable(() -> productCatalogService.createProduct(shortCode));
            Throwable badCharsThrown = catchThrowable(() -> productCatalogService.createProduct(badCharsCode));

            // Assert
            assertThat(shortThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PRODUCT_CODE");
            assertThat(badCharsThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PRODUCT_CODE");
        }

        /**
         * Verifies duplicate product codes and disabled payment modalities are rejected.
         */
        @Test
        void createProductRejectsDuplicateCodeAndNoModalities() {
            // Arrange
            SaveProductRequest dupReq = new SaveProductRequest(
                    "ABA-001", "Arroz", null, null, "Abarrotes", "BOLSA",
                    new BigDecimal("10.00"), new BigDecimal("10.00"), true, false);
            SaveProductRequest noModalityReq = new SaveProductRequest(
                    "ABA-003", "Azucar 1kg", null, null, "Abarrotes", "BOLSA",
                    new BigDecimal("5.00"), new BigDecimal("5.50"), false, false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-001")).thenReturn(true);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-003")).thenReturn(false);

            // Act
            Throwable dupThrown = catchThrowable(() -> productCatalogService.createProduct(dupReq));
            Throwable modThrown = catchThrowable(() -> productCatalogService.createProduct(noModalityReq));

            // Assert
            assertThat(dupThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("ABA-001");
            assertThat(modThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("modalidad");
        }

        /**
         * Verifies invalid image uploads (empty, oversized, invalid magic bytes, IO failure) are rejected.
         */
        @Test
        void uploadProductImageRejectsEmptyOversizedInvalidFormatAndIoError() throws IOException {
            // Arrange
            UUID productId = UUID.randomUUID();
            ProductoServicio product = new ProductoServicio(
                    STORE_A, "ABA-001", "Arroz", null, null, "Abarrotes", "BOLSA",
                    null, new BigDecimal("10.00"), new BigDecimal("10.50"), true, true, ProductStatus.ACTIVO);
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            MockMultipartFile emptyFile = new MockMultipartFile("file", new byte[0]);
            MultipartFile hugeFile = mock(MultipartFile.class);
            when(hugeFile.isEmpty()).thenReturn(false);
            when(hugeFile.getSize()).thenReturn(3L * 1024L * 1024L);
            MockMultipartFile textFile = new MockMultipartFile("file", "bad.txt", "text/plain", "hello".getBytes());
            MultipartFile ioErrorFile = mock(MultipartFile.class);
            when(ioErrorFile.isEmpty()).thenReturn(false);
            when(ioErrorFile.getSize()).thenReturn(10L);
            when(ioErrorFile.getBytes()).thenThrow(new IOException("disk"));

            // Act
            Throwable emptyThrown = catchThrowable(
                    () -> productCatalogService.uploadProductImage(productId, emptyFile));
            Throwable hugeThrown = catchThrowable(
                    () -> productCatalogService.uploadProductImage(productId, hugeFile));
            Throwable formatThrown = catchThrowable(
                    () -> productCatalogService.uploadProductImage(productId, textFile));
            Throwable ioThrown = catchThrowable(() -> productCatalogService.uploadProductImage(productId, ioErrorFile));

            // Assert
            assertThat(emptyThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EMPTY_IMAGE");
            assertThat(hugeThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "FILE_TOO_LARGE");
            assertThat(formatThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_FORMAT");
            assertThat(ioThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "IMAGE_READ_ERROR");
        }

        /**
         * Verifies cross-tenant product updates and missing products are rejected.
         */
        @Test
        void updateProductRejectsCrossTenantAndMissingProduct() {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            UUID otherStoreProdId = UUID.randomUUID();
            ProductoServicio otherProduct = new ProductoServicio(
                    STORE_B, "ABA-999", "Other", null, null, "Abarrotes", "BOLSA",
                    null, new BigDecimal("5.00"), new BigDecimal("5.50"), true, false, ProductStatus.ACTIVO);
            SaveProductRequest req = new SaveProductRequest(
                    "ABA-999", "Other", null, null, "Abarrotes", "BOLSA",
                    new BigDecimal("5.00"), new BigDecimal("5.50"), true, false);
            when(productoRepository.findById(unknownId)).thenReturn(Optional.empty());
            when(productoRepository.findById(otherStoreProdId)).thenReturn(Optional.of(otherProduct));

            // Act
            Throwable notFoundThrown = catchThrowable(() -> productCatalogService.updateProduct(unknownId, req));
            Throwable crossTenantThrown = catchThrowable(
                    () -> productCatalogService.updateProduct(otherStoreProdId, req));

            // Assert
            assertThat(notFoundThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies unsafe imageUrls, update duplicate codes, and update missing modalities are rejected.
         */
        @Test
        void rejectsUnsafeImageUrlsAndUpdateDuplicateCodeOrMissingModality() {
            // Arrange
            UUID productId = UUID.randomUUID();
            ProductoServicio existing = new ProductoServicio(
                    STORE_A, "ABA-001", "Arroz", null, null, "Abarrotes", "Bolsa",
                    null, new BigDecimal("20.00"), new BigDecimal("21.00"), true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(existing, "idProducto", productId);
            SaveProductRequest jsUrlReq = new SaveProductRequest(
                    "ABA-090", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), true, false, "javascript:alert(1)");
            SaveProductRequest svgDataReq = new SaveProductRequest(
                    "ABA-091", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), true, false, "data:image/svg+xml,<svg/>");
            SaveProductRequest httpReq = new SaveProductRequest(
                    "ABA-092", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), true, false, "http://insecure.local/a.jpg");
            SaveProductRequest httpsReq = new SaveProductRequest(
                    "ABA-093", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), true, false, "https://external.example/a.jpg");
            SaveProductRequest dupCodeUpdate = new SaveProductRequest(
                    "ABA-014", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), true, false, null);
            SaveProductRequest noModalityUpdate = new SaveProductRequest(
                    "ABA-001", "X", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.00"), false, false, null);

            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-090")).thenReturn(false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-091")).thenReturn(false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-092")).thenReturn(false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-093")).thenReturn(false);
            when(productoRepository.findById(productId)).thenReturn(Optional.of(existing));
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "ABA-014")).thenReturn(true);

            // Act
            Throwable jsThrown = catchThrowable(() -> productCatalogService.createProduct(jsUrlReq));
            Throwable svgThrown = catchThrowable(() -> productCatalogService.createProduct(svgDataReq));
            Throwable httpThrown = catchThrowable(() -> productCatalogService.createProduct(httpReq));
            Throwable httpsThrown = catchThrowable(() -> productCatalogService.createProduct(httpsReq));
            Throwable dupThrown = catchThrowable(() -> productCatalogService.updateProduct(productId, dupCodeUpdate));
            Throwable modThrown = catchThrowable(
                    () -> productCatalogService.updateProduct(productId, noModalityUpdate));

            // Assert
            assertThat(jsThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_URL");
            assertThat(svgThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_URL");
            assertThat(httpThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_URL");
            assertThat(httpsThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_URL");
            assertThat(dupThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "DUPLICATE_PRODUCT_CODE");
            assertThat(modThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "MODALITY_REQUIRED");
        }

        /**
         * Verifies excess decimal precision, oversized or fake data URIs, and HTML tags are rejected.
         */
        @Test
        void rejectsExcessPriceDecimalsOversizedFakeDataUriAndHtmlTags() {
            // Arrange
            SaveProductRequest threeDecimals = new SaveProductRequest(
                    "ABA-094", "Arroz", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.123"), new BigDecimal("6.00"), true, false, null);
            SaveProductRequest htmlReq = new SaveProductRequest(
                    "ABA-095", "<script>alert(1)</script>", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.00"), new BigDecimal("6.00"), true, false, null);
            String hugeDataUri = "data:image/png;base64,"
                    + Base64.getEncoder().encodeToString(new byte[2 * 1024 * 1024 + 1]);
            SaveProductRequest hugeUriReq = new SaveProductRequest(
                    "ABA-096", "Arroz", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.00"), new BigDecimal("6.00"), true, false, hugeDataUri);
            String fakePngUri = "data:image/png;base64,"
                    + Base64.getEncoder().encodeToString("not-a-png".getBytes());
            SaveProductRequest fakeUriReq = new SaveProductRequest(
                    "ABA-097", "Arroz", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.00"), new BigDecimal("6.00"), true, false, fakePngUri);

            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(any(), any())).thenReturn(false);

            // Act
            Throwable decimalThrown = catchThrowable(() -> productCatalogService.createProduct(threeDecimals));
            Throwable htmlThrown = catchThrowable(() -> productCatalogService.createProduct(htmlReq));
            Throwable hugeThrown = catchThrowable(() -> productCatalogService.createProduct(hugeUriReq));
            Throwable fakeThrown = catchThrowable(() -> productCatalogService.createProduct(fakeUriReq));

            // Assert
            assertThat(decimalThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PRICE_PRECISION");
            assertThat(htmlThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_TEXT_CONTENT");
            assertThat(hugeThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "IMAGE_TOO_LARGE");
            assertThat(fakeThrown).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_IMAGE_CONTENT");
        }
    }

    /**
     * Neutral and boundary tests for catalog filtering and equal cash/credit price boundary.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies filtering by search, category, includeInactive, and exact status returns exact subsets.
         */
        @Test
        void listProductsFiltersBySearchCategoryAndInactiveToggle() {
            // Arrange
            ProductoServicio active = new ProductoServicio(
                    STORE_A, "ABA-001", "Arroz", "Costeno", "Norte", "Abarrotes", "KG",
                    null, new BigDecimal("5.00"), new BigDecimal("5.50"), true, false, ProductStatus.ACTIVO);
            ProductoServicio outOfStock = new ProductoServicio(
                    STORE_A, "BEB-003", "Nectar de durazno", "Frugos", "Lima", "Bebidas", "Litro",
                    null, new BigDecimal("4.60"), new BigDecimal("4.90"), true, true, ProductStatus.AGOTADO);
            ProductoServicio inactive = new ProductoServicio(
                    STORE_A, "BEB-002", "Fideo", null, null, "Bebidas", "KG",
                    null, new BigDecimal("4.00"), new BigDecimal("4.50"), true, false, ProductStatus.BAJA);
            when(productoRepository.findByStoreIdOrderByCodigoAsc(STORE_A))
                    .thenReturn(List.of(active, outOfStock, inactive));

            // Act
            List<ProductItemResponse> defaultList = productCatalogService.listProducts(null, "Todos", false);
            List<ProductItemResponse> allList = productCatalogService.listProducts("norte", "Abarrotes", true);
            List<ProductItemResponse> agotadoOnly = productCatalogService.listProducts(
                    null, null, false, ProductStatus.AGOTADO);
            List<ProductItemResponse> bajaOnly = productCatalogService.listProducts(
                    null, null, false, ProductStatus.BAJA);

            // Assert
            assertThat(defaultList).extracting(ProductItemResponse::code).containsExactly("ABA-001", "BEB-003");
            assertThat(allList).hasSize(1);
            assertThat(allList.get(0).brand()).isEqualTo("Costeno");
            assertThat(agotadoOnly).extracting(ProductItemResponse::code).containsExactly("BEB-003");
            assertThat(bajaOnly).extracting(ProductItemResponse::code).containsExactly("BEB-002");
        }

        /**
         * Verifies boundary where precio_credito equals precio_contado succeeds without error.
         */
        @Test
        void createProductEqualCreditAndCashPriceSucceeds() {
            // Arrange
            SaveProductRequest equalPrices = new SaveProductRequest(
                    "LAC-001", "Leche 400g", "Gloria", null, "Lacteos", "LATA",
                    new BigDecimal("4.20"), new BigDecimal("4.20"), null, false);
            when(productoRepository.existsByStoreIdAndCodigoIgnoreCase(STORE_A, "LAC-001")).thenReturn(false);
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            ProductItemResponse response = productCatalogService.createProduct(equalPrices);

            // Assert
            assertThat(response.cashPrice()).isEqualByComparingTo(response.creditPrice());
            assertThat(response.allowsSinglePayment()).isTrue();
        }

        /**
         * Verifies accent-insensitive category/search matching and blank imageUrl clearing on update.
         */
        @Test
        void listMatchesAccentsInsensitivelyAndBlankImageUrlClearsExistingImage() {
            // Arrange
            UUID productId = UUID.randomUUID();
            ProductoServicio lacteo = new ProductoServicio(
                    STORE_A, "LAC-003", "Leche evaporada 400 g", "Gloria", "Sur", "Lacteos", "Lata",
                    "/assets/products/leche-evaporada.jpg", new BigDecimal("4.00"), new BigDecimal("4.20"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(lacteo, "idProducto", productId);
            SaveProductRequest clearImgReq = new SaveProductRequest(
                    "LAC-003", "Leche evaporada 400 g", "Gloria", "Sur", "Lácteos", "Lata",
                    new BigDecimal("4.00"), new BigDecimal("4.20"), true, true, "   ");

            when(productoRepository.findByStoreIdOrderByCodigoAsc(STORE_A)).thenReturn(List.of(lacteo));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(lacteo));
            when(productoRepository.save(any(ProductoServicio.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            List<ProductItemResponse> filtered = productCatalogService.listProducts("lácteos", "Lácteos", false);
            List<ProductItemResponse> byDesc = productCatalogService.listProducts("evaporada", "Lácteos", false);
            ProductItemResponse cleared = productCatalogService.updateProduct(productId, clearImgReq);

            // Assert
            assertThat(filtered).isEmpty();
            assertThat(byDesc).hasSize(1);
            assertThat(cleared.imageUrl()).isNull();
        }
    }
}
