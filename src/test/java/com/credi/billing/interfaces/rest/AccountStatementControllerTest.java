package com.credi.billing.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.billing.application.AccountStatementService;
import com.credi.billing.application.dto.AccountStatementResponse;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
 * REST controller tests for {@link AccountStatementController}.
 */
@ExtendWith(MockitoExtension.class)
class AccountStatementControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AccountStatementService accountStatementService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(new AccountStatementController(accountStatementService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for merchant account statement lookup.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/store/clients/{id}/statement returns Art. 1257 breakdown and totals.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getAccountStatementReturnsConsolidatedStatement() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID cutoffId = UUID.randomUUID();
            AccountStatementResponse response = new AccountStatementResponse(
                    null, "Bodega Don Jose", LocalDate.of(2026, 11, 10), 5,
                    LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    "Con atraso · 5 días", new BigDecimal("142.85"), new BigDecimal("142.78"),
                    new PaymentAllocationBreakdownDto(
                            new BigDecimal("0.07"), new BigDecimal("4.75"),
                            new BigDecimal("138.03"), new BigDecimal("142.85")),
                    new BigDecimal("500.00"), new BigDecimal("424.83"), new BigDecimal("75.17"),
                    cutoffId, null, List.of(), List.of());
            when(accountStatementService.getMerchantAccountStatement(clientId, 0, 20)).thenReturn(response);

            // Act
            var res = mockMvc.perform(get("/api/store/clients/" + clientId + "/statement"));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalDueToday").value(142.85))
                    .andExpect(jsonPath("$.availableCredit").value(75.17));
        }

        /**
         * Verifies GET /api/store/clients/{id}/statement forwards explicit page and size parameters.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getAccountStatementForwardsPaginationParams() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            AccountStatementResponse response = new AccountStatementResponse(
                    null, "Bodega Don Jose", LocalDate.of(2026, 11, 10), 0,
                    null, null, "Al día", BigDecimal.ZERO, BigDecimal.ZERO,
                    new PaymentAllocationBreakdownDto(
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                    new BigDecimal("500.00"), BigDecimal.ZERO, new BigDecimal("500.00"),
                    null, null, List.of(), List.of(), BigDecimal.ZERO, null, 2, 10, 25L, 3);
            when(accountStatementService.getMerchantAccountStatement(clientId, 2, 10)).thenReturn(response);

            // Act
            var res = mockMvc.perform(get("/api/store/clients/" + clientId + "/statement")
                    .param("page", "2")
                    .param("size", "10"));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.purchasesPage").value(2))
                    .andExpect(jsonPath("$.purchasesSize").value(10))
                    .andExpect(jsonPath("$.purchasesTotalElements").value(25))
                    .andExpect(jsonPath("$.purchasesTotalPages").value(3));
        }
    }

    /**
     * Error-path tests verifying missing customer IDs map to HTTP 404.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unknown client UUID returns HTTP 404 RESOURCE_NOT_FOUND.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsNotFoundForUnknownClient() throws Exception {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            when(accountStatementService.getMerchantAccountStatement(unknownId, 0, 20))
                    .thenThrow(new ResourceNotFoundException("Cliente no encontrado."));

            // Act
            var res = mockMvc.perform(get("/api/store/clients/" + unknownId + "/statement"));

            // Assert
            res.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /**
     * Neutral-path tests verifying constructor null check.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies null AccountStatementService throws NullPointerException.
         */
        @Test
        void rejectsNullService() {
            // Arrange
            AccountStatementService nullService = null;

            // Act
            Throwable thrown = catchThrowable(() -> new AccountStatementController(nullService));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }
}
