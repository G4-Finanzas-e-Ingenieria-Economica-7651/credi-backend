package com.credi.shared.domain.valueobject;

/**
 * Classification of agreed interest rates under Peruvian financial conventions.
 *
 * <p>Distinguishes compound effective rates ({@link #EFECTIVA}) from nominal rates
 * ({@link #NOMINAL}) that require an explicit compounding period in days.</p>
 */
public enum RateType {
    EFECTIVA,
    NOMINAL
}
