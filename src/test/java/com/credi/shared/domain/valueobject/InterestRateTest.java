package com.credi.shared.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link InterestRate} covering 360/30 commercial rate conversions.
 */
class InterestRateTest {

    /**
     * Positive-path tests for effective and nominal interest rate conversions with exact decimal assertions.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that TEA 18.50% converts to exact TEM 0.0142457 (0.0142457484) and TED 0.0004716.
         */
        @Test
        void shouldConvertTea1850ToExactTemAndTed() {
            // Arrange
            InterestRate tea = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);

            // Act
            BigDecimal temRaw = tea.toMonthlyEffective();
            BigDecimal tem10 = tea.toMonthlyEffectiveRounded10();
            BigDecimal tedRaw = tea.toDailyEffective();
            BigDecimal annual10 = tea.toAnnualEffectiveRounded10();

            // Assert
            assertThat(temRaw.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0142457");
            assertThat(tem10).isEqualByComparingTo("0.0142457484");
            assertThat(tedRaw.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0004716");
            assertThat(annual10).isEqualByComparingTo("0.1850000000");
        }

        /**
         * Verifies nominal annual rate (TNA 18.00%) with daily capitalization (p=1, m=360).
         */
        @Test
        void shouldConvertNominalAnnualDailyCompounding() {
            // Arrange
            InterestRate tnaDaily = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.1800"), 1);

            // Act
            BigDecimal ted = tnaDaily.toDailyEffective();
            BigDecimal tem = tnaDaily.toMonthlyEffective();
            BigDecimal tea = tnaDaily.toAnnualEffective();

            // Assert
            assertThat(ted).isEqualByComparingTo("0.0005000");
            assertThat(tem.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0151093");
            assertThat(tea.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.1971635");
            assertThat(tnaDaily.toMonthlyEffectiveRounded10()).isEqualByComparingTo("0.0151092592");
            assertThat(tnaDaily.toAnnualEffectiveRounded10()).isEqualByComparingTo("0.1971635075");
        }

        /**
         * Verifies nominal annual rate (TNA 18.00%) with monthly capitalization (p=30, m=12).
         */
        @Test
        void shouldConvertNominalAnnualMonthlyCompounding() {
            // Arrange
            InterestRate tnaMonthly = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.1800"), 30);

            // Act
            BigDecimal ted = tnaMonthly.toDailyEffective();
            BigDecimal tem = tnaMonthly.toMonthlyEffective();
            BigDecimal tea = tnaMonthly.toAnnualEffective();

            // Assert
            assertThat(ted.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0004964");
            assertThat(tem).isEqualByComparingTo("0.0150000");
            assertThat(tea.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.1956182");
            assertThat(tnaMonthly.toAnnualEffectiveRounded10()).isEqualByComparingTo("0.1956181715");
        }

        /**
         * Verifies rate accessors, integer exponent fast-path, and high-rate ln/exp convergence.
         */
        @Test
        void shouldSupportAccessorsAndHighRatePowerConversion() {
            // Arrange
            InterestRate highTea = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("1.5000"), null);
            InterestRate semestral = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.SEMESTRAL, new BigDecimal("0.1000"), null);

            // Act
            BigDecimal highAnnual = highTea.toAnnualEffective();
            BigDecimal highDaily = highTea.toDailyEffective();
            BigDecimal semestralToAnnual = semestral.toAnnualEffective();

            // Assert
            assertThat(highTea.getType()).isEqualTo(RateType.EFECTIVA);
            assertThat(highTea.getPeriod()).isEqualTo(RatePeriod.ANUAL);
            assertThat(highTea.getRate()).isEqualByComparingTo("1.5000");
            assertThat(highTea.getCompoundingDays()).isNull();
            assertThat(highAnnual).isEqualByComparingTo("1.5000");
            assertThat(highDaily.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.0025485");
            assertThat(semestralToAnnual).isEqualByComparingTo("0.2100");
        }

        /**
         * Verifies all nominal capitalizations p in {1, 15, 30, 90, 180, 360}
         * across commercial horizons {1, 30, 90, 180, 360} including multi-squaring exp paths.
         */
        @Test
        void shouldConvertAllNominalCapitalizationsAcrossAllHorizons() {
            // Arrange
            int[] capitalizations = {1, 15, 30, 90, 180, 360};
            int[] horizons = {1, 30, 90, 180, 360};
            BigDecimal nominalRate = new BigDecimal("0.1800");
            InterestRate highNominal = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("1.1000"), 30);

            // Act
            BigDecimal highAnnual = highNominal.toEffectiveForDays(270);

            // Assert
            assertThat(highAnnual).isGreaterThan(BigDecimal.ONE);
            for (int p : capitalizations) {
                InterestRate rate = new InterestRate(RateType.NOMINAL, RatePeriod.ANUAL, nominalRate, p);
                double perCap = 0.1800d / (360.0d / p);
                for (int d : horizons) {
                    BigDecimal actual = rate.toEffectiveForDays(d);
                    double expected = Math.pow(1.0d + perCap, (double) d / p) - 1.0d;
                    assertThat(Math.abs(actual.doubleValue() - expected)).isLessThan(1e-10d);
                }
                assertThat(rate.toEffectiveForDays(p).setScale(10, RoundingMode.HALF_UP))
                        .isEqualByComparingTo(BigDecimal.valueOf(perCap).setScale(10, RoundingMode.HALF_UP));
            }
        }
    }

    /**
     * Negative-path tests for invalid rate parameters, negative rates, and negative day counts.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that negative interest rates are rejected.
         */
        @Test
        void shouldRejectNegativeRate() {
            // Arrange
            BigDecimal negative = new BigDecimal("-0.01");

            // Act
            Throwable thrown = catchThrowable(
                    () -> new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, negative, null));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that nominal rates without positive compounding days are rejected.
         */
        @Test
        void shouldRejectNominalRateWithoutPositiveCompoundingDays() {
            // Arrange
            BigDecimal rate = new BigDecimal("0.15");

            // Act
            Throwable nullDaysThrown = catchThrowable(
                    () -> new InterestRate(RateType.NOMINAL, RatePeriod.ANUAL, rate, null));
            Throwable zeroDaysThrown = catchThrowable(
                    () -> new InterestRate(RateType.NOMINAL, RatePeriod.ANUAL, rate, 0));
            Throwable invalidEffDaysThrown = catchThrowable(
                    () -> new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, rate, 0));

            // Assert
            assertThat(nullDaysThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(zeroDaysThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(invalidEffDaysThrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that negative day counts in {@link InterestRate#toEffectiveForDays(int)} are rejected.
         */
        @Test
        void shouldRejectNegativeDayCount() {
            // Arrange
            InterestRate tea = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);

            // Act
            Throwable thrown = catchThrowable(() -> tea.toEffectiveForDays(-1));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path and boundary tests for zero rates, zero elapsed days, and non-annual periods.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that a 0.0000000% rate produces zero without division-by-zero errors.
         */
        @Test
        void shouldHandleZeroRateWithoutDivisionByZero() {
            // Arrange
            InterestRate zeroTea = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0000000"), null);
            InterestRate zeroTna = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.0000000"), 30);

            // Act
            BigDecimal teaToTem = zeroTea.toMonthlyEffective();
            BigDecimal tnaToTed = zeroTna.toDailyEffective();
            BigDecimal zeroAnnual10 = zeroTea.toAnnualEffectiveRounded10();

            // Assert
            assertThat(teaToTem).isEqualByComparingTo("0.0000000");
            assertThat(tnaToTed).isEqualByComparingTo("0.0000000");
            assertThat(zeroAnnual10).isEqualByComparingTo("0.0000000000");
        }

        /**
         * Verifies that zero elapsed days yields zero effective rate and retains nominal compounding metadata.
         */
        @Test
        void shouldReturnZeroForZeroElapsedDaysAndPreserveMetadata() {
            // Arrange
            InterestRate tea = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);
            InterestRate tna = new InterestRate(RateType.NOMINAL, RatePeriod.TRIMESTRAL, new BigDecimal("0.06"), 30);

            // Act
            BigDecimal effectiveZeroDays = tea.toEffectiveForDays(0);
            BigDecimal tnaMonthly = tna.toMonthlyEffective();

            // Assert
            assertThat(effectiveZeroDays).isEqualByComparingTo("0.0000000");
            assertThat(tna.getCompoundingDays()).isEqualTo(30);
            assertThat(tnaMonthly).isEqualByComparingTo("0.0200000");
        }
    }
}
