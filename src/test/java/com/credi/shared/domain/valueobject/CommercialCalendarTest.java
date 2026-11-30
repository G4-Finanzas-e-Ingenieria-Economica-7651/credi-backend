package com.credi.shared.domain.valueobject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link CommercialCalendar} verifying 360-day calendar math and cut-off boundaries.
 */
class CommercialCalendarTest {

    /**
     * Positive-path tests for elapsed days and billing cycle resolution.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that a purchase at exact cut-off 23:59:00 enters the current month's cut-off.
         */
        @Test
        void shouldIncludePurchaseAtExactCutoffTime() {
            // Arrange
            LocalDateTime purchase = LocalDateTime.of(2026, 3, 15, 23, 59, 0);
            LocalTime cutoffTime = LocalTime.of(23, 59, 0);

            // Act
            CycleResolution resolution = CommercialCalendar.resolveCycleForPurchase(purchase, 15, cutoffTime, 5);

            // Assert
            assertThat(resolution.cutOffDateTime()).isEqualTo(LocalDateTime.of(2026, 3, 15, 23, 59, 0));
            assertThat(resolution.paymentDate()).isEqualTo(LocalDate.of(2026, 4, 5));
        }

        /**
         * Verifies that a purchase one second after cut-off (23:59:01) rolls into the next month's cut-off.
         */
        @Test
        void shouldRollPurchaseOneSecondAfterCutoffToNextMonth() {
            // Arrange
            LocalDateTime purchase = LocalDateTime.of(2026, 3, 15, 23, 59, 1);
            LocalTime cutoffTime = LocalTime.of(23, 59, 0);

            // Act
            CycleResolution resolution = CommercialCalendar.resolveCycleForPurchase(purchase, 15, cutoffTime, 5);

            // Assert
            assertThat(resolution.cutOffDateTime()).isEqualTo(LocalDateTime.of(2026, 4, 15, 23, 59, 0));
            assertThat(resolution.paymentDate()).isEqualTo(LocalDate.of(2026, 5, 5));
        }

        /**
         * Verifies payment month is same month when diaPago exceeds diaCorte, else next month.
         */
        @Test
        void shouldResolvePaymentMonthBasedOnDiaPagoRelativeToDiaCorte() {
            // Arrange
            LocalDateTime purchase = LocalDateTime.of(2026, 3, 10, 12, 0, 0);
            LocalTime cutoffTime = LocalTime.of(23, 59, 0);

            // Act
            CycleResolution sameMonthPayment = CommercialCalendar.resolveCycleForPurchase(purchase, 10, cutoffTime, 25);
            CycleResolution nextMonthPayment = CommercialCalendar.resolveCycleForPurchase(purchase, 10, cutoffTime, 10);

            // Assert
            assertThat(sameMonthPayment.paymentDate()).isEqualTo(LocalDate.of(2026, 3, 25));
            assertThat(nextMonthPayment.paymentDate()).isEqualTo(LocalDate.of(2026, 4, 10));
        }

        /**
         * Verifies {@link CommercialCalendar#daysBetween(LocalDate, LocalDate)} computes exact elapsed days.
         */
        @Test
        void shouldComputeExactDaysBetween() {
            // Arrange
            LocalDate start = LocalDate.of(2026, 10, 12);
            LocalDate end = LocalDate.of(2026, 11, 5);

            // Act
            int days = CommercialCalendar.daysBetween(start, end);

            // Assert
            assertThat(days).isEqualTo(24);
        }
    }

    /**
     * Negative-path tests for invalid cycle days, reversed dates, and null arguments.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that {@link CommercialCalendar#daysBetween(LocalDate, LocalDate)} rejects reversed dates.
         */
        @Test
        void shouldRejectEndDateBeforeStartDate() {
            // Arrange
            LocalDate start = LocalDate.of(2026, 3, 15);
            LocalDate end = LocalDate.of(2026, 3, 14);

            // Act
            Throwable thrown = catchThrowable(() -> CommercialCalendar.daysBetween(start, end));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that cycle days outside the allowed ranges (cut-off 1..28, payment 1..30) are rejected.
         */
        @Test
        void shouldRejectCycleDaysOutsideAllowedRange() {
            // Arrange
            LocalDateTime purchase = LocalDateTime.of(2026, 3, 10, 10, 0, 0);
            LocalTime cutoff = LocalTime.of(23, 59, 0);

            // Act
            Throwable zeroCutoffThrown = catchThrowable(
                    () -> CommercialCalendar.resolveCycleForPurchase(purchase, 0, cutoff, 10));
            Throwable highCutoffThrown = catchThrowable(
                    () -> CommercialCalendar.resolveCycleForPurchase(purchase, 29, cutoff, 10));
            Throwable highPayDayThrown = catchThrowable(
                    () -> CommercialCalendar.resolveCycleForPurchase(purchase, 10, cutoff, 31));

            // Assert
            assertThat(zeroCutoffThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(highCutoffThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(highPayDayThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path and boundary tests for zero elapsed days and min/max cycle day bounds.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that {@link CommercialCalendar#daysBetween(LocalDate, LocalDate)} returns zero on equal dates.
         */
        @Test
        void shouldReturnZeroWhenStartEqualsEndDate() {
            // Arrange
            LocalDate date = LocalDate.of(2026, 6, 15);

            // Act
            int days = CommercialCalendar.daysBetween(date, date);

            // Assert
            assertThat(days).isZero();
        }

        /**
         * Verifies that boundary cycle days 1 and 28 resolve without error and payment day 30 clamps in February.
         */
        @Test
        void shouldAcceptBoundaryCycleDaysAndClampPaymentDayThirtyInFebruary() {
            // Arrange
            LocalDateTime febNonLeapPurchase = LocalDateTime.of(2026, 2, 1, 8, 0, 0);
            LocalDateTime febLeapPurchase = LocalDateTime.of(2028, 2, 1, 8, 0, 0);
            LocalTime cutoff = LocalTime.of(20, 0, 0);

            // Act
            CycleResolution resolved28 = CommercialCalendar.resolveCycleForPurchase(
                    febNonLeapPurchase, 1, cutoff, 28);
            CycleResolution resolvedNonLeap30 = CommercialCalendar.resolveCycleForPurchase(
                    febNonLeapPurchase, 1, cutoff, 30);
            CycleResolution resolvedLeap30 = CommercialCalendar.resolveCycleForPurchase(
                    febLeapPurchase, 1, cutoff, 30);

            // Assert
            assertThat(resolved28.cutOffDateTime()).isEqualTo(LocalDateTime.of(2026, 2, 1, 20, 0, 0));
            assertThat(resolved28.paymentDate()).isEqualTo(LocalDate.of(2026, 2, 28));
            assertThat(resolvedNonLeap30.paymentDate()).isEqualTo(LocalDate.of(2026, 2, 28));
            assertThat(resolvedLeap30.paymentDate()).isEqualTo(LocalDate.of(2028, 2, 29));
        }
    }
}
