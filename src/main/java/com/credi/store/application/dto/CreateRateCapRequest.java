package com.credi.store.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.store.domain.model.RateKind;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request payload to publish a new version of a BCRP statutory rate ceiling.
 *
 * @param currency governed currency code
 * @param rateKind compensatory or moratory rate cap classification
 * @param maxRateDecimal maximum allowed annual effective rate as a decimal fraction
 * @param validFrom effective start date
 * @param validTo optional inclusive end date
 * @param source normative circular reference
 */
public record CreateRateCapRequest(
        @NotNull(message = "La moneda es obligatoria.") CurrencyCode currency,
        @NotNull(message = "El tipo de tasa es obligatorio.") RateKind rateKind,
        @NotNull(message = "El valor máximo es obligatorio.")
        @DecimalMin(value = "0.0", message = "El tope máximo no puede ser negativo.")
        BigDecimal maxRateDecimal,
        @NotNull(message = "La fecha de inicio de vigencia es obligatoria.") LocalDate validFrom,
        LocalDate validTo,
        @NotBlank(message = "La fuente normativa es obligatoria.") String source) {
}
