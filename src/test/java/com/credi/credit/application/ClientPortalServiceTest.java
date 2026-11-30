package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

import com.credi.billing.domain.model.PaymentMethod;
import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link ClientPortalService} verifying self-service purchase and payment lookups
 * scoped strictly to the authenticated {@code CLIENTE} JWT identity.
 */
@ExtendWith(MockitoExtension.class)
class ClientPortalServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID CLIENT_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private ClientBalanceService clientBalanceService;

    private ClientPortalService service;
    private Cliente cliente;
    private CondicionCrediticia condition;

    @BeforeEach
    void setUp() {
        service = new ClientPortalService(clienteRepository, clientBalanceService);
        cliente = new Cliente(
                STORE_A, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO,
                LocalDateTime.of(2026, 9, 1, 9, 0));
        condition = new CondicionCrediticia(
                cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.0350"), null, true, LocalDateTime.of(2026, 9, 1, 9, 0));
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "CLIENTE", STORE_A, CLIENT_ID, "maria.mendoza"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for authenticated client self-service queries.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies getMyPurchases returns the client's purchases from ClientBalanceService.
         */
        @Test
        void getMyPurchasesReturnsAuthenticatedClientPurchases() {
            // Arrange
            AccountPurchaseItemResponse item = new AccountPurchaseItemResponse(
                    UUID.randomUUID(), "REC-8840", LocalDateTime.of(2026, 10, 12, 16, 40),
                    "Detergente", PurchaseModality.PAGO_UNICO, new BigDecimal("38.50"), 1,
                    null, new BigDecimal("38.94"), LocalDate.of(2026, 11, 5),
                    null, null, "Pendiente al corte", List.of());
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.buildAccountPurchases(cliente, condition)).thenReturn(List.of(item));

            // Act
            List<AccountPurchaseItemResponse> result = service.getMyPurchases();

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).ticketCode()).isEqualTo("REC-8840");
        }

        /**
         * Verifies getMyPayments returns the client's payment receipts with Art. 1257 breakdown.
         */
        @Test
        void getMyPaymentsReturnsAuthenticatedClientPayments() {
            // Arrange
            ClientPaymentRecordResponse payment = new ClientPaymentRecordResponse(
                    UUID.randomUUID(), LocalDateTime.of(2026, 10, 25, 23, 59),
                    LocalDateTime.of(2026, 11, 10, 14, 0), CurrencyCode.PEN,
                    new BigDecimal("142.85"), new BigDecimal("0.07"), new BigDecimal("4.75"),
                    new BigDecimal("138.03"), PaymentMethod.EFECTIVO, null);
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.buildClientPayments(cliente, condition)).thenReturn(List.of(payment));

            // Act
            List<ClientPaymentRecordResponse> result = service.getMyPayments();

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).totalAmount()).isEqualByComparingTo("142.85");
        }
    }

    /**
     * Error-path tests for missing client profiles, missing scopes, and cross-tenant mismatch.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies missing client profile throws ResourceNotFoundException.
         */
        @Test
        void getMyPurchasesThrowsWhenClientProfileMissing() {
            // Arrange
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.getMyPurchases());

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies cross-tenant store mismatch and missing client scope throw UnauthorizedTenantAccessException.
         */
        @Test
        void getMyPaymentsRejectsCrossTenantStoreAndMissingClientScope() {
            // Arrange
            Cliente otherStoreClient = new Cliente(
                    STORE_B, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO,
                    LocalDateTime.of(2026, 9, 1, 9, 0));
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(otherStoreClient));

            // Act
            Throwable crossStoreThrown = catchThrowable(() -> service.getMyPayments());
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(USER_ID, "CLIENTE", STORE_A, null, "broken@credi.pe"));
            Throwable missingScopeThrown = catchThrowable(() -> service.getMyPurchases());

            // Assert
            assertThat(crossStoreThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(missingScopeThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }
    }

    /**
     * Neutral-path tests for empty purchase and payment histories.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies empty purchase and payment lists are returned cleanly when a client has no activity.
         */
        @Test
        void getMyPurchasesAndPaymentsReturnEmptyListsWhenNoActivity() {
            // Arrange
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.buildAccountPurchases(cliente, condition)).thenReturn(List.of());
            when(clientBalanceService.buildClientPayments(cliente, condition)).thenReturn(List.of());

            // Act
            List<AccountPurchaseItemResponse> purchases = service.getMyPurchases();
            List<ClientPaymentRecordResponse> payments = service.getMyPayments();

            // Assert
            assertThat(purchases).isEmpty();
            assertThat(payments).isEmpty();
        }
    }
}
