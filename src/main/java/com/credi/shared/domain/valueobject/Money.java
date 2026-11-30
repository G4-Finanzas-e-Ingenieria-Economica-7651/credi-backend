package com.credi.shared.domain.valueobject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Monetary value object normalized to scale 2 with {@link RoundingMode#HALF_UP}.
 *
 * <p>Enforces single-currency arithmetic and matches PostgreSQL {@code NUMERIC(14,2)}
 * ledger columns used for purchases, installments, cut-off statements, and payments.</p>
 *
 * @param amount monetary magnitude scaled to two decimal places
 * @param currency ISO currency of the amount
 */
public record Money(BigDecimal amount, CurrencyCode currency) {

    /**
     * Normalizes the monetary amount to scale 2 using half-up rounding.
     *
     * @param amount raw monetary amount
     * @param currency currency code
     * @throws IllegalArgumentException if either component is null
     */
    public Money {
        if (amount == null) {
            throw new IllegalArgumentException("Monetary amount must not be null.");
        }
        if (currency == null) {
            throw new IllegalArgumentException("Currency code must not be null.");
        }
        amount = amount.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Creates a zero monetary value for the supplied currency.
     *
     * @param currency target currency
     * @return zero amount in the specified currency
     */
    public static Money zero(CurrencyCode currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    /**
     * Creates a {@link Money} instance from a decimal amount and currency.
     *
     * @param amount raw decimal value
     * @param currency currency code
     * @return normalized monetary value
     */
    public static Money of(BigDecimal amount, CurrencyCode currency) {
        return new Money(amount, currency);
    }

    /**
     * Creates a {@link Money} instance from a decimal string representation.
     *
     * @param amount numeric string such as {@code "142.85"}
     * @param currency currency code
     * @return normalized monetary value
     */
    public static Money of(String amount, CurrencyCode currency) {
        if (amount == null || amount.isBlank()) {
            throw new IllegalArgumentException("Monetary string amount must not be blank.");
        }
        return new Money(new BigDecimal(amount.trim()), currency);
    }

    /**
     * Sums another monetary value of the same currency.
     *
     * @param other augend money value
     * @return combined monetary amount
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public Money add(Money other) {
        requireSameCurrency(other);
        return new Money(this.amount.add(other.amount), this.currency);
    }

    /**
     * Subtracts another monetary value of the same currency.
     *
     * @param other subtrahend money value
     * @return difference monetary amount
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public Money subtract(Money other) {
        requireSameCurrency(other);
        return new Money(this.amount.subtract(other.amount), this.currency);
    }

    /**
     * Returns the larger of this monetary value and another of the same currency.
     *
     * @param other candidate monetary value
     * @return greater monetary amount
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public Money max(Money other) {
        requireSameCurrency(other);
        return this.amount.compareTo(other.amount) >= 0 ? this : other;
    }

    /**
     * Returns the smaller of this monetary value and another of the same currency.
     *
     * @param other candidate monetary value
     * @return lesser monetary amount
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public Money min(Money other) {
        requireSameCurrency(other);
        return this.amount.compareTo(other.amount) <= 0 ? this : other;
    }

    /**
     * Checks whether this monetary value is strictly greater than another of the same currency.
     *
     * @param other comparison value
     * @return {@code true} when strictly greater
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public boolean isGreaterThan(Money other) {
        requireSameCurrency(other);
        return this.amount.compareTo(other.amount) > 0;
    }

    /**
     * Checks whether this monetary value is greater than or equal to another of the same currency.
     *
     * @param other comparison value
     * @return {@code true} when greater than or equal
     * @throws IllegalArgumentException if currencies differ or {@code other} is null
     */
    public boolean isGreaterThanOrEqual(Money other) {
        requireSameCurrency(other);
        return this.amount.compareTo(other.amount) >= 0;
    }

    /**
     * Checks whether the amount is strictly positive.
     *
     * @return {@code true} when amount is greater than zero
     */
    public boolean isPositive() {
        return this.amount.compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Checks whether the amount is negative.
     *
     * @return {@code true} when amount is less than zero
     */
    public boolean isNegative() {
        return this.amount.compareTo(BigDecimal.ZERO) < 0;
    }

    /**
     * Validates that the monetary value is greater than or equal to zero.
     *
     * @param fieldName descriptive name for error reporting
     * @return this monetary instance when valid
     * @throws IllegalArgumentException if the amount is negative
     */
    public Money requireNonNegative(String fieldName) {
        if (isNegative()) {
            throw new IllegalArgumentException(fieldName + " must not be negative.");
        }
        return this;
    }

    /**
     * Validates that the monetary value is strictly positive.
     *
     * @param fieldName descriptive name for error reporting
     * @return this monetary instance when valid
     * @throws IllegalArgumentException if the amount is zero or negative
     */
    public Money requirePositive(String fieldName) {
        if (!isPositive()) {
            throw new IllegalArgumentException(fieldName + " must be greater than zero.");
        }
        return this;
    }

    /**
     * Formats the monetary value with its currency symbol and two decimal places.
     *
     * @return formatted display string such as {@code S/ 142.85}
     */
    public String formatted() {
        return currency.getSymbol() + " " + amount.toPlainString();
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "Comparison monetary value must not be null.");
        if (this.currency != other.currency) {
            throw new IllegalArgumentException(
                    "Currency mismatch: cannot combine " + this.currency + " with " + other.currency);
        }
    }
}
