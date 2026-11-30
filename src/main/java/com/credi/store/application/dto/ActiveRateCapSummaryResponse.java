package com.credi.store.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Active BCRP compensatory and moratory TEA ceilings for a currency returned by
 * {@code GET /api/rate-caps/active}.
 *
 * @param currency governed currency ({@code PEN} or {@code USD})
 * @param compensatoriaMaxTea active compensatory annual effective rate ceiling
 * @param moratoriaMaxTea active moratory annual effective rate ceiling
 * @param vigenteDesde effective start date of the active rate cap
 * @param fuente normative BCRP circular reference
 */
public record ActiveRateCapSummaryResponse(
        CurrencyCode currency,
        BigDecimal compensatoriaMaxTea,
        BigDecimal moratoriaMaxTea,
        LocalDate vigenteDesde,
        String fuente) {
}
