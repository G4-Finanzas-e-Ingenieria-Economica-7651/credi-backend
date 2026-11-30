package com.credi.shared.domain.valueobject;

/**
 * Supported commercial credit currencies in the Credi platform.
 *
 * <p>Persisted as ISO-4217 three-letter codes ({@code CHAR(3)}) in PostgreSQL
 * across credit lines, purchases, and BCRP rate cap parameters.</p>
 */
public enum CurrencyCode {
    PEN("S/"),
    USD("US$");

    private final String symbol;

    CurrencyCode(String symbol) {
        this.symbol = symbol;
    }

    /**
     * Returns the display currency symbol used in statements and receipts.
     *
     * @return currency symbol such as {@code S/} or {@code US$}
     */
    public String getSymbol() {
        return symbol;
    }

    /**
     * Parses a three-letter ISO currency code in a case-insensitive manner.
     *
     * @param code raw currency string
     * @return matching {@link CurrencyCode}
     * @throws IllegalArgumentException if the code is null or unsupported
     */
    public static CurrencyCode fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Currency code must not be blank.");
        }
        return CurrencyCode.valueOf(code.trim().toUpperCase());
    }
}
