package com.credi.store.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.RateCapService;
import com.credi.store.application.dto.ActiveRateCapSummaryResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * REST controller tests for {@link RateCapController}.
 */
@ExtendWith(MockitoExtension.class)
class RateCapControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private RateCapService rateCapService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(new RateCapController(rateCapService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying active BCRP ceiling lookup by currency.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/rate-caps/active?currency=USD returns USD ceilings cleanly.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getActiveRateCapsReturnsUsdSummary() throws Exception {
            // Arrange
            ActiveRateCapSummaryResponse summary = new ActiveRateCapSummaryResponse(
                    CurrencyCode.USD, new BigDecimal("1.0314"), new BigDecimal("0.1547"),
                    LocalDate.of(2026, 11, 1), "Circular BCRP");
            when(rateCapService.getActiveRateCapSummary(CurrencyCode.USD)).thenReturn(summary);

            // Act
            var res = mockMvc.perform(get("/api/rate-caps/active").param("currency", "USD"));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.currency").value("USD"))
                    .andExpect(jsonPath("$.compensatoriaMaxTea").value(1.0314));
        }
    }

    /**
     * Error-path tests verifying invalid currency codes and missing caps map to 400 and 404.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unsupported currency returns 400 and missing cap record returns 404.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsUnsupportedCurrencyAndMissingCap() throws Exception {
            // Arrange
            when(rateCapService.getActiveRateCapSummary(CurrencyCode.PEN))
                    .thenThrow(new ResourceNotFoundException("No hay tope configurado."));

            // Act
            var badCurrency = mockMvc.perform(get("/api/rate-caps/active").param("currency", "EUR"));
            var missing = mockMvc.perform(get("/api/rate-caps/active").param("currency", "PEN"));

            // Assert
            badCurrency.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            missing.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /**
     * Neutral-path tests verifying default PEN currency parameter and null service rejection.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies omitting currency defaults to PEN and null RateCapService is rejected.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void defaultsCurrencyToPenAndRejectsNullService() throws Exception {
            // Arrange
            ActiveRateCapSummaryResponse pen = new ActiveRateCapSummaryResponse(
                    CurrencyCode.PEN, new BigDecimal("1.1468"), new BigDecimal("0.1720"),
                    LocalDate.of(2026, 11, 1), "Circular BCRP");
            when(rateCapService.getActiveRateCapSummary(CurrencyCode.PEN)).thenReturn(pen);

            // Act
            var res = mockMvc.perform(get("/api/rate-caps/active"));
            Throwable nullThrown = catchThrowable(() -> new RateCapController(null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("PEN"));
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
