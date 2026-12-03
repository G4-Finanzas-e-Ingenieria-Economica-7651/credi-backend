package com.credi.credit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.service.PaymentAllocationService;
import com.credi.credit.application.CutoffOverdueCalculator;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FinancialMathFuzzerTest {
    private static final long SEED = 20261203L;
    private static final BigDecimal CENT = new BigDecimal("0.01");
    private static final BigDecimal RATE_LIMIT = new BigDecimal("0.000000001");
    private static final BigDecimal RATE_HALF_UNIT = new BigDecimal("0.0000000005");
    private static final UUID STORE_ID = new UUID(0, 1);
    private static final UUID CLIENT_ID = new UUID(0, 2);
    private static final UUID USER_ID = new UUID(0, 3);
    private static final UUID PURCHASE_ID = new UUID(0, 4);
    private static final UUID CUTOFF_ID = new UUID(0, 5);
    private static final JsonNode VECTORS = readVectors();

    private final FinancialEngine engine = new FinancialEngine();
    private final PaymentAllocationService allocations = new PaymentAllocationService();
    private final ItemCorteRepository items = mock(ItemCorteRepository.class);
    private final CompraRepository purchases = mock(CompraRepository.class);
    private final CutoffOverdueCalculator collections =
            new CutoffOverdueCalculator(items, purchases, mock(CuotaRepository.class), engine);

    @Test
    void matchesDecimalIn22176Conversions() {
        int verified = 0;
        for (JsonNode vector : VECTORS.path("rates")) {
            InterestRate rate = rate(vector.get(2));
            BigDecimal previous = BigDecimal.ZERO;
            for (int h = 0; h < VECTORS.path("horizons").size(); h++) {
                int days = VECTORS.path("horizons").get(h).asInt();
                BigDecimal expected = new BigDecimal(vector.get(3).get(h).asText());
                BigDecimal actual = rate.toEffectiveForDays(days);
                String context = "seed=%d currency=%s use=%s rate=%s days=%d"
                        .formatted(SEED, vector.get(0), vector.get(1), vector.get(2), days);
                assertThat(actual.subtract(expected).abs()).as(context).isLessThanOrEqualTo(RATE_LIMIT);
                assertThat(percent(actual)).as(context).isEqualTo(vector.get(4).get(h).asText());
                assertThat(actual).as(context).isGreaterThanOrEqualTo(previous);
                previous = actual;
                verified++;
            }
            checkTransit(rate, vector.get(2).toString());
            checkRateMonotonicity(rate);
        }
        assertThat(verified).isEqualTo(22176);
    }

    @Test
    void matchesEachSecondIn900CalendarCases() {
        for (JsonNode vector : VECTORS.path("calendar")) {
            LocalDateTime purchase = LocalDateTime.parse(vector.get(0).asText());
            var result = CommercialCalendar.resolveCycleForPurchase(
                    purchase, vector.get(1).asInt(), LocalTime.parse(vector.get(2).asText()), vector.get(3).asInt());
            String context = "seed=%d calendar=%s".formatted(SEED, vector);
            assertThat(result.cutOffDateTime()).as(context).isEqualTo(LocalDateTime.parse(vector.get(4).asText()));
            assertThat(result.paymentDate()).as(context).isEqualTo(LocalDate.parse(vector.get(5).asText()));
            assertThat(CommercialCalendar.daysBetween(purchase.toLocalDate(), result.paymentDate()))
                    .as(context).isGreaterThanOrEqualTo(0);
        }
        assertThat(VECTORS.path("calendar").size()).isEqualTo(900);
    }

    @Test
    void matches500CreditAndPaymentScenarios() {
        List<JsonNode> cases = new ArrayList<>();
        VECTORS.path("cases").forEach(cases::add);
        Collections.shuffle(cases, new Random(20261203L));
        for (JsonNode input : cases) {
            String context = "seed=%d input=%s".formatted(SEED, describe(input));
            verifyPlan(input, context);
            verifyCollection(input, context);
        }
        assertThat(cases).hasSize(500);
    }

    @Test
    void acceptsTheFourAnnualCeilingsAndRejectsTheNextHundredthOfAPoint() {
        for (String[] pair : List.of(new String[] {"1.1468", ".1720"}, new String[] {"1.0314", ".1547"})) {
            BigDecimal compCap = new BigDecimal(pair[0]);
            BigDecimal moraCap = new BigDecimal(pair[1]);
            InterestRate comp = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, compCap, null);
            InterestRate mora = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, moraCap, null);
            engine.validateRateCaps(comp, mora, compCap, moraCap);
            assertThatThrownBy(() -> engine.validateRateCaps(raise(comp, ".0001"), mora, compCap, moraCap))
                    .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo("BCRP_COMPENSATORY_CAP_EXCEEDED"));
            assertThatThrownBy(() -> engine.validateRateCaps(comp, raise(mora, ".0001"), compCap, moraCap))
                    .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo("BCRP_MORATORY_CAP_EXCEEDED"));
        }
    }

    private void verifyPlan(JsonNode input, String context) {
        JsonNode expected = input.path("expected");
        LocalDateTime purchase = LocalDateTime.parse(input.path("purchase").asText());
        BigDecimal principal = decimal(input.path("amount"));
        InterestRate comp = rate(input.path("comp"));
        var plan = engine.calculateInstallmentPlan(principal, comp, purchase, input.path("cutoffDay").asInt(),
                LocalTime.parse(input.path("cutoffTime").asText()), input.path("paymentDay").asInt(),
                input.path("n").asInt(), input.path("grace").asBoolean());
        equal(plan.capitalizedPrincipal(), expected.path("capitalizedPrincipal"), context);
        equal(plan.constantInstallment(), expected.path("constantInstallment"), context);
        equal(plan.totalPayable(), expected.path("totalPayable"), context);
        equal(plan.totalInterest(), expected.path("totalInterest"), context);
        assertThat(plan.graceDays()).as(context).isEqualTo(expected.path("graceDays").asInt());
        assertThat(plan.cutOffDateTime()).as(context).isEqualTo(LocalDateTime.parse(expected.path("cutoff").asText()));
        assertThat(plan.firstInstallmentDueDate()).as(context)
                .isEqualTo(LocalDate.parse(expected.path("firstPaymentDate").asText()));
        assertThat(percent(comp.toMonthlyEffective())).as(context).isEqualTo(expected.path("tem").asText());
        assertThat(percent(comp.toAnnualEffective())).as(context).isEqualTo(expected.path("tea").asText());
        assertThat(plan.schedule()).as(context).hasSize(input.path("n").asInt());
        verifyRows(plan, expected.path("rows"), context);
        BigDecimal unrounded = engine.calculateUnroundedCashFlowTcea(
                principal, purchase.toLocalDate(), plan.schedule());
        assertThat(percent(unrounded)).as(context).isEqualTo(expected.path("tcea").asText());
        BigDecimal cost = unrounded.setScale(10, RoundingMode.HALF_UP);
        equal(cost, expected.path("tceaStored"), context);
        if (comp.getRate().signum() == 0) {
            assertThat(cost).as(context).isZero();
        } else {
            double presentValue = plan.schedule().stream().mapToDouble(row -> row.totalInstallment().doubleValue()
                    / Math.pow(1 + cost.doubleValue(),
                            CommercialCalendar.daysBetween(purchase.toLocalDate(), row.dueDate()) / 360.0)).sum();
            double gap = Math.abs(presentValue - principal.doubleValue());
            assertThat(gap).as(context).isLessThan(0.01);
            assertThat(gap / principal.doubleValue()).as(context).isLessThan(1e-4);
        }
    }

    private void verifyRows(InstallmentPlan plan, JsonNode rows, String context) {
        BigDecimal balance = plan.capitalizedPrincipal();
        BigDecimal amortized = BigDecimal.ZERO;
        int offset = rows.get(0).get(1).asBoolean() ? 1 : 0;
        for (int i = 0; i < plan.schedule().size(); i++) {
            var row = plan.schedule().get(i);
            JsonNode expected = rows.get(i + offset);
            String detail = context + " installment=" + (i + 1);
            assertThat(row.dueDate()).as(detail).isEqualTo(LocalDate.parse(expected.get(0).asText()));
            equal(row.interest(), expected.get(2), detail);
            equal(row.principal(), expected.get(3), detail);
            equal(row.totalInstallment(), expected.get(4), detail);
            equal(row.remainingBalance(), expected.get(5), detail);
            assertThat(row.totalInstallment()).as(detail).isEqualByComparingTo(row.principal().add(row.interest()));
            balance = balance.subtract(row.principal());
            assertThat(balance).as(detail).isNotNegative().isEqualByComparingTo(row.remainingBalance());
            amortized = amortized.add(row.principal());
        }
        assertThat(amortized).as(context).isEqualByComparingTo(plan.capitalizedPrincipal());
        assertThat(balance).as(context).isZero();
    }

    private void verifyCollection(JsonNode input, String context) {
        LocalDateTime purchaseDate = LocalDateTime.parse(input.path("purchase").asText());
        InterestRate comp = rate(input.path("comp"));
        InterestRate mora = rate(input.path("mora"));
        BigDecimal capital = decimal(input.path("amount"));
        LocalDate due = LocalDate.parse(input.path("late").path("due").asText());
        int term = CommercialCalendar.daysBetween(purchaseDate.toLocalDate(), due);
        BigDecimal billed = engine.calculateSinglePaymentInterest(capital, comp, term);
        equal(billed, input.path("late").path("original"), context);
        var client = new Cliente(STORE_ID, USER_ID, "QA-FUZZ", DocumentType.DNI, "77000001", "Caso", "Decimal",
                "900000000", null, ClientStatus.ACTIVO, purchaseDate);
        CurrencyCode currency = CurrencyCode.valueOf(input.path("currency").asText());
        var condition = new CondicionCrediticia(client, currency, new BigDecimal("30000.00"), (short) 12,
                (short) input.path("cutoffDay").asInt(), LocalTime.parse(input.path("cutoffTime").asText()),
                (short) input.path("paymentDay").asInt(), comp.getType(), comp.getPeriod(), comp.getRate(),
                comp.getCompoundingDays().shortValue(), mora.getType(), mora.getPeriod(), mora.getRate(),
                mora.getCompoundingDays().shortValue(),
                true, purchaseDate);
        var purchase = new Compra(client, USER_ID, "QA-FUZZ", "Libro", purchaseDate, currency,
                PurchaseModality.PAGO_UNICO, (short) 1, capital, PurchaseStatus.REGISTRADA);
        var cutoff = new Corte(CLIENT_ID, LocalDateTime.parse(input.path("expected").path("cutoff").asText()),
                due, capital, billed, capital.add(billed), CutoffStatus.GENERADO);
        ReflectionTestUtils.setField(cutoff, "idCorte", CUTOFF_ID);
        var item = new ItemCorte(cutoff, PURCHASE_ID, null, CutoffItemType.COMPRA,
                capital, billed, capital.add(billed));
        when(items.findByCorteIdCorteOrderByTipoItemAsc(CUTOFF_ID)).thenReturn(List.of(item));
        when(purchases.findById(PURCHASE_ID)).thenReturn(Optional.of(purchase));

        int lateDays = input.path("lateDays").asInt();
        var evaluated = collections.evaluate(cutoff, condition, due.plusDays(lateDays));
        JsonNode expected = input.path("late");
        equal(evaluated.overdueCompensatory(), expected.path("extra"), context);
        equal(evaluated.moratoryInterest(), expected.path("mora"), context);
        equal(evaluated.totalDue(), expected.path("total"), context);
        var paid = allocations.allocatePayment(cutoff, evaluated.moratoryInterest(), evaluated.overdueCompensatory(),
                evaluated.totalDue(), PaymentMethod.EFECTIVO, null);
        assertThat(paid.moratoryInterestAllocated()).as(context).isEqualByComparingTo(evaluated.moratoryInterest());
        assertThat(paid.compensatoryInterestAllocated()).as(context)
                .isEqualByComparingTo(evaluated.totalCompensatory());
        assertThat(paid.capitalAllocated()).as(context).isEqualByComparingTo(capital);
        assertThat(paid.moratoryInterestAllocated().add(paid.compensatoryInterestAllocated())
                .add(paid.capitalAllocated())).as(context).isEqualByComparingTo(paid.totalPaid());
        assertThatThrownBy(() -> allocations.allocatePayment(cutoff, evaluated.moratoryInterest(),
                evaluated.overdueCompensatory(), evaluated.totalDue().subtract(CENT), PaymentMethod.EFECTIVO, null))
                .as(context).isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo("PARTIAL_PAYMENT_REJECTED"));

        int days = Math.min(term, input.path("earlyDays").asInt());
        var early = engine.calculateSinglePaymentInterest(capital, comp, days);
        equal(early, input.path("early").path("accrued"), context);
        assertThat(early).as(context).isBetween(BigDecimal.ZERO, billed);
        assertThat(engine.calculateSinglePaymentInterest(capital, comp, 0)).as(context).isZero();
        var earlyPaid = allocations.allocateEarlySettlement(capital, early, capital.add(early),
                PaymentMethod.EFECTIVO, null);
        equal(earlyPaid.totalPaid(), input.path("early").path("earlyTotal"), context);
        assertThat(earlyPaid.moratoryInterestAllocated()).as(context).isZero();
    }

    private static void checkTransit(InterestRate rate, String context) {
        BigDecimal daily = rate.toDailyEffective();
        BigDecimal monthly = rate.toMonthlyEffective();
        BigDecimal annual = rate.toAnnualEffective();
        assertTransit(rate, context + " daily to monthly", project(daily, 30), monthly, 30);
        assertTransit(rate, context + " daily to annual", project(daily, 360), annual, 360);
        assertTransit(rate, context + " monthly to annual", project(monthly, 12), annual, 360);
    }

    private static void assertTransit(InterestRate agreed, String context, BigDecimal projected,
                                      BigDecimal direct, int days) {
        BigDecimal difference = projected.subtract(direct).abs();
        assertThat(difference).as(context).isLessThanOrEqualTo(RATE_LIMIT);
        BigDecimal value = projected;
        if (!percent(projected).equals(percent(direct))) {
            BigDecimal midpoint = projected.setScale(9, RoundingMode.DOWN).add(RATE_HALF_UNIT);
            // Cross powers prove a rounding tie even when the intermediate root is irrational.
            int period = agreed.getPeriod().getDays();
            int interval = agreed.getType() == RateType.EFECTIVA ? period : agreed.getCompoundingDays();
            BigDecimal denominator = BigDecimal.valueOf(period);
            BigDecimal numerator = denominator.add(agreed.getRate().multiply(BigDecimal.valueOf(interval)));
            assertThat(numerator.pow(days)).as(context + " exact midpoint")
                    .isEqualByComparingTo(denominator.pow(days).multiply(BigDecimal.ONE.add(midpoint).pow(interval)));
            value = midpoint;
        }
        assertThat(percent(value)).as(context).isEqualTo(percent(direct));
    }

    private static void checkRateMonotonicity(InterestRate rate) {
        assertThat(raise(rate, ".0001").toAnnualEffective()).isGreaterThanOrEqualTo(rate.toAnnualEffective());
    }

    private static InterestRate raise(InterestRate rate, String delta) {
        return new InterestRate(rate.getType(), rate.getPeriod(), rate.getRate().add(new BigDecimal(delta)),
                rate.getCompoundingDays());
    }

    private static BigDecimal project(BigDecimal rate, int periods) {
        return BigDecimal.ONE.add(rate).pow(periods, MathContext.DECIMAL128).subtract(BigDecimal.ONE);
    }

    private static String percent(BigDecimal rate) {
        return rate.movePointRight(2).setScale(7, RoundingMode.HALF_UP).toPlainString();
    }

    private static InterestRate rate(JsonNode input) {
        return new InterestRate(RateType.valueOf(input.get(0).asText()), RatePeriod.valueOf(input.get(1).asText()),
                decimal(input.get(3)), input.get(2).asInt());
    }

    private static BigDecimal decimal(JsonNode node) {
        return new BigDecimal(node.asText());
    }

    private static void equal(BigDecimal actual, JsonNode expected, String context) {
        assertThat(actual).as(context).isEqualByComparingTo(decimal(expected));
    }

    private static String describe(JsonNode input) {
        var copy = (com.fasterxml.jackson.databind.node.ObjectNode) input.deepCopy();
        copy.remove(List.of("expected", "late", "early"));
        return copy.toString();
    }

    private static JsonNode readVectors() {
        try (var file = FinancialMathFuzzerTest.class.getResourceAsStream("/financial-math-vectors.json")) {
            return new ObjectMapper().readTree(Objects.requireNonNull(file, "Missing independent oracle fixture"));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read independent oracle fixture", exception);
        }
    }
}
