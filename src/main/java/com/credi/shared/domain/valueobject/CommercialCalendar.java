package com.credi.shared.domain.valueobject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Commercial calendar conventions (360-day year, 30-day month) and billing cycle resolution.
 *
 * <p>Determines exact elapsed day counts between calendar dates for daily effective compounding
 * and resolves the applicable monthly cut-off and payment due date for a purchase timestamp.</p>
 */
public final class CommercialCalendar {

    /** Number of days in a standard Peruvian commercial financial year. */
    public static final int COMMERCIAL_YEAR_DAYS = 360;

    /** Number of days in a standard commercial month for installment amortization. */
    public static final int COMMERCIAL_MONTH_DAYS = 30;

    private static final int MIN_CYCLE_DAY = 1;
    private static final int MAX_CUTOFF_DAY = 28;
    private static final int MAX_PAYMENT_DAY = 30;

    private CommercialCalendar() {
    }

    /**
     * Returns {@code monthDate} adjusted to {@code targetDay}, clamping to the month's last valid day.
     *
     * @param monthDate any date in the target month
     * @param targetDay desired day of month (1..31)
     * @return clamped calendar date within the same month
     */
    public static LocalDate withClampedDay(LocalDate monthDate, int targetDay) {
        Objects.requireNonNull(monthDate, "Month date must not be null.");
        int clampedDay = Math.min(Math.max(targetDay, MIN_CYCLE_DAY), monthDate.lengthOfMonth());
        return monthDate.withDayOfMonth(clampedDay);
    }

    /**
     * Computes exact elapsed days between {@code startDate} (inclusive) and {@code endDate} (exclusive).
     *
     * @param startDate initial date
     * @param endDate target date
     * @return non-negative elapsed days
     * @throws IllegalArgumentException if either date is null or {@code endDate} precedes {@code startDate}
     */
    public static int daysBetween(LocalDate startDate, LocalDate endDate) {
        Objects.requireNonNull(startDate, "Start date must not be null.");
        Objects.requireNonNull(endDate, "End date must not be null.");
        long diff = ChronoUnit.DAYS.between(startDate, endDate);
        if (diff < 0) {
            throw new IllegalArgumentException(
                    "End date " + endDate + " must not precede start date " + startDate + ".");
        }
        return Math.toIntExact(diff);
    }

    /**
     * Resolves the billing cut-off timestamp and scheduled payment date for a purchase.
     *
     * <p>Purchases registered at or before the current month's cut-off timestamp enter that cut-off;
     * purchases registered strictly after the cut-off roll into the next month's cut-off.
     * When {@code diaPago <= diaCorte}, the payment date falls in the month following the cut-off.</p>
     *
     * @param purchaseDateTime purchase date and time
     * @param diaCorte configured monthly cut-off day between 1 and 28
     * @param horaCorte configured cut-off time of day
     * @param diaPago configured monthly payment day between 1 and 30
     * @return resolved cut-off timestamp and cycle payment date
     * @throws IllegalArgumentException if cycle day bounds or non-null invariants are violated
     */
    public static CycleResolution resolveCycleForPurchase(
            LocalDateTime purchaseDateTime,
            int diaCorte,
            LocalTime horaCorte,
            int diaPago) {
        Objects.requireNonNull(purchaseDateTime, "Purchase date-time must not be null.");
        Objects.requireNonNull(horaCorte, "Cut-off time must not be null.");
        validateDayRange(diaCorte, MAX_CUTOFF_DAY, "diaCorte");
        validateDayRange(diaPago, MAX_PAYMENT_DAY, "diaPago");

        LocalDateTime candidateCutOff = LocalDateTime.of(
                purchaseDateTime.getYear(),
                purchaseDateTime.getMonth(),
                diaCorte,
                horaCorte.getHour(),
                horaCorte.getMinute(),
                horaCorte.getSecond());

        LocalDateTime effectiveCutOff = purchaseDateTime.isAfter(candidateCutOff)
                ? candidateCutOff.plusMonths(1)
                : candidateCutOff;

        LocalDate cutOffDate = effectiveCutOff.toLocalDate();
        LocalDate paymentMonth = diaPago <= diaCorte ? cutOffDate.plusMonths(1) : cutOffDate;
        LocalDate paymentDate = withClampedDay(paymentMonth, diaPago);

        return new CycleResolution(effectiveCutOff, paymentDate);
    }

    private static void validateDayRange(int day, int maxDay, String fieldName) {
        if (day < MIN_CYCLE_DAY || day > maxDay) {
            throw new IllegalArgumentException(fieldName + " must be between 1 and " + maxDay + ".");
        }
    }
}
