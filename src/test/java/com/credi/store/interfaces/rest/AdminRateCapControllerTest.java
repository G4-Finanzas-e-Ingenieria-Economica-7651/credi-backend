package com.credi.store.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.RateCapService;
import com.credi.store.application.dto.CreateRateCapRequest;
import com.credi.store.application.dto.RateCapResponse;
import com.credi.store.domain.model.RateKind;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link AdminRateCapController}.
 */
@ExtendWith(MockitoExtension.class)
class AdminRateCapControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private RateCapService rateCapService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminRateCapController(rateCapService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying listing and creating BCRP rate cap versions.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET and POST /api/admin/rate-caps return 200 and 201 payloads.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listAndCreateRateCapReturnExpectedResponses() throws Exception {
            // Arrange
            UUID id = UUID.randomUUID();
            RateCapResponse dto = new RateCapResponse(
                    id, CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.1468"),
                    LocalDate.of(2026, 11, 1), LocalDate.of(2027, 4, 30), "Circular BCRP");
            CreateRateCapRequest req = new CreateRateCapRequest(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.1468"),
                    LocalDate.of(2026, 11, 1), LocalDate.of(2027, 4, 30), "Circular BCRP");
            when(rateCapService.listAllRateCaps()).thenReturn(List.of(dto));
            when(rateCapService.createRateCap(any())).thenReturn(dto);

            // Act
            var listRes = mockMvc.perform(get("/api/admin/rate-caps"));
            var createRes = mockMvc.perform(post("/api/admin/rate-caps")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id.toString()));
            createRes.andExpect(status().isCreated()).andExpect(jsonPath("$.source").value("Circular BCRP"));
        }
    }

    /**
     * Error-path tests verifying bean validation and duplicate start-date errors.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid payload returns 400 and duplicate start date returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidPayloadAndDuplicateEffectiveDate() throws Exception {
            // Arrange
            CreateRateCapRequest dupReq = new CreateRateCapRequest(
                    CurrencyCode.PEN, RateKind.MORATORIA, new BigDecimal("0.1720"),
                    LocalDate.of(2026, 11, 1), null, "BCRP");
            when(rateCapService.createRateCap(any())).thenThrow(
                    new BusinessRuleViolationException("DUPLICATE_RATE_CAP_DATE", "Duplicado"));

            // Act
            var invalidRes = mockMvc.perform(post("/api/admin/rate-caps")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var dupRes = mockMvc.perform(post("/api/admin/rate-caps")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(dupReq)));

            // Assert
            invalidRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            dupRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("DUPLICATE_RATE_CAP_DATE"));
        }
    }

    /**
     * Neutral-path tests verifying empty rate-cap list and null constructor rejection.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies empty list serialization and constructor null check.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsEmptyListAndRejectsNullService() throws Exception {
            // Arrange
            when(rateCapService.listAllRateCaps()).thenReturn(List.of());

            // Act
            var res = mockMvc.perform(get("/api/admin/rate-caps"));
            Throwable nullThrown = catchThrowable(() -> new AdminRateCapController(null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
