package com.credi.credit.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for credit domain entities covering constructors, state transitions, and rate conversions.
 */
class CreditDomainModelsTest {

    /**
     * Positive-path tests exercising entity construction, getters, setters, and value object conversions.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link Cliente} and {@link CondicionCrediticia} getters, setters, and rate helpers.
         */
        @Test
        void clienteAndCondicionCrediticiaExposeAllPropertiesAndConversions() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            LocalDateTime createdAt = LocalDateTime.of(2026, 9, 1, 9, 0);
            Cliente cliente = new Cliente(
                    storeId, null, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", "Av. Lima 100", ClientStatus.ACTIVO, createdAt);
            CondicionCrediticia condition = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.NOMINAL, RatePeriod.ANUAL,
                    new BigDecimal("0.0350000000"), (short) 1, true, createdAt);

            // Act
            cliente.setUserId(userId);
            cliente.setTipoDocumento(DocumentType.CE);
            cliente.setNumeroDocumento("001234567");
            cliente.setNombres("Maria Isabel");
            cliente.setApellidos("Mendoza Flores");
            cliente.setTelefono("999111222");
            cliente.setDireccion("Jr. Flores 200");
            cliente.setEstado(ClientStatus.BLOQUEADO);
            InterestRate compRate = condition.toCompensatoryInterestRate();
            InterestRate moraRate = condition.toMoratoryInterestRate();
            condition.closeAt(createdAt.plusDays(30));

