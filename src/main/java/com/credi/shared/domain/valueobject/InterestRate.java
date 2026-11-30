package com.credi.shared.domain.valueobject;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Agreed compensatory or moratory interest rate value object with arbitrary-day conversions.
 *
 * <p>Performs all conversions using {@link MathContext#DECIMAL128} (34 significant digits)
 * on a 360-day commercial year and 30-day commercial month, supporting both effective rates
 * and nominal rates with explicit compounding periods in days.</p>
 */
public final class InterestRate {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal COMMERCIAL_MONTH_DAYS = BigDecimal.valueOf(30);
    private static final BigDecimal COMMERCIAL_YEAR_DAYS = BigDecimal.valueOf(360);
    private static final BigDecimal EXP_SPLIT_THRESHOLD = new BigDecimal("0.1");

    private final RateType type;
    private final RatePeriod period;
    private final BigDecimal rate;
    private final Integer compoundingDays;

    /**
     * Constructs an interest rate specification and validates rate non-negativity and compounding rules.
     *
     * @param type effective or nominal classification
     * @param period reference horizon of the declared rate
     * @param rate decimal rate value (for example {@code 0.185} for 18.50%)
     * @param compoundingDays compounding interval in days when {@code type} is {@link RateType#NOMINAL}
     * @throws IllegalArgumentException if parameters are invalid or nominal compounding days are missing
     */
    public InterestRate(RateType type, RatePeriod period, BigDecimal rate, Integer compoundingDays) {
        this.type = Objects.requireNonNull(type, "Rate type must not be null.");
        this.period = Objects.requireNonNull(period, "Rate period must not be null.");
        this.rate = Objects.requireNonNull(rate, "Rate value must not be null.");
        if (rate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Interest rate must be greater than or equal to zero.");
        }
        if (type == RateType.NOMINAL) {
            if (compoundingDays == null || compoundingDays <= 0) {
                throw new IllegalArgumentException(
                        "Nominal interest rates require compoundingDays greater than zero.");
            }
            this.compoundingDays = compoundingDays;
        } else {
            if (compoundingDays != null && compoundingDays <= 0) {
                throw new IllegalArgumentException("Compounding days must be positive when provided.");
            }
            this.compoundingDays = compoundingDays;
        }
    }

    /**
     * Returns the rate classification (effective or nominal).
     *
     * @return rate type
     */
    public RateType getType() {
        return type;
    }

    /**
     * Returns the reference period of the declared rate.
     *
     * @return rate period
     */
    public RatePeriod getPeriod() {
        return period;
    }

    /**
     * Returns the raw decimal rate value.
     *
     * @return decimal rate (e.g. {@code 0.185} for 18.50%)
     */
    public BigDecimal getRate() {
        return rate;
    }

    /**
     * Returns the compounding interval in days when configured for nominal rates.
     *
     * @return compounding days, or {@code null} for effective rates
     */
    public Integer getCompoundingDays() {
        return compoundingDays;
    }

    /**
     * Converts this rate to its equivalent effective daily rate ({@code TED}) over 1 day.
     *
     * @return daily effective rate as a decimal with full internal precision
     */
    public BigDecimal toDailyEffective() {
        return toEffectiveForDays(1);
    }

    /**
     * Converts this rate to its equivalent effective monthly rate ({@code TEM}) over 30 commercial days.
     *
     * @return 30-day effective rate as a decimal with full internal precision
     */
    public BigDecimal toMonthlyEffective() {
        return toEffectiveForDays(COMMERCIAL_MONTH_DAYS.intValueExact());
    }

    /**
     * Converts this rate to its equivalent effective annual rate ({@code TEA}) over 360 commercial days.
     *
     * @return 360-day effective rate as a decimal with full internal precision
     */
    public BigDecimal toAnnualEffective() {
        return toEffectiveForDays(COMMERCIAL_YEAR_DAYS.intValueExact());
    }

    /**
     * Converts this rate to the effective compounded rate over an arbitrary number of elapsed days.
     *
     * @param days non-negative day count
     * @return effective rate for {@code days}, or zero when {@code days == 0} or {@code rate == 0}
     * @throws IllegalArgumentException if {@code days} is negative
     */
    public BigDecimal toEffectiveForDays(int days) {
        if (days < 0) {
            throw new IllegalArgumentException("Day count must not be negative.");
        }
        if (days == 0 || rate.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal base;
        BigDecimal exponent;
        if (type == RateType.EFECTIVA) {
            base = BigDecimal.ONE.add(rate, MC);
            exponent = BigDecimal.valueOf(days).divide(BigDecimal.valueOf(period.getDays()), MC);
        } else {
            BigDecimal compoundingPeriods = BigDecimal.valueOf(period.getDays())
                    .divide(BigDecimal.valueOf(compoundingDays), MC);
            BigDecimal perCompoundingRate = rate.divide(compoundingPeriods, MC);
            base = BigDecimal.ONE.add(perCompoundingRate, MC);
            exponent = BigDecimal.valueOf(days).divide(BigDecimal.valueOf(compoundingDays), MC);
        }
        return pow(base, exponent).subtract(BigDecimal.ONE, MC);
    }

    /**
     * Converts this rate to a 10-decimal rounded effective annual rate suitable for persistence and cap comparison.
     *
     * @return TEA scaled to 10 decimal places using half-up rounding
     */
    public BigDecimal toAnnualEffectiveRounded10() {
        return toAnnualEffective().setScale(10, RoundingMode.HALF_UP);
    }

    /**
     * Converts this rate to a 10-decimal rounded effective monthly rate matching {@code NUMERIC(18,10)}.
     *
     * @return TEM scaled to 10 decimal places using half-up rounding
     */
    public BigDecimal toMonthlyEffectiveRounded10() {
        return toMonthlyEffective().setScale(10, RoundingMode.HALF_UP);
    }

    private static BigDecimal pow(BigDecimal base, BigDecimal exponent) {
        if (exponent.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE;
        }
        if (base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }
        if (isExactInteger(exponent)) {
            int intExp = exponent.intValueExact();
            if (intExp >= 0) {
                return base.pow(intExp, MC);
            }
        }
        BigDecimal lnBase = ln(base);
        return exp(exponent.multiply(lnBase, MC));
    }

    private static boolean isExactInteger(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0;
    }

    private static BigDecimal ln(BigDecimal x) {
        BigDecimal adjusted = x;
        int halvings = 0;
        while (adjusted.compareTo(TWO) > 0) {
            adjusted = adjusted.sqrt(MC);
            halvings++;
        }
        while (adjusted.compareTo(BigDecimal.ONE.divide(TWO, MC)) < 0) {
            adjusted = adjusted.sqrt(MC);
            halvings++;
        }
        BigDecimal num = adjusted.subtract(BigDecimal.ONE, MC);
        BigDecimal den = adjusted.add(BigDecimal.ONE, MC);
        BigDecimal u = num.divide(den, MC);
        BigDecimal uSquared = u.multiply(u, MC);
        BigDecimal term = u;
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal epsilon = BigDecimal.ONE.scaleByPowerOfTen(-MC.getPrecision());
        for (int k = 1; k < 200; k += 2) {
            BigDecimal addend = term.divide(BigDecimal.valueOf(k), MC);
            sum = sum.add(addend, MC);
            if (addend.abs().compareTo(epsilon) <= 0) {
                break;
            }
            term = term.multiply(uSquared, MC);
        }
        BigDecimal result = TWO.multiply(sum, MC);
        if (halvings > 0) {
            result = result.multiply(TWO.pow(halvings, MC), MC);
        }
        return result;
    }

    private static BigDecimal exp(BigDecimal y) {
        int squarings = 0;
        BigDecimal scaled = y;
        while (scaled.abs().compareTo(EXP_SPLIT_THRESHOLD) > 0) {
            scaled = scaled.divide(TWO, MC);
            squarings++;
        }
        BigDecimal sum = BigDecimal.ONE;
        BigDecimal term = BigDecimal.ONE;
        BigDecimal epsilon = BigDecimal.ONE.scaleByPowerOfTen(-MC.getPrecision());
        for (int n = 1; n < 100; n++) {
            term = term.multiply(scaled, MC).divide(BigDecimal.valueOf(n), MC);
            sum = sum.add(term, MC);
            if (term.abs().compareTo(epsilon) <= 0) {
                break;
            }
        }
        for (int i = 0; i < squarings; i++) {
            sum = sum.multiply(sum, MC);
        }
        return sum;
    }
}
