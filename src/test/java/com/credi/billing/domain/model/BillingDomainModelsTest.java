package com.credi.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for billing domain entities ({@link Corte}, {@link ItemCorte}, and {@link Pago}).
 */
class BillingDomainModelsTest {

    /**
     * Positive-path tests exercising constructors, getters, and status mutators.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link Corte}, {@link ItemCorte}, and {@link Pago} retain and expose all ledger fields.
         */
        @Test
        void corteItemCorteAndPagoExposeAllProperties() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID compraId = UUID.randomUUID();
            LocalDateTime cutoffTime = LocalDateTime.of(2026, 10, 25, 23, 59);
            LocalDate dueDate = LocalDate.of(2026, 11, 5);
            Corte corte = new Corte(
                    clientId, cutoffTime, dueDate, new BigDecimal("138.03"),
                    new BigDecimal("4.75"), new BigDecimal("142.78"), CutoffStatus.VENCIDO);
            ItemCorte item = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"));
            Pago pago = new Pago(
                    corte, userId, LocalDateTime.of(2026, 11, 10, 14, 0), new BigDecimal("142.85"),
                    new BigDecimal("0.07"), new BigDecimal("4.75"), new BigDecimal("138.03"),
                    PaymentMethod.YAPE_PLIN, "YP-123456");

            // Act
            corte.setEstado(CutoffStatus.PAGADO);

            // Assert
            assertThat(corte.getIdCorte()).isNull();
            assertThat(corte.getClienteId()).isEqualTo(clientId);
            assertThat(corte.getFechaHoraCorte()).isEqualTo(cutoffTime);
            assertThat(corte.getFechaPago()).isEqualTo(dueDate);
            assertThat(corte.getCapitalExigible()).isEqualByComparingTo("138.03");
            assertThat(corte.getInteresCompensatorio()).isEqualByComparingTo("4.75");
            assertThat(corte.getTotalCorte()).isEqualByComparingTo("142.78");
            assertThat(corte.getEstado()).isEqualTo(CutoffStatus.PAGADO);

            assertThat(item.getIdItemCorte()).isNull();
            assertThat(item.getCorte()).isSameAs(corte);
            assertThat(item.getCompraId()).isEqualTo(compraId);
            assertThat(item.getCuotaId()).isNull();
            assertThat(item.getTipoItem()).isEqualTo(CutoffItemType.COMPRA);
            assertThat(item.getCapital()).isEqualByComparingTo("38.50");
            assertThat(item.getInteres()).isEqualByComparingTo("0.44");
            assertThat(item.getTotal()).isEqualByComparingTo("38.94");

            assertThat(pago.getIdPago()).isNull();
            assertThat(pago.getCorte()).isSameAs(corte);
            assertThat(pago.getRegisteredByUserId()).isEqualTo(userId);
            assertThat(pago.getFechaHora()).isEqualTo(LocalDateTime.of(2026, 11, 10, 14, 0));
            assertThat(pago.getMontoTotal()).isEqualByComparingTo("142.85");
            assertThat(pago.getInteresMoratorio()).isEqualByComparingTo("0.07");
            assertThat(pago.getInteresCompensatorio()).isEqualByComparingTo("4.75");
            assertThat(pago.getCapital()).isEqualByComparingTo("138.03");
            assertThat(pago.getMedioPago()).isEqualTo(PaymentMethod.YAPE_PLIN);
            assertThat(pago.getNroOperacion()).isEqualTo("YP-123456");
        }
    }

    /**
     * Negative-path tests for invalid enum parsing on billing enumerations.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid payment method names throw IllegalArgumentException.
         */
        @Test
        void invalidPaymentMethodNameThrowsIllegalArgument() {
            // Arrange
            String unknownMethod = "CRYPTO";

            // Act
            Throwable thrown = catchThrowable(() -> PaymentMethod.valueOf(unknownMethod));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path tests verifying JPA protected no-argument constructors.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies all billing JPA entities expose protected no-arg constructors for ORM hydration.
         */
        @Test
        void jpaProtectedConstructorsInstantiateEmptyEntities() {
            // Arrange
            Corte emptyCorte;
            ItemCorte emptyItem;
            Pago emptyPago;

            // Act
            emptyCorte = new Corte();
            emptyItem = new ItemCorte();
            emptyPago = new Pago();

            // Assert
            assertThat(emptyCorte.getEstado()).isNull();
            assertThat(emptyItem.getTipoItem()).isNull();
            assertThat(emptyPago.getMedioPago()).isNull();
        }
    }
}
