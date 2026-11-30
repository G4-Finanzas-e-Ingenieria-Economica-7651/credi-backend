package com.credi.shared.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Money} and {@link CurrencyCode}.
 */
class MoneyTest {

    /**
     * Positive-path tests for valid monetary construction, arithmetic, comparisons, and formatting.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that {@link Money#of(BigDecimal, CurrencyCode)} normalizes scale to 2 using HALF_UP rounding.
         */
        @Test
        void shouldNormalizeAmountToScaleTwoWithHalfUp() {
            // Arrange
            BigDecimal raw = new BigDecimal("142.855");

            // Act
            Money money = Money.of(raw, CurrencyCode.PEN);

            // Assert
            assertThat(money.amount()).isEqualByComparingTo("142.86");
            assertThat(money.currency()).isEqualTo(CurrencyCode.PEN);
        }

        /**
         * Verifies that {@link Money#of(String, CurrencyCode)} trims whitespace and parses decimal strings.
         */
        @Test
        void shouldParseTrimmedStringAmount() {
            // Arrange
            String raw = "  99.905  ";

            // Act
            Money money = Money.of(raw, CurrencyCode.USD);

            // Assert
            assertThat(money.amount()).isEqualByComparingTo("99.91");
            assertThat(money.currency()).isEqualTo(CurrencyCode.USD);
        }

        /**
         * Verifies that {@link Money#add(Money)} and {@link Money#subtract(Money)} compute exact results.
         */
        @Test
        void shouldAddAndSubtractSameCurrency() {
            // Arrange
            Money a = Money.of("100.50", CurrencyCode.PEN);
            Money b = Money.of("25.25", CurrencyCode.PEN);

            // Act
            Money sum = a.add(b);
            Money diff = a.subtract(b);

            // Assert
            assertThat(sum.amount()).isEqualByComparingTo("125.75");
            assertThat(diff.amount()).isEqualByComparingTo("75.25");
        }

        /**
         * Verifies that {@link Money#max(Money)}, {@link Money#min(Money)}, and predicates evaluate correctly.
         */
        @Test
        void shouldCompareAndSelectMinMax() {
            // Arrange
            Money lower = Money.of("50.00", CurrencyCode.PEN);
            Money higher = Money.of("75.00", CurrencyCode.PEN);

            // Act
            Money max = lower.max(higher);
            Money min = lower.min(higher);
            boolean gt = higher.isGreaterThan(lower);
            boolean gte = higher.isGreaterThanOrEqual(higher);
            Money positive = higher.requirePositive("amount");

            // Assert
            assertThat(max).isEqualTo(higher);
            assertThat(min).isEqualTo(lower);
            assertThat(gt).isTrue();
            assertThat(gte).isTrue();
            assertThat(positive).isEqualTo(higher);
        }

        /**
         * Verifies that {@link Money#formatted()} and {@link CurrencyCode#fromCode(String)} handle PEN and USD.
         */
        @Test
        void shouldFormatWithCurrencySymbolAndParseCurrencyCode() {
            // Arrange
            Money penMoney = Money.of("142.85", CurrencyCode.PEN);
            Money usdMoney = Money.of("12.50", CurrencyCode.USD);

            // Act
            String penFormatted = penMoney.formatted();
            String usdFormatted = usdMoney.formatted();
            CurrencyCode parsedUsd = CurrencyCode.fromCode(" usd ");

            // Assert
            assertThat(penFormatted).isEqualTo("S/ 142.85");
            assertThat(usdFormatted).isEqualTo("US$ 12.50");
            assertThat(parsedUsd).isEqualTo(CurrencyCode.USD);
        }
    }

    /**
     * Negative-path tests for null inputs, blank strings, currency mismatches, and sign validations.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that null amount throws {@link IllegalArgumentException}.
         */
        @Test
        void shouldRejectNullAmount() {
            // Arrange
            BigDecimal nullAmount = null;

            // Act
            Throwable thrown = catchThrowable(() -> new Money(nullAmount, CurrencyCode.PEN));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that null currency throws {@link IllegalArgumentException}.
         */
        @Test
        void shouldRejectNullCurrency() {
            // Arrange
            BigDecimal validAmount = BigDecimal.TEN;

            // Act
            Throwable thrown = catchThrowable(() -> new Money(validAmount, null));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that blank or null string amounts throw {@link IllegalArgumentException}.
         */
        @Test
        void shouldRejectBlankOrNullStringAmount() {
            // Arrange
            String blank = "   ";

            // Act
            Throwable thrownBlank = catchThrowable(() -> Money.of(blank, CurrencyCode.PEN));
            Throwable thrownNull = catchThrowable(() -> Money.of((String) null, CurrencyCode.PEN));

            // Assert
            assertThat(thrownBlank).isInstanceOf(IllegalArgumentException.class);
            assertThat(thrownNull).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that arithmetic and comparison across different currencies throw {@link IllegalArgumentException}.
         */
        @Test
        void shouldRejectCurrencyMismatch() {
            // Arrange
            Money pen = Money.of("10.00", CurrencyCode.PEN);
            Money usd = Money.of("10.00", CurrencyCode.USD);

            // Act
            Throwable addThrown = catchThrowable(() -> pen.add(usd));
            Throwable subThrown = catchThrowable(() -> pen.subtract(usd));
            Throwable cmpThrown = catchThrowable(() -> pen.isGreaterThan(usd));

            // Assert
            assertThat(addThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(subThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(cmpThrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that {@link Money#requireNonNegative(String)} and {@link Money#requirePositive(String)} reject.
         */
        @Test
        void shouldRejectInvalidSignsOnRequireMethods() {
            // Arrange
            Money negative = Money.of("-0.01", CurrencyCode.PEN);
            Money zero = Money.zero(CurrencyCode.PEN);

            // Act
            Throwable negThrown = catchThrowable(() -> negative.requireNonNegative("amount"));
            Throwable posThrown = catchThrowable(() -> zero.requirePositive("amount"));
            Throwable blankCodeThrown = catchThrowable(() -> CurrencyCode.fromCode("  "));

            // Assert
            assertThat(negThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(posThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(blankCodeThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path and boundary tests for zero values and equality semantics.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that {@link Money#zero(CurrencyCode)} creates a zero amount with neutral sign predicates.
         */
        @Test
        void shouldCreateZeroWithNeutralSign() {
            // Arrange
            CurrencyCode currency = CurrencyCode.PEN;

            // Act
            Money zero = Money.zero(currency);

            // Assert
            assertThat(zero.amount()).isEqualByComparingTo("0.00");
            assertThat(zero.isPositive()).isFalse();
            assertThat(zero.isNegative()).isFalse();
            assertThat(zero.requireNonNegative("balance")).isEqualTo(zero);
        }

        /**
         * Verifies that {@link Money#max(Money)} and {@link Money#min(Money)} return equal instances on ties.
         */
        @Test
        void shouldReturnEqualValueForMaxAndMinWhenEqual() {
            // Arrange
            Money first = Money.of("10.00", CurrencyCode.USD);
            Money second = Money.of("10.000", CurrencyCode.USD);

            // Act
            Money max = first.max(second);
            Money min = first.min(second);
            boolean gte = first.isGreaterThanOrEqual(second);
            boolean gt = first.isGreaterThan(second);

            // Assert
            assertThat(max).isEqualTo(first);
            assertThat(min).isEqualTo(first);
            assertThat(gte).isTrue();
            assertThat(gt).isFalse();
        }
    }
}
