package com.credi.store.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for store domain entities ({@link Tienda}, {@link ProductoServicio}, and {@link ParametroTasa}).
 */
class StoreDomainModelsTest {

    /**
     * Positive-path tests exercising constructors, getters, setters, and lifecycle mutators.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link Tienda}, {@link ProductoServicio}, and {@link ParametroTasa} properties and transitions.
         */
        @Test
        void tiendaProductoServicioAndParametroTasaExposeAllProperties() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            LocalDateTime createdAt = LocalDateTime.of(2026, 8, 1, 8, 0);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega Don Jose E.I.R.L.", "Bodega Don Jose",
                    "Bodega", "Av. Fresnos 410", "+51 987 654 100", StoreStatus.ACTIVA, createdAt);
            ProductoServicio product = new ProductoServicio(
                    storeId, "ABA-001", "Arroz 5kg", "Costeno", "Norte", "Abarrotes",
                    "Bolsa", "/img.svg", new BigDecimal("23.50"), new BigDecimal("24.50"),
                    true, true, ProductStatus.ACTIVO);
            ParametroTasa cap = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.1413"),
                    LocalDate.of(2026, 5, 1), null, "BCRP Circular");

            // Act
            tienda.deactivate(LocalDate.of(2026, 10, 1));
            LocalDate deactivatedDate = tienda.getFechaBaja();
            tienda.reactivate();
            product.setCodigo("ABA-002");
            product.setDescripcion("Arroz Extra 5kg");
            product.setMarca("Costeno Premium");
            product.setProveedor("Sur");
            product.setCategoria("Granos");
            product.setUnidadMedida("Saco");
            product.setImagenUrl("data:image/png;base64,abc");
            product.setPrecioContado(new BigDecimal("24.00"));
            product.setPrecioCredito(new BigDecimal("25.00"));
            product.setPermitePagoUnico(false);
            product.setPermiteCuotas(true);
            product.setEstado(ProductStatus.AGOTADO);
            assertThat(product.getEstado()).isEqualTo(ProductStatus.AGOTADO);
            product.setEstado(ProductStatus.BAJA);
            cap.setVigenteHasta(LocalDate.of(2026, 10, 31));

            // Assert
            assertThat(tienda.getIdTienda()).isNull();
            assertThat(tienda.getRuc()).isEqualTo("10459281731");
            assertThat(tienda.getRazonSocial()).isEqualTo("Bodega Don Jose E.I.R.L.");
            assertThat(tienda.getNombreComercial()).isEqualTo("Bodega Don Jose");
            assertThat(tienda.getGiro()).isEqualTo("Bodega");
            assertThat(tienda.getDireccion()).isEqualTo("Av. Fresnos 410");
            assertThat(tienda.getTelefono()).isEqualTo("+51 987 654 100");
            assertThat(deactivatedDate).isEqualTo(LocalDate.of(2026, 10, 1));
            assertThat(tienda.getEstado()).isEqualTo(StoreStatus.ACTIVA);
            assertThat(tienda.getFechaBaja()).isNull();
            assertThat(tienda.getCreatedAt()).isEqualTo(createdAt);

            assertThat(product.getIdProducto()).isNull();
            assertThat(product.getStoreId()).isEqualTo(storeId);
            assertThat(product.getCodigo()).isEqualTo("ABA-002");
            assertThat(product.getDescripcion()).isEqualTo("Arroz Extra 5kg");
            assertThat(product.getMarca()).isEqualTo("Costeno Premium");
            assertThat(product.getProveedor()).isEqualTo("Sur");
            assertThat(product.getCategoria()).isEqualTo("Granos");
            assertThat(product.getUnidadMedida()).isEqualTo("Saco");
            assertThat(product.getImagenUrl()).isEqualTo("data:image/png;base64,abc");
            assertThat(product.getPrecioContado()).isEqualByComparingTo("24.00");
            assertThat(product.getPrecioCredito()).isEqualByComparingTo("25.00");
            assertThat(product.isPermitePagoUnico()).isFalse();
            assertThat(product.isPermiteCuotas()).isTrue();
            assertThat(product.getEstado()).isEqualTo(ProductStatus.BAJA);

            assertThat(cap.getIdParametro()).isNull();
            assertThat(cap.getMoneda()).isEqualTo(CurrencyCode.PEN);
            assertThat(cap.getTipoTasa()).isEqualTo(RateKind.COMPENSATORIA);
            assertThat(cap.getValorMaximo()).isEqualByComparingTo("1.1413");
            assertThat(cap.getVigenteDesde()).isEqualTo(LocalDate.of(2026, 5, 1));
            assertThat(cap.getVigenteHasta()).isEqualTo(LocalDate.of(2026, 10, 31));
            assertThat(cap.getFuente()).isEqualTo("BCRP Circular");
        }
    }

    /**
     * Negative-path tests for invalid enum values on store domain enums.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid enum names throw IllegalArgumentException.
         */
        @Test
        void invalidStoreEnumValuesThrowIllegalArgument() {
            // Arrange
            String invalidStatus = "DELETED";

            // Act
            Throwable storeThrown = catchThrowable(() -> StoreStatus.valueOf(invalidStatus));
            Throwable productThrown = catchThrowable(() -> ProductStatus.valueOf(invalidStatus));
            Throwable rateThrown = catchThrowable(() -> RateKind.valueOf(invalidStatus));

            // Assert
            assertThat(storeThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(productThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(rateThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path tests verifying JPA protected no-argument constructors.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies all store JPA entities expose protected no-arg constructors for ORM hydration.
         */
        @Test
        void jpaProtectedConstructorsInstantiateEmptyEntities() {
            // Arrange
            Tienda emptyTienda;
            ProductoServicio emptyProduct;
            ParametroTasa emptyCap;

            // Act
            emptyTienda = new Tienda();
            emptyProduct = new ProductoServicio();
            emptyCap = new ParametroTasa();

            // Assert
            assertThat(emptyTienda.getEstado()).isNull();
            assertThat(emptyProduct.getEstado()).isNull();
            assertThat(emptyCap.getTipoTasa()).isNull();
        }
    }
}
