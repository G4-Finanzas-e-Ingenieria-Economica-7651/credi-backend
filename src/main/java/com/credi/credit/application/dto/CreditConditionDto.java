package com.credi.credit.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Active credit line, cycle schedule, and contracted rate snapshot returned for a customer.
 *
 * @param id condition UUID
 * @param currency credit line currency ({@code PEN} or {@code USD})
 * @param creditLimit maximum approved credit limit
 * @param maxInstallments maximum permitted installment count
 * @param cutoffDay monthly billing cut-off day (1..28)
 * @param cutoffTime exact closing time on cut-off day
 * @param paymentDay monthly scheduled payment day (1..28)
 * @param compRateType compensatory rate type
 * @param compRatePeriod compensatory rate reference period
 * @param compRateDecimal contracted compensatory rate decimal fraction
 * @param compCapDays nominal compensatory compounding period in days or {@code null}
 * @param compMonthlyEffectiveRateDecimal derived 30-day effective monthly rate (TEM)
 * @param compAnnualEffectiveRateDecimal derived 360-day effective annual rate (TEA)
 * @param moraRateType moratory rate type
 * @param moraRatePeriod moratory rate reference period
 * @param moraRateDecimal contracted moratory rate decimal fraction
 * @param moraCapDays nominal moratory compounding period in days or {@code null}
 * @param moraAnnualEffectiveRateDecimal derived 360-day moratory TEA
 * @param acceptsLaw27291 electronic acceptance flag under Law 27291
 * @param validFrom Lima timestamp when this condition version took effect
 */
public record CreditConditionDto(
        UUID id,
        CurrencyCode currency,
        BigDecimal creditLimit,
        int maxInstallments,
        int cutoffDay,
        LocalTime cutoffTime,
        int paymentDay,
        RateType compRateType,
        RatePeriod compRatePeriod,
        BigDecimal compRateDecimal,
        Integer compCapDays,
        BigDecimal compMonthlyEffectiveRateDecimal,
        BigDecimal compAnnualEffectiveRateDecimal,
        RateType moraRateType,
        RatePeriod moraRatePeriod,
        BigDecimal moraRateDecimal,
        Integer moraCapDays,
        BigDecimal moraAnnualEffectiveRateDecimal,
        boolean acceptsLaw27291,
        LocalDateTime validFrom) {
}
