package com.credi.billing.application.dto;

import java.math.BigDecimal;

/**
 * Art. 1257 C.C. legal waterfall allocation breakdown (mora, compensatory interest, capital).
 *
 * @param mora moratory interest due or allocated first
 * @param interesCompensatorio compensatory interest due or allocated second
 * @param capital collectible principal due or allocated third
 * @param total sum of all three components
 */
public record PaymentAllocationBreakdownDto(
        BigDecimal mora,
        BigDecimal interesCompensatorio,
        BigDecimal capital,
        BigDecimal total) {
}
