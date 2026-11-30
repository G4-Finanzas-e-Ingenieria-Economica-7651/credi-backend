package com.credi.credit.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.billing.application.AccountStatementService;
import com.credi.billing.application.dto.ClientAccountViewResponse;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.credit.application.ClientPortalService;
import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.domain.model.PurchaseModality;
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
 * REST controller tests for {@link ClientPortalController}.
 */
@ExtendWith(MockitoExtension.class)
class ClientPortalControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AccountStatementService accountStatementService;

    @Mock
    private ClientPortalService clientPortalService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new ClientPortalController(accountStatementService, clientPortalService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for client self-service account, purchases, and payments endpoints.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/client/me/account, /purchases, and /payments return HTTP 200 payloads.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void clientPortalEndpointsReturnAccountPurchasesAndPayments() throws Exception {
            // Arrange
            ClientAccountViewResponse account = new ClientAccountViewResponse(
                    "Bodega Don Jose", "Maria", "Maria Mendoza", "CLI-001", "72819043",
                    CurrencyCode.PEN, LocalDate.of(2026, 11, 5), 5, new BigDecimal("142.85"),
                    new PaymentAllocationBreakdownDto(
                            new BigDecimal("0.07"), new BigDecimal("4.75"),
                            new BigDecimal("138.03"), new BigDecimal("142.85")),
                    new BigDecimal("500.00"), new BigDecimal("424.83"), new BigDecimal("75.17"),
                    List.of(), null);
            AccountPurchaseItemResponse purchase = new AccountPurchaseItemResponse(
                    UUID.randomUUID(), "REC-8840", LocalDateTime.of(2026, 10, 12, 16, 40),
                    "Galletas", PurchaseModality.PAGO_UNICO, new BigDecimal("38.50"), 1,
                    null, new BigDecimal("38.94"), LocalDate.of(2026, 11, 5), null, null,
                    "Registrada", List.of());
            ClientPaymentRecordResponse payment = new ClientPaymentRecordResponse(
                    UUID.randomUUID(), LocalDateTime.of(2026, 10, 25, 23, 59),
                    LocalDateTime.of(2026, 11, 5, 17, 15), CurrencyCode.PEN,
                    new BigDecimal("251.66"), BigDecimal.ZERO, new BigDecimal("1.66"),
                    new BigDecimal("250.00"), PaymentMethod.EFECTIVO, null);

            when(accountStatementService.getClientAccountView(0, 20)).thenReturn(account);
            when(clientPortalService.getMyPurchases()).thenReturn(List.of(purchase));
            when(clientPortalService.getMyPayments()).thenReturn(List.of(payment));

            // Act
            var accountRes = mockMvc.perform(get("/api/client/me/account"));
            var purchasesRes = mockMvc.perform(get("/api/client/me/purchases"));
            var paymentsRes = mockMvc.perform(get("/api/client/me/payments"));

            // Assert
            accountRes.andExpect(status().isOk()).andExpect(jsonPath("$.totalDueToday").value(142.85));
            purchasesRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].ticketCode").value("REC-8840"));
            paymentsRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].totalAmount").value(251.66));
        }

        /**
         * Verifies GET /api/client/me/account forwards explicit page and size query parameters.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void clientPortalAccountForwardsPaginationParams() throws Exception {
            // Arrange
            ClientAccountViewResponse account = new ClientAccountViewResponse(
                    "Bodega Don Jose", "Maria", "Maria Mendoza", "CLI-001", "72819043",
                    CurrencyCode.PEN, LocalDate.of(2026, 12, 5), 0, BigDecimal.ZERO,
                    new PaymentAllocationBreakdownDto(
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                    new BigDecimal("500.00"), new BigDecimal("100.00"), new BigDecimal("400.00"),
                    List.of(), null, new BigDecimal("100.00"), LocalDate.of(2026, 12, 5),
                    1, 15, 30L, 2);
            when(accountStatementService.getClientAccountView(1, 15)).thenReturn(account);

            // Act
            var res = mockMvc.perform(get("/api/client/me/account")
                    .param("page", "1")
                    .param("size", "15"));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.upcomingCutoffsTotal").value(100.00))
                    .andExpect(jsonPath("$.purchasesPage").value(1))
                    .andExpect(jsonPath("$.purchasesSize").value(15))
                    .andExpect(jsonPath("$.purchasesTotalPages").value(2));
        }
    }

    /**
     * Error-path tests verifying missing client profiles map to HTTP 404.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies ResourceNotFoundException from portal service returns HTTP 404.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsNotFoundWhenClientProfileMissing() throws Exception {
            // Arrange
            when(accountStatementService.getClientAccountView(0, 20))
                    .thenThrow(new ResourceNotFoundException("Perfil de cliente no encontrado."));

            // Act
            var res = mockMvc.perform(get("/api/client/me/account"));

            // Assert
            res.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /**
     * Neutral-path tests verifying empty history serialization and null dependency guards.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies empty purchases/payments lists and null constructor dependency checks.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void handlesEmptyListsAndRejectsNullServices() throws Exception {
            // Arrange
            when(clientPortalService.getMyPurchases()).thenReturn(List.of());
            when(clientPortalService.getMyPayments()).thenReturn(List.of());

            // Act
            var purchasesRes = mockMvc.perform(get("/api/client/me/purchases"));
            var paymentsRes = mockMvc.perform(get("/api/client/me/payments"));
            Throwable nullAccount = catchThrowable(() -> new ClientPortalController(null, clientPortalService));
            Throwable nullPortal = catchThrowable(() -> new ClientPortalController(accountStatementService, null));

            // Assert
            purchasesRes.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            paymentsRes.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            assertThat(nullAccount).isInstanceOf(NullPointerException.class);
            assertThat(nullPortal).isInstanceOf(NullPointerException.class);
        }
    }
}
