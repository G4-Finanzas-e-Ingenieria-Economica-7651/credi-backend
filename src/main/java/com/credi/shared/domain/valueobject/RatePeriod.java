package com.credi.shared.domain.valueobject;

/**
 * Reference time horizon of an agreed interest rate on a 360-day commercial year.
 *
 * <p>Maps each commercial period name to its exact day count used when transforming
 * effective or nominal rates to daily, monthly, annual, or arbitrary elapsed horizons.</p>
 */
public enum RatePeriod {
    DIARIA(1),
    QUINCENAL(15),
    MENSUAL(30),
    TRIMESTRAL(90),
    SEMESTRAL(180),
    ANUAL(360);

    private final int days;

    RatePeriod(int days) {
        this.days = days;
    }

    /**
     * Returns the commercial day length represented by this period.
     *
     * @return day count based on a 30-day month and 360-day year
     */
    public int getDays() {
        return days;
    }
}
