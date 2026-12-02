package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link CutoffOverdueCalculator} verifying exact Prof. Senmache
 * overdue compensatory and moratory calculations for CLI-001 Maria and CLI-003 Jorge.
 */
@ExtendWith(MockitoExtension.class)
class CutoffOverdueCalculatorTest {

    private static final UUID STORE_ID = UUID.fromString("11111111-1111-4111-8111-000000000001");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-4222-8222-000000000002");

    @Mock
    private ItemCorteRepository itemCorteRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private CuotaRepository cuotaRepository;
    @Mock
    private CondicionCrediticiaRepository condicionRepository;

    private CutoffOverdueCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new CutoffOverdueCalculator(
                itemCorteRepository, compraRepository, cuotaRepository, new FinancialEngine());
    }

    private CondicionCrediticia buildTeaCondition(Cliente cliente) {
        return new CondicionCrediticia(
                cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.0350000000"), null, true, LocalDateTime.of(2026, 9, 1, 9, 0));
    }

    /**
     * Positive-path verification against CLI-001 Maria and CLI-003 Jorge seed figures.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies CLI-001 Maria on 2026-11-10 produces overdueComp=0.34, totalComp=5.09,
         * mora=0.07, totalDue=143.19, and on 2026-11-05 produces totalDue=142.78.
         */
        @Test
        void evaluatesCli001MariaOnNov10AndNov5() {
            // Arrange
            UUID mariaId = UUID.fromString("33333333-3333-4333-8333-000000000001");
            UUID corteId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-000000000001");
            UUID compraId = UUID.fromString("66666666-6666-4666-8666-000000000002");
            UUID cuotaId = UUID.fromString("99999999-9999-4999-8999-000000000001");

            Cliente maria = new Cliente(
                    STORE_ID, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria Isabel", "Mendoza Flores", "987654321", "Av. Los Fresnos",
                    ClientStatus.ACTIVO, LocalDateTime.of(2026, 9, 1, 9, 0));
            ReflectionTestUtils.setField(maria, "idCliente", mariaId);
            CondicionCrediticia cond = buildTeaCondition(maria);

            Corte corte = new Corte(
                    mariaId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(corte, "idCorte", corteId);

            Compra rec8840 = new Compra(
                    maria, USER_ID, "REC-8840", "Detergente, papel y galletas",
                    LocalDateTime.of(2026, 10, 12, 11, 15), CurrencyCode.PEN,
                    PurchaseModality.PAGO_UNICO, (short) 1, new BigDecimal("38.50"), PurchaseStatus.REGISTRADA);
            Compra rec8102 = new Compra(
                    maria, USER_ID, "REC-8102", "Azucar y harina",
                    LocalDateTime.of(2026, 9, 15, 10, 15), CurrencyCode.PEN,
                    PurchaseModality.CUOTAS, (short) 3, new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            Financiamiento fin = new Financiamiento(
                    rec8102, new BigDecimal("300.00"), (short) 20, new BigDecimal("302.84"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 11, 5), (short) 3,
                    new BigDecimal("103.84"));
            Cuota cuota1 = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 11, 5), new BigDecimal("99.53"),
                    new BigDecimal("4.31"), new BigDecimal("103.84"), new BigDecimal("203.31"),
                    InstallmentStatus.EXIGIBLE);

            ItemCorte itemCuota = new ItemCorte(
                    corte, null, cuotaId, CutoffItemType.CUOTA,
                    new BigDecimal("99.53"), new BigDecimal("4.31"), new BigDecimal("103.84"));
            ItemCorte itemCompra = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"));

            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corteId))
                    .thenReturn(List.of(itemCompra, itemCuota));
            when(compraRepository.findById(compraId)).thenReturn(Optional.of(rec8840));
            when(cuotaRepository.findById(cuotaId)).thenReturn(Optional.of(cuota1));

            // Act
            CutoffOverdueCalculator.CutoffOverdueEvaluation nov10 = calculator.evaluate(
                    corte, cond, LocalDate.of(2026, 11, 10));
            CutoffOverdueCalculator.CutoffOverdueEvaluation nov5 = calculator.evaluate(
                    corte, cond, LocalDate.of(2026, 11, 5));

            // Assert
            assertThat(nov10.overdueCompensatory()).isEqualByComparingTo("0.34");
            assertThat(nov10.totalCompensatory()).isEqualByComparingTo("5.09");
            assertThat(nov10.moratoryInterest()).isEqualByComparingTo("0.07");
            assertThat(nov10.totalDue()).isEqualByComparingTo("143.19");
            assertThat(nov10.earliestPurchaseDate()).isEqualTo(LocalDate.of(2026, 9, 15));
            assertThat(nov10.items()).hasSize(2);

            assertThat(nov5.overdueCompensatory()).isEqualByComparingTo("0.00");
            assertThat(nov5.moratoryInterest()).isEqualByComparingTo("0.00");
            assertThat(nov5.totalDue()).isEqualByComparingTo("142.78");
        }

        /**
         * Verifies CLI-003 Jorge on 2026-11-10 produces overdueComp=9.56, totalComp=11.83,
         * mora=1.91, totalDue=313.74.
         */
        @Test
        void evaluatesCli003JorgeOnNov10() {
            // Arrange
            UUID jorgeId = UUID.fromString("33333333-3333-4333-8333-000000000003");
            UUID corteId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-000000000003");
            UUID compraId = UUID.fromString("66666666-6666-4666-8666-000000000005");

            Cliente jorge = new Cliente(
                    STORE_ID, USER_ID, "CLI-003", DocumentType.DNI, "10928374",
                    "Jorge Luis", "Benitez Prado", "987654323", "Av. Canto Grande",
                    ClientStatus.BLOQUEADO, LocalDateTime.of(2026, 8, 1, 9, 0));
            ReflectionTestUtils.setField(jorge, "idCliente", jorgeId);
            CondicionCrediticia cond = buildTeaCondition(jorge);

            Corte corte = new Corte(
                    jorgeId, LocalDateTime.of(2026, 8, 25, 23, 59), LocalDate.of(2026, 9, 5),
                    new BigDecimal("300.00"), new BigDecimal("2.27"), new BigDecimal("302.27"),
                    CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(corte, "idCorte", corteId);

            Compra rec7650 = new Compra(
                    jorge, USER_ID, "REC-7650", "Canasta basica mensual",
                    LocalDateTime.of(2026, 8, 20, 16, 10), CurrencyCode.PEN,
                    PurchaseModality.PAGO_UNICO, (short) 1, new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            ItemCorte item = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("300.00"), new BigDecimal("2.27"), new BigDecimal("302.27"));

            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corteId)).thenReturn(List.of(item));
            when(compraRepository.findById(compraId)).thenReturn(Optional.of(rec7650));

            // Act
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval = calculator.evaluate(
                    corte, cond, LocalDate.of(2026, 11, 10));

            // Assert
            assertThat(eval.overdueDays()).isEqualTo(66);
            assertThat(eval.overdueCompensatory()).isEqualByComparingTo("9.56");
            assertThat(eval.totalCompensatory()).isEqualByComparingTo("11.83");
            assertThat(eval.moratoryInterest()).isEqualByComparingTo("1.91");
            assertThat(eval.totalDue()).isEqualByComparingTo("313.74");
        }

        /**
         * Verifies that editing Jorge's rates after the statement was issued (new active version
         * 30% / 10%) keeps collecting 313.74 with the agreed 18.50% / 3.50% version.
         */
        @Test
        void keepsAgreedRatesForCli003JorgeAfterConditionEdit() {
            // Arrange
            UUID jorgeId = UUID.fromString("33333333-3333-4333-8333-000000000003");
            UUID corteId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-000000000003");
            UUID compraId = UUID.fromString("66666666-6666-4666-8666-000000000005");
            UUID agreedId = UUID.fromString("44444444-4444-4444-8444-000000000003");
            UUID editedId = UUID.fromString("44444444-4444-4444-8444-000000000099");

            Cliente jorge = new Cliente(
                    STORE_ID, USER_ID, "CLI-003", DocumentType.DNI, "10928374",
                    "Jorge Luis", "Benitez Prado", "987654323", "Av. Canto Grande",
                    ClientStatus.BLOQUEADO, LocalDateTime.of(2026, 8, 1, 9, 0));
            ReflectionTestUtils.setField(jorge, "idCliente", jorgeId);
            CondicionCrediticia agreed = buildTeaCondition(jorge);
            ReflectionTestUtils.setField(agreed, "idCondicion", agreedId);
            CondicionCrediticia edited = new CondicionCrediticia(
                    jorge, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.3000000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1000000000"), null, true, LocalDateTime.of(2026, 11, 10, 9, 0));
            ReflectionTestUtils.setField(edited, "idCondicion", editedId);

            Corte corte = new Corte(
                    jorgeId, LocalDateTime.of(2026, 8, 25, 23, 59), LocalDate.of(2026, 9, 5),
                    new BigDecimal("300.00"), new BigDecimal("2.27"), new BigDecimal("302.27"),
                    CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(corte, "idCorte", corteId);
            corte.setCondicionId(agreedId);
            Compra rec7650 = new Compra(
                    jorge, USER_ID, "REC-7650", "Canasta basica mensual",
                    LocalDateTime.of(2026, 8, 20, 16, 10), CurrencyCode.PEN,
                    PurchaseModality.PAGO_UNICO, (short) 1, new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            rec7650.setCondicionId(agreedId);
            ItemCorte item = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("300.00"), new BigDecimal("2.27"), new BigDecimal("302.27"));

            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corteId)).thenReturn(List.of(item));
            when(compraRepository.findById(compraId)).thenReturn(Optional.of(rec7650));
            when(condicionRepository.findById(agreedId)).thenReturn(Optional.of(agreed));
            CutoffOverdueCalculator pinnedCalculator = new CutoffOverdueCalculator(
                    itemCorteRepository, compraRepository, cuotaRepository, new FinancialEngine(),
                    condicionRepository);

            // Act
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval = pinnedCalculator.evaluate(
                    corte, edited, LocalDate.of(2026, 11, 10));

            // Assert
            assertThat(pinnedCalculator.resolveForCutoff(corte, edited)).isSameAs(agreed);
            assertThat(eval.overdueCompensatory()).isEqualByComparingTo("9.56");
            assertThat(eval.moratoryInterest()).isEqualByComparingTo("1.91");
            assertThat(eval.totalDue()).isEqualByComparingTo("313.74");
        }
    }

    /**
     * Neutral tests covering fallback calculation without items and rate badge formatting.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies fallback evaluation without ItemCorte rows and rate label formatting.
         */
        @Test
        void evaluatesFallbackWithoutItemsAndFormatsRateLabels() {
            // Arrange
            Corte corte = mock(Corte.class);
            UUID corteId = UUID.randomUUID();
            when(corte.getIdCorte()).thenReturn(corteId);
            when(corte.getFechaPago()).thenReturn(LocalDate.of(2026, 11, 5));
            when(corte.getCapitalExigible()).thenReturn(new BigDecimal("138.03"));
            when(corte.getInteresCompensatorio()).thenReturn(new BigDecimal("4.75"));
            when(corte.getTotalCorte()).thenReturn(new BigDecimal("142.78"));
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corteId)).thenReturn(List.of());

            CondicionCrediticia cond = buildTeaCondition(mock(Cliente.class));
            InterestRate nominalDaily = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.2400"), 1);
            InterestRate effectiveMonthly = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.MENSUAL, new BigDecimal("0.0150"), null);

            // Act
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval = calculator.evaluate(
                    corte, cond, LocalDate.of(2026, 11, 10));
            String teaLabel = CutoffOverdueCalculator.formatRateLabel(cond.toCompensatoryInterestRate());
            String tnaLabel = CutoffOverdueCalculator.formatRateLabel(nominalDaily);
            String temLabel = CutoffOverdueCalculator.formatRateLabel(effectiveMonthly);

            // Assert
            assertThat(eval.overdueCompensatory()).isEqualByComparingTo("0.34");
            assertThat(eval.totalDue()).isEqualByComparingTo("143.19");
            assertThat(eval.items()).isEmpty();
            assertThat(teaLabel).isEqualTo("TEA 18.50%");
            assertThat(tnaLabel).isEqualTo("TNA 24.00% cap. diaria (TEA 27.11%)");
            assertThat(temLabel).isEqualTo("TEM 1.50% (TEA 19.56%)");
        }
    }
}