            // Assert
            assertThat(cliente.getIdCliente()).isNull();
            assertThat(cliente.getStoreId()).isEqualTo(storeId);
            assertThat(cliente.getUserId()).isEqualTo(userId);
            assertThat(cliente.getCodigoCliente()).isEqualTo("CLI-001");
            assertThat(cliente.getTipoDocumento()).isEqualTo(DocumentType.CE);
            assertThat(cliente.getNumeroDocumento()).isEqualTo("001234567");
            assertThat(cliente.getNombres()).isEqualTo("Maria Isabel");
            assertThat(cliente.getApellidos()).isEqualTo("Mendoza Flores");
            assertThat(cliente.getNombreCompleto()).isEqualTo("Maria Isabel Mendoza Flores");
            assertThat(cliente.getTelefono()).isEqualTo("999111222");
            assertThat(cliente.getDireccion()).isEqualTo("Jr. Flores 200");
            assertThat(cliente.getEstado()).isEqualTo(ClientStatus.BLOQUEADO);
            assertThat(cliente.getCreatedAt()).isEqualTo(createdAt);
            assertThat(condition.getIdCondicion()).isNull();
            assertThat(condition.getCliente()).isSameAs(cliente);
            assertThat(condition.getMoneda()).isEqualTo(CurrencyCode.PEN);
            assertThat(condition.getLimiteCredito()).isEqualByComparingTo("500.00");
            assertThat(condition.getPlazoMaxMeses()).isEqualTo((short) 3);
            assertThat(condition.getDiaCorte()).isEqualTo((short) 25);
            assertThat(condition.getHoraCorte()).isEqualTo(LocalTime.of(23, 59));
            assertThat(condition.getDiaPago()).isEqualTo((short) 5);
            assertThat(condition.getTipoTasaComp()).isEqualTo(RateType.EFECTIVA);
            assertThat(condition.getPeriodoTasaComp()).isEqualTo(RatePeriod.ANUAL);
            assertThat(condition.getTasaComp()).isEqualByComparingTo("0.1850000000");
            assertThat(condition.getCapitalizacionDiasComp()).isNull();
            assertThat(condition.getTipoTasaMora()).isEqualTo(RateType.NOMINAL);
            assertThat(condition.getPeriodoTasaMora()).isEqualTo(RatePeriod.ANUAL);
            assertThat(condition.getTasaMora()).isEqualByComparingTo("0.0350000000");
            assertThat(condition.getCapitalizacionDiasMora()).isEqualTo((short) 1);
            assertThat(condition.isAceptaLey27291()).isTrue();
            assertThat(condition.getVigenteDesde()).isEqualTo(createdAt);
            assertThat(condition.getVigenteHasta()).isEqualTo(createdAt.plusDays(30));
            assertThat(compRate.getType()).isEqualTo(RateType.EFECTIVA);
            assertThat(moraRate.getCompoundingDays()).isEqualTo(1);
        }

        /**
         * Verifies {@link Compra}, {@link DetalleCompra}, {@link Financiamiento}, and {@link Cuota} accessors.
         */
        @Test
        void compraDetalleFinanciamientoAndCuotaExposeAllFields() {
            // Arrange
            UUID operatorId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            LocalDateTime saleTime = LocalDateTime.of(2026, 10, 20, 18, 42);
            Cliente cliente = new Cliente(
                    UUID.randomUUID(), UUID.randomUUID(), "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO, saleTime);
            Compra compra = new Compra(
                    cliente, operatorId, "REC-8921", "Arroz y aceite", saleTime,
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 3,
                    new BigDecimal("120.00"), PurchaseStatus.REGISTRADA);
            DetalleCompra detalle = new DetalleCompra(
                    compra, (short) 1, productId, new BigDecimal("2.000"),
                    new BigDecimal("60.00"), new BigDecimal("120.00"));
            Financiamiento fin = new Financiamiento(
                    compra, new BigDecimal("120.00"), (short) 16, new BigDecimal("120.91"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 12, 5),
                    (short) 3, new BigDecimal("41.46"));
            Cuota cuota = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 12, 5), new BigDecimal("39.74"),
                    new BigDecimal("1.72"), new BigDecimal("41.46"), new BigDecimal("81.17"),
                    InstallmentStatus.PENDIENTE);

            // Act
            compra.setEstado(PurchaseStatus.CANCELADA);
            cuota.setEstado(InstallmentStatus.EXIGIBLE);

            // Assert
            assertThat(compra.getIdCompra()).isNull();
            assertThat(compra.getCliente()).isSameAs(cliente);
            assertThat(compra.getRegisteredByUserId()).isEqualTo(operatorId);
            assertThat(compra.getCodigoTicket()).isEqualTo("REC-8921");
            assertThat(compra.getDescripcionResumen()).isEqualTo("Arroz y aceite");
            assertThat(compra.getFechaHora()).isEqualTo(saleTime);
            assertThat(compra.getMoneda()).isEqualTo(CurrencyCode.PEN);
            assertThat(compra.getModalidad()).isEqualTo(PurchaseModality.CUOTAS);
            assertThat(compra.getNumeroCuotas()).isEqualTo((short) 3);
            assertThat(compra.getTotalCredito()).isEqualByComparingTo("120.00");
            assertThat(compra.getEstado()).isEqualTo(PurchaseStatus.CANCELADA);

            assertThat(detalle.getIdDetalle()).isNull();
            assertThat(detalle.getCompra()).isSameAs(compra);
            assertThat(detalle.getNumeroLinea()).isEqualTo((short) 1);
            assertThat(detalle.getProductId()).isEqualTo(productId);
            assertThat(detalle.getCantidad()).isEqualByComparingTo("2.000");
            assertThat(detalle.getPrecioUnitarioCredito()).isEqualByComparingTo("60.00");
            assertThat(detalle.getSubtotal()).isEqualByComparingTo("120.00");

            assertThat(fin.getIdFinanciamiento()).isNull();
            assertThat(fin.getCompra()).isSameAs(compra);
            assertThat(fin.getCapitalInicial()).isEqualByComparingTo("120.00");
            assertThat(fin.getDiasGracia()).isEqualTo((short) 16);
            assertThat(fin.getCapitalCapitalizado()).isEqualByComparingTo("120.91");
            assertThat(fin.getTasaMensual()).isEqualByComparingTo("0.0142457484");
            assertThat(fin.getFechaPrimerPago()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(fin.getNumeroCuotas()).isEqualTo((short) 3);
            assertThat(fin.getCuotaConstante()).isEqualByComparingTo("41.46");

            assertThat(cuota.getIdCuota()).isNull();
            assertThat(cuota.getFinanciamiento()).isSameAs(fin);
            assertThat(cuota.getNumeroCuota()).isEqualTo((short) 1);
            assertThat(cuota.getFechaVencimiento()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(cuota.getCapital()).isEqualByComparingTo("39.74");
            assertThat(cuota.getInteres()).isEqualByComparingTo("1.72");
            assertThat(cuota.getImporte()).isEqualByComparingTo("41.46");
            assertThat(cuota.getSaldoInsoluto()).isEqualByComparingTo("81.17");
            assertThat(cuota.getEstado()).isEqualTo(InstallmentStatus.EXIGIBLE);
        }
    }

    /**
     * Negative-path tests verifying invalid rate conversion state on uninitialized entities.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that converting rates on an uninitialized {@link CondicionCrediticia} fails cleanly.
         */
        @Test
        void uninitializedCondicionCrediticiaRejectsRateConversion() {
            // Arrange
            CondicionCrediticia uninitialized = new CondicionCrediticia();

            // Act
            Throwable thrown = catchThrowable(uninitialized::toCompensatoryInterestRate);

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests verifying JPA protected no-argument constructors.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies all credit JPA entities expose protected no-arg constructors for ORM hydration.
         */
        @Test
        void jpaProtectedConstructorsInstantiateEmptyEntities() {
            // Arrange
            Cliente emptyCliente;
            CondicionCrediticia emptyCondition;
            Compra emptyCompra;
            DetalleCompra emptyDetalle;
            Financiamiento emptyFin;
            Cuota emptyCuota;

            // Act
            emptyCliente = new Cliente();
            emptyCondition = new CondicionCrediticia();
            emptyCompra = new Compra();
            emptyDetalle = new DetalleCompra();
            emptyFin = new Financiamiento();
            emptyCuota = new Cuota();

            // Assert
            assertThat(emptyCliente.getIdCliente()).isNull();
            assertThat(emptyCondition.getVigenteHasta()).isNull();
            assertThat(emptyCompra.getEstado()).isNull();
            assertThat(emptyDetalle.getSubtotal()).isNull();
            assertThat(emptyFin.getCuotaConstante()).isNull();
            assertThat(emptyCuota.getEstado()).isNull();
        }
    }
}
