package com.credi.store.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.store.domain.model.RateKind;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Regulatory BCRP interest rate cap DTO exposed to System Admin and storefront clients.
 *
 * @param id parameter UUID
 * @param currency governed currency code
 * @param rateKind compensatory or moratory classification
 * @param maxRateDecimal maximum allowed TEA as a decimal fraction (e.g. {@code 1.1468})
 * @param validFrom effective start date
 * @param validTo optional inclusive end date
 * @param source normative BCRP circular reference
 */
public record RateCapResponse(
        UUID id,
        CurrencyCode currency,
        RateKind rateKind,
        BigDecimal maxRateDecimal,
        LocalDate validFrom,
        LocalDate validTo,
        String source) {
}
