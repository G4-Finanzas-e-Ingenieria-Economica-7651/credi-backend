package com.credi.billing.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.billing.application.CollectionService;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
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
 * REST controller tests for {@link CollectionController}.
 */
@ExtendWith(MockitoExtension.class)
class CollectionControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CollectionService collectionService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(new CollectionController(collectionService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying pending cut-off lookup for cash-desk collection.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/store/collections/client/{id} returns Art. 1257 summary and projected credit.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getPendingCollectionReturnsSummary() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID cutoffId = UUID.randomUUID();
            CollectionPendingSummaryResponse summary = new CollectionPendingSummaryResponse(
                    cutoffId, clientId, "CLI-001", "Maria Mendoza", "72819043", "+51 987654321",
                    CurrencyCode.PEN, LocalDate.of(2026, 11, 5), 5, new BigDecimal("500.00"),
                    new BigDecimal("75.17"), new BigDecimal("142.85"),
                    new PaymentAllocationBreakdownDto(
                            new BigDecimal("0.07"), new BigDecimal("4.75"),
                            new BigDecimal("138.03"), new BigDecimal("142.85")),
                    BigDecimal.ZERO, new BigDecimal("218.02"));
            when(collectionService.getPendingCollection(clientId)).thenReturn(summary);

            // Act
            var res = mockMvc.perform(get("/api/store/collections/client/" + clientId));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalDueToday").value(142.85))
                    .andExpect(jsonPath("$.availableCreditAfterPayment").value(218.02));
        }
    }

    /**
     * Error-path tests for unknown clients and invalid UUID path parameters.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unknown client UUID returns HTTP 404.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsNotFoundForMissingClient() throws Exception {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            when(collectionService.getPendingCollection(unknownId))
                    .thenThrow(new ResourceNotFoundException("Cliente no encontrado."));

            // Act
            var res = mockMvc.perform(get("/api/store/collections/client/" + unknownId));

            // Assert
            res.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /**
     * Neutral-path tests verifying zero-pending response and null service guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies up-to-date client returns cutOffId=null cleanly and constructor rejects null.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsZeroSummaryWhenNoPendingCutoffsAndRejectsNullService() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            CollectionPendingSummaryResponse zeroSummary = new CollectionPendingSummaryResponse(
                    null, clientId, "CLI-002", "Carlos Ramos", "41526374", "+51 987654322",
                    CurrencyCode.PEN, null, 0, new BigDecimal("800.00"),
                    new BigDecimal("800.00"), BigDecimal.ZERO,
                    new PaymentAllocationBreakdownDto(
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                    BigDecimal.ZERO, new BigDecimal("800.00"));
            when(collectionService.getPendingCollection(clientId)).thenReturn(zeroSummary);

            // Act
            var res = mockMvc.perform(get("/api/store/collections/client/" + clientId));
            Throwable nullThrown = catchThrowable(() -> new CollectionController(null));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.cutOffId").doesNotExist())
                    .andExpect(jsonPath("$.totalDueToday").value(0));
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
