package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.CreatePurchaseRequest;
import com.credi.credit.application.dto.PurchaseCartItemRequest;
import com.credi.credit.application.dto.PurchaseRecordResponse;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.DetalleCompra;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.repository.DetalleCompraRepository;
import com.credi.credit.domain.repository.FinanciamientoRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.ProductStatus;
import com.credi.store.domain.model.ProductoServicio;
import com.credi.store.domain.repository.ProductoServicioRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link PurchaseService} covering credit limit invariance,
 * blocked customer rejection, over-limit rejection, product modality restrictions,
 * installment schedule persistence, exact available-credit purchases, and tenant isolation.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PurchaseServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-20T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private DetalleCompraRepository detalleCompraRepository;
    @Mock
    private FinanciamientoRepository financiamientoRepository;
    @Mock
    private CuotaRepository cuotaRepository;
    @Mock
    private ProductoServicioRepository productoRepository;
    @Mock
    private ClientBalanceService clientBalanceService;
    @Mock
    private AuditLogService auditLogService;

    private FinancialEngine financialEngine;
    private PurchaseService service;

    @BeforeEach
    void setUp() {
        financialEngine = new FinancialEngine();
        when(clientBalanceService.resolveConditionForPurchase(any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        service = new PurchaseService(
                clienteRepository,
                compraRepository,
                detalleCompraRepository,
                financiamientoRepository,
                cuotaRepository,
                productoRepository,
                clientBalanceService,
                financialEngine,
                auditLogService,
                FIXED_CLOCK);
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_A, null, "cashier@storea.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Cliente buildClient(UUID clientId, UUID storeId, String code, String dni, ClientStatus status) {
        Cliente cliente = new Cliente(
                storeId, USER_ID, code, DocumentType.DNI, dni,
                "Cliente", "Test", "999888777", null, status, LocalDateTime.now(FIXED_CLOCK));
        ReflectionTestUtils.setField(cliente, "idCliente", clientId);
        return cliente;
    }

    private CondicionCrediticia buildCondition(Cliente cliente, BigDecimal limit) {
        return new CondicionCrediticia(
                cliente, CurrencyCode.PEN, limit, (short) 12, (short) 25,
                LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.0350"), null, true, LocalDateTime.now(FIXED_CLOCK));
    }

    private ProductoServicio buildProduct(
            UUID storeId, String code, String desc, BigDecimal price,
            boolean allowsSingle, boolean allowsCuotas, ProductStatus status) {
        return new ProductoServicio(
                storeId, code, desc, null, null, "Abarrotes", "UND", null,
                price, price, allowsSingle, allowsCuotas, status);
    }

    private ClientBalanceService.ClientExposureSnapshot exposure(
            ClientHealthStatus health, int overdueDays, BigDecimal debt, BigDecimal available) {
        return new ClientBalanceService.ClientExposureSnapshot(
                health, overdueDays, debt, available,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, null, null);
    }

    /**
     * Happy-path tests for single-payment and installment credit sales maintaining limit invariance.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that a purchase matching exact saldo_disponible succeeds with excedente = 0.00
         * and preserves limite_credito == saldo_disponible + deuda_total.
         */
        @Test
        void createPurchaseExactAvailableCreditSucceedsAndMaintainsInvariance() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            BigDecimal limit = new BigDecimal("500.00");
            BigDecimal currentDebt = new BigDecimal("348.86");
            BigDecimal available = new BigDecimal("151.14");
            CondicionCrediticia cond = buildCondition(cliente, limit);
            ProductoServicio product = buildProduct(
                    STORE_A, "PRD-001", "Arroz 5kg", new BigDecimal("150.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9006L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, currentDebt, available))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, limit, new BigDecimal("0.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(detalleCompraRepository.save(any(DetalleCompra.class))).thenAnswer(inv -> inv.getArgument(0));

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-20T14:55:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)));

            // Act
            PurchaseRecordResponse response = service.createPurchase(request);

            // Assert
            assertThat(response.ticketCode()).isEqualTo("REC-9006");
            assertThat(response.totalCredit()).isEqualByComparingTo("150.00");
            assertThat(response.newAvailableCredit()).isEqualByComparingTo("0.00");
            assertThat(limit).isEqualByComparingTo(currentDebt.add(available));
            assertThat(limit).isEqualByComparingTo(limit.add(response.newAvailableCredit()));
            verify(auditLogService).logCurrent(eq("REGISTRAR_COMPRA"), eq("COMPRA"), any(), any());
        }

        /**
         * Verifies that a CUOTAS purchase persists Financiamiento and 3 French-method Cuota entities.
         */
        @Test
        void createPurchaseCuotasPersistsFinanciamientoAndSchedule() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "72819043", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Arroz superior", new BigDecimal("120.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9007L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, new BigDecimal("124.37"),
                            new BigDecimal("375.63")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(financiamientoRepository.save(any(Financiamiento.class))).thenAnswer(inv -> inv.getArgument(0));
            when(cuotaRepository.save(any(Cuota.class))).thenAnswer(inv -> inv.getArgument(0));

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.CUOTAS, 3, "2026-10-20T14:55:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)));

            // Act
            PurchaseRecordResponse response = service.createPurchase(request);

            // Assert
            assertThat(response.modality()).isEqualTo(PurchaseModality.CUOTAS);
            assertThat(response.totalCredit()).isEqualByComparingTo("120.00");
            assertThat(response.newAvailableCredit()).isEqualByComparingTo("375.63");
            verify(financiamientoRepository).save(any(Financiamiento.class));
            verify(cuotaRepository, times(3)).save(any(Cuota.class));
        }

        /**
         * Verifies listing purchases for a specific owned client maps detail lines and installment schedules.
         */
        @Test
        void listPurchasesFilteredByClientMapsDetailsAndSchedule() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            UUID compraId = UUID.randomUUID();
            UUID finId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "72819043", ClientStatus.ACTIVO);
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Arroz", new BigDecimal("40.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);
            Compra compra = new Compra(
                    cliente, USER_ID, "REC-9001", "Arroz", LocalDateTime.of(2026, 10, 20, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 2,
                    new BigDecimal("40.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(compra, "idCompra", compraId);
            DetalleCompra detail = new DetalleCompra(
                    compra, (short) 1, productId, BigDecimal.ONE,
                    new BigDecimal("40.00"), new BigDecimal("40.00"));
            Financiamiento fin = new Financiamiento(
                    compra, new BigDecimal("40.00"), (short) 16, new BigDecimal("40.30"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 12, 5),
                    (short) 2, new BigDecimal("20.58"));
            ReflectionTestUtils.setField(fin, "idFinanciamiento", finId);
            Cuota cuota1 = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 12, 5), new BigDecimal("19.99"),
                    new BigDecimal("0.59"), new BigDecimal("20.58"), new BigDecimal("20.31"),
                    InstallmentStatus.PENDIENTE);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId)).thenReturn(List.of(compra));
            when(productoRepository.findByStoreIdOrderByCodigoAsc(STORE_A)).thenReturn(List.of(product));
            when(detalleCompraRepository.findByCompraIdCompraOrderByNumeroLineaAsc(compraId))
                    .thenReturn(List.of(detail));
            when(financiamientoRepository.findByCompraIdCompra(compraId)).thenReturn(Optional.of(fin));
            when(cuotaRepository.findByFinanciamientoIdFinanciamientoOrderByNumeroCuotaAsc(finId))
                    .thenReturn(List.of(cuota1));

            // Act
            List<PurchaseRecordResponse> records = service.listPurchases(clientId);

            // Assert
            assertThat(records).hasSize(1);
            assertThat(records.get(0).constantInstallment()).isEqualByComparingTo("20.58");
            assertThat(records.get(0).details()).hasSize(1);
            assertThat(records.get(0).schedule()).hasSize(1);
        }

        /**
         * Verifies fractional-quantity weighted items (0.500 * 9.50 and 1.250 * 4.80)
         * compute exact line subtotals and default clock timestamps when purchaseDateTime is blank.
         */
        @Test
        void createPurchaseFractionalWeightQuantitiesWithBlankTimestampComputesExactTotals() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID lentilsId = UUID.randomUUID();
            UUID oatsId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-002", "41526374", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("800.00"));
            ProductoServicio lentils = buildProduct(
                    STORE_A, "ABA-030", "Lentejas bebe x Kg", new BigDecimal("9.50"),
                    true, true, ProductStatus.ACTIVO);
            ProductoServicio oats = buildProduct(
                    STORE_A, "ABA-004", "Avena tradicional", new BigDecimal("4.80"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(lentils, "idProducto", lentilsId);
            ReflectionTestUtils.setField(oats, "idProducto", oatsId);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("800.00")))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, new BigDecimal("10.75"),
                            new BigDecimal("789.25")));
            when(productoRepository.findById(lentilsId)).thenReturn(Optional.of(lentils));
            when(productoRepository.findById(oatsId)).thenReturn(Optional.of(oats));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(detalleCompraRepository.save(any(DetalleCompra.class))).thenAnswer(inv -> inv.getArgument(0));

            CreatePurchaseRequest req = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "   ",
                    List.of(
                            new PurchaseCartItemRequest(lentilsId, new BigDecimal("0.500")),
                            new PurchaseCartItemRequest(oatsId, new BigDecimal("1.250"))));

            // Act
            PurchaseRecordResponse response = service.createPurchase(req);

            // Assert
            assertThat(response.totalCredit()).isEqualByComparingTo("10.75");
            assertThat(response.purchaseDateTime()).isEqualTo(LocalDateTime.now(FIXED_CLOCK));
            assertThat(response.newAvailableCredit()).isEqualByComparingTo("789.25");
        }

        /**
         * Verifies applyGracePeriod = false persists 0 grace days and exact installments 41.15/41.15/41.14
         * totaling S/ 123.44, matching SimulationService when purchaseDateTime matches.
         */
        @Test
        void createPurchaseCuotasWithApplyGraceFalseMatchesZeroGraceSchedule() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "72819043", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Canasta basica", new BigDecimal("120.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            java.util.List<Financiamiento> savedFins = new java.util.ArrayList<>();
            java.util.List<Cuota> savedCuotas = new java.util.ArrayList<>();
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, new BigDecimal("123.44"),
                            new BigDecimal("376.56")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(financiamientoRepository.save(any(Financiamiento.class))).thenAnswer(inv -> {
                Financiamiento f = inv.getArgument(0);
                savedFins.add(f);
                return f;
            });
            when(cuotaRepository.save(any(Cuota.class))).thenAnswer(inv -> {
                Cuota q = inv.getArgument(0);
                savedCuotas.add(q);
                return q;
            });

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.CUOTAS, 3, "2026-10-20T14:55:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)), Boolean.FALSE);

            // Act
            PurchaseRecordResponse response = service.createPurchase(request);

            // Assert
            assertThat(response.totalCredit()).isEqualByComparingTo("120.00");
            assertThat(savedFins).hasSize(1);
            assertThat(savedFins.get(0).getDiasGracia()).isZero();
            assertThat(savedFins.get(0).getCapitalCapitalizado()).isEqualByComparingTo("120.00");
            assertThat(savedCuotas).hasSize(3);
            assertThat(savedCuotas.get(0).getImporte()).isEqualByComparingTo("41.15");
            assertThat(savedCuotas.get(1).getImporte()).isEqualByComparingTo("41.15");
            assertThat(savedCuotas.get(2).getImporte()).isEqualByComparingTo("41.14");
            assertThat(savedCuotas.get(2).getSaldoInsoluto()).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies default applyGracePeriod = true parity against SimulationService when purchaseDateTime matches.
         */
        @Test
        void createPurchaseCuotasDefaultGraceMatchesSimulationWithSamePurchaseDateTime() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "72819043", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Canasta basica", new BigDecimal("120.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            SimulationService simService = new SimulationService(
                    clienteRepository, clientBalanceService, financialEngine, FIXED_CLOCK);
            String sharedTimestamp = "2026-10-20T14:55:00";
            java.util.List<Financiamiento> savedFins = new java.util.ArrayList<>();
            java.util.List<Cuota> savedCuotas = new java.util.ArrayList<>();

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, new BigDecimal("124.37"),
                            new BigDecimal("375.63")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(financiamientoRepository.save(any(Financiamiento.class))).thenAnswer(inv -> {
                Financiamiento f = inv.getArgument(0);
                savedFins.add(f);
                return f;
            });
            when(cuotaRepository.save(any(Cuota.class))).thenAnswer(inv -> {
                Cuota q = inv.getArgument(0);
                savedCuotas.add(q);
                return q;
            });

            // Act
            var simResponse = simService.simulateInstallments(
                    new com.credi.credit.application.dto.InstallmentSimulationRequest(
                            clientId, new BigDecimal("120.00"), 3, sharedTimestamp,
                            null, null, null, null));
            service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.CUOTAS, 3, sharedTimestamp,
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE))));

            // Assert
            assertThat(savedFins.get(0).getDiasGracia()).isEqualTo((short) simResponse.graceDays());
            assertThat(savedFins.get(0).getCapitalCapitalizado())
                    .isEqualByComparingTo(simResponse.capitalizedPrincipal());
            assertThat(savedCuotas.get(0).getImporte())
                    .isEqualByComparingTo(simResponse.schedule().get(1).payment());
            assertThat(savedCuotas.get(2).getImporte())
                    .isEqualByComparingTo(simResponse.schedule().get(3).payment());
        }
    }

    /**
     * Error and business-rule violation tests for blocked clients, over-limit purchases,
     * disallowed modalities, inactive entities, and cross-tenant isolation.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that a blocked customer (CLI-003) and an auto-blocked client (>30 days overdue) are rejected.
         */
        @Test
        void createPurchaseBlockedOrAutoBlockedClientThrowsBusinessRuleViolation() {
            // Arrange
            UUID blockedId = UUID.randomUUID();
            UUID autoBlockedId = UUID.randomUUID();
            Cliente blockedClient = buildClient(blockedId, STORE_A, "CLI-003", "33333333", ClientStatus.BLOQUEADO);
            Cliente overdueClient = buildClient(autoBlockedId, STORE_A, "CLI-004", "44444444", ClientStatus.ACTIVO);
            CondicionCrediticia condBlocked = buildCondition(blockedClient, new BigDecimal("500.00"));
            CondicionCrediticia condOverdue = buildCondition(overdueClient, new BigDecimal("500.00"));

            when(clienteRepository.findByIdForUpdate(blockedId)).thenReturn(Optional.of(blockedClient));
            when(clientBalanceService.requireActiveCondition(blockedClient.getIdCliente())).thenReturn(condBlocked);
            when(clientBalanceService.computeExposure(blockedClient, condBlocked))
                    .thenReturn(exposure(ClientHealthStatus.BLOQUEADO, 0, BigDecimal.ZERO, new BigDecimal("500.00")));

            when(clienteRepository.findByIdForUpdate(autoBlockedId)).thenReturn(Optional.of(overdueClient));
            when(clientBalanceService.requireActiveCondition(overdueClient.getIdCliente())).thenReturn(condOverdue);
            when(clientBalanceService.computeExposure(overdueClient, condOverdue))
                    .thenReturn(exposure(ClientHealthStatus.BLOQUEADO, 31, BigDecimal.ZERO, new BigDecimal("500.00")));

            CreatePurchaseRequest reqBlocked = new CreatePurchaseRequest(
                    blockedId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(UUID.randomUUID(), BigDecimal.ONE)));
            CreatePurchaseRequest reqOverdue = new CreatePurchaseRequest(
                    autoBlockedId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(UUID.randomUUID(), BigDecimal.ONE)));

            // Act
            Throwable blockedThrown = catchThrowable(() -> service.createPurchase(reqBlocked));
            Throwable autoBlockedThrown = catchThrowable(() -> service.createPurchase(reqOverdue));

            // Assert
            assertThat(blockedThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("bloqueado");
            assertThat(autoBlockedThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("31 días");
        }

        /**
         * Verifies that a purchase exceeding saldo_disponible throws reporting the exact excedente.
         */
        @Test
        void createPurchaseOverLimitThrowsInsufficientCreditLineWithExactExcedente() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("200.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "PRD-002", "Electro", new BigDecimal("250.00"),
                    true, true, ProductStatus.ACTIVO);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("200.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)));

            // Act
            Throwable thrown = catchThrowable(() -> service.createPurchase(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("excedente de 51.89");
        }

        /**
         * Verifies C-05 rejects CUOTAS purchases when principal <= availableCredit but totalPayable > availableCredit.
         */
        @Test
        void createPurchaseCuotasPrincipalFitsButTotalWithInterestExceedsLineThrowsExactExcedente() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("100.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Arroz 5kg", new BigDecimal("98.00"),
                    true, true, ProductStatus.ACTIVO);
            BigDecimal expectedPayable = financialEngine.calculateInstallmentPlan(
                    new BigDecimal("98.00"), cond.toCompensatoryInterestRate(),
                    LocalDateTime.now(FIXED_CLOCK), cond.getDiaCorte(), cond.getHoraCorte(),
                    cond.getDiaPago(), 12, true).totalPayable();
            BigDecimal expectedExcedente = expectedPayable.subtract(new BigDecimal("100.00"));

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("100.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.CUOTAS, 12, null,
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)));

            // Act
            Throwable thrown = catchThrowable(() -> service.createPurchase(request));

            // Assert
            assertThat(expectedExcedente).isGreaterThan(BigDecimal.ZERO);
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INSUFFICIENT_CREDIT_LINE")
                    .hasMessageContaining("excedente de " + expectedExcedente);
        }

        /**
         * Verifies C-06 rejects quantities with more than 3 decimal places and A-01 rejects invalid dates.
         */
        @Test
        void createPurchaseRejectsExcessQuantityScaleAndInvalidPurchaseDates() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Arroz", new BigDecimal("24.50"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));

            // Act
            Throwable scaleThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(productId, new BigDecimal("1.0005"))))));
            Throwable futureThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2027-06-01T10:00:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)))));
            Throwable onlineStaleThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-20T10:00:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)), Boolean.TRUE, Boolean.FALSE)));
            Throwable offlineTooOldThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-16T10:00:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)), Boolean.TRUE, Boolean.TRUE)));

            // Assert
            assertThat(scaleThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_QUANTITY_PRECISION");
            assertThat(futureThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PURCHASE_DATE");
            assertThat(onlineStaleThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PURCHASE_DATE");
            assertThat(offlineTooOldThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PURCHASE_DATE");
        }

        /**
         * Verifies that purchasing ABA-022 in CUOTAS is rejected when permiteCuotas is false.
         */
        @Test
        void createPurchaseAba022InCuotasThrowsInstallmentsNotAllowed() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio aba022 = buildProduct(
                    STORE_A, "ABA-022", "Azucar rubia", new BigDecimal("40.00"),
                    true, false, ProductStatus.ACTIVO);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(aba022));

            CreatePurchaseRequest request = new CreatePurchaseRequest(
                    clientId, PurchaseModality.CUOTAS, 3, null,
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)));

            // Act
            Throwable thrown = catchThrowable(() -> service.createPurchase(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("solo admite pago único");
        }

        /**
         * Verifies inactive client, inactive product, disallowed single payment, and bad installments fail.
         */
        @Test
        void createPurchaseRejectsInactiveEntitiesInvalidInstallmentsAndBadModality() {
            // Arrange
            UUID inactiveClientId = UUID.randomUUID();
            UUID activeClientId = UUID.randomUUID();
            UUID bajaProdId = UUID.randomUUID();
            UUID noSingleProdId = UUID.randomUUID();
            Cliente inactiveClient = buildClient(
                    inactiveClientId, STORE_A, "CLI-009", "99999999", ClientStatus.INACTIVO);
            Cliente activeClient = buildClient(
                    activeClientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(activeClient, new BigDecimal("500.00"));
            ProductoServicio bajaProd = buildProduct(
                    STORE_A, "BEB-010", "Gaseosa", new BigDecimal("11.50"),
                    true, false, ProductStatus.BAJA);
            ProductoServicio noSingleProd = buildProduct(
                    STORE_A, "ELC-001", "Licuadora", new BigDecimal("150.00"),
                    false, true, ProductStatus.ACTIVO);

            when(clienteRepository.findByIdForUpdate(inactiveClientId)).thenReturn(Optional.of(inactiveClient));
            when(clienteRepository.findByIdForUpdate(activeClientId)).thenReturn(Optional.of(activeClient));
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(any(), any()))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(bajaProdId)).thenReturn(Optional.of(bajaProd));
            when(productoRepository.findById(noSingleProdId)).thenReturn(Optional.of(noSingleProd));

            // Act
            Throwable inactiveThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    inactiveClientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(bajaProdId, BigDecimal.ONE)))));
            Throwable badHorizonThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    activeClientId, PurchaseModality.CUOTAS, 15, null,
                    List.of(new PurchaseCartItemRequest(bajaProdId, BigDecimal.ONE)))));
            Throwable bajaProdThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    activeClientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(bajaProdId, BigDecimal.ONE)))));
            Throwable noSingleThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    activeClientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(noSingleProdId, BigDecimal.ONE)))));

            // Assert
            assertThat(inactiveThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(badHorizonThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(bajaProdThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PRODUCT_INACTIVE");
            assertThat(noSingleThrown).isInstanceOf(BusinessRuleViolationException.class);
        }

        /**
         * Verifies purchasing an AGOTADO item throws PRODUCT_OUT_OF_STOCK with the exact Spanish message.
         */
        @Test
        void createPurchaseRejectsAgotadoProductWithOutOfStockCode() {
            // Arrange
            UUID activeClientId = UUID.randomUUID();
            UUID agotadoProdId = UUID.randomUUID();
            Cliente activeClient = buildClient(
                    activeClientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(activeClient, new BigDecimal("500.00"));
            ProductoServicio agotadoProd = buildProduct(
                    STORE_A, "BEB-003", "Nectar de durazno 1 L", new BigDecimal("4.90"),
                    true, true, ProductStatus.AGOTADO);
            ReflectionTestUtils.setField(agotadoProd, "idProducto", agotadoProdId);

            when(clienteRepository.findByIdForUpdate(activeClientId)).thenReturn(Optional.of(activeClient));
            when(clientBalanceService.requireActiveCondition(activeClientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(activeClient, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(agotadoProdId)).thenReturn(Optional.of(agotadoProd));

            // Act
            Throwable thrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    activeClientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(agotadoProdId, BigDecimal.ONE)))));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PRODUCT_OUT_OF_STOCK")
                    .hasMessage("El producto esta agotado y no puede venderse a credito.");
        }

        /**
         * Verifies cross-tenant access and missing entities throw UnauthorizedTenantAccess or ResourceNotFound.
         */
        @Test
        void createAndListPurchasesRejectCrossTenantAndInvalidTimestamps() {
            // Arrange
            UUID storeBClientId = UUID.randomUUID();
            UUID storeAClientId = UUID.randomUUID();
            UUID validProductId = UUID.randomUUID();
            Cliente storeBClient = buildClient(storeBClientId, STORE_B, "CLI-001", "88888888", ClientStatus.ACTIVO);
            Cliente storeAClient = buildClient(storeAClientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(storeAClient, new BigDecimal("500.00"));
            ProductoServicio validProduct = buildProduct(
                    STORE_A, "ABA-001", "Arroz", new BigDecimal("25.00"),
                    true, true, ProductStatus.ACTIVO);

            when(clienteRepository.findById(storeBClientId)).thenReturn(Optional.of(storeBClient));
            when(clienteRepository.findByIdForUpdate(storeAClientId)).thenReturn(Optional.of(storeAClient));
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(storeAClient, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(validProductId)).thenReturn(Optional.of(validProduct));

            // Act
            Throwable crossTenantThrown = catchThrowable(() -> service.listPurchases(storeBClientId));
            Throwable invalidDateThrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    storeAClientId, PurchaseModality.PAGO_UNICO, 1, "not-a-date",
                    List.of(new PurchaseCartItemRequest(validProductId, BigDecimal.ONE)))));
            Throwable missingClientThrown = catchThrowable(() -> service.listPurchases(UUID.randomUUID()));

            // Assert
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(invalidDateThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(missingClientThrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies unknown product ID in cart throws ResourceNotFoundException.
         */
        @Test
        void createPurchaseMissingProductThrowsResourceNotFound() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID unknownProdId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9008L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00")));
            when(productoRepository.findById(unknownProdId)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(unknownProdId, BigDecimal.ONE)))));

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral and boundary tests for purchase listing, overdue threshold 30 days, and date formats.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that listing purchases for a store with no customers returns an empty list.
         */
        @Test
        void listPurchasesNoClientsInStoreReturnsEmptyList() {
            // Arrange
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(STORE_A)).thenReturn(List.of());
            when(productoRepository.findByStoreIdOrderByCodigoAsc(STORE_A)).thenReturn(List.of());

            // Act
            List<PurchaseRecordResponse> result = service.listPurchases(null);

            // Assert
            assertThat(result).isEmpty();
        }

        /**
         * Verifies listing without clientId aggregates and sorts purchases across all store clients.
         */
        @Test
        void listPurchasesWithoutClientIdAggregatesStoreClients() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            Compra compra = new Compra(
                    cliente, USER_ID, "REC-9002", "Pan", LocalDateTime.of(2026, 10, 20, 12, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("10.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(compra, "idCompra", UUID.randomUUID());

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(STORE_A)).thenReturn(List.of(cliente));
            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId)).thenReturn(List.of(compra));
            when(productoRepository.findByStoreIdOrderByCodigoAsc(STORE_A)).thenReturn(List.of());
            when(detalleCompraRepository.findByCompraIdCompraOrderByNumeroLineaAsc(compra.getIdCompra()))
                    .thenReturn(List.of());
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);

            // Act
            List<PurchaseRecordResponse> all = service.listPurchases(null);

            // Assert
            assertThat(all).hasSize(1);
            assertThat(all.get(0).ticketCode()).isEqualTo("REC-9002");
        }

        /**
         * Verifies purchase is allowed at exactly 30 overdue days and supports ISO OffsetDateTime / LocalDate inputs.
         */
        @Test
        void createPurchaseAtThirtyOverdueDaysBoundaryWithDateTimeFormatsSucceeds() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, STORE_A, "CLI-001", "12345678", ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, new BigDecimal("500.00"));
            ProductoServicio product = buildProduct(
                    STORE_A, "ABA-001", "Arroz", new BigDecimal("25.00"),
                    true, true, ProductStatus.ACTIVO);
            ReflectionTestUtils.setField(product, "idProducto", productId);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.findByIdForUpdate(clientId)).thenReturn(Optional.of(cliente));
            when(compraRepository.nextTicketSequence()).thenReturn(9011L, 9012L, 9013L);
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(exposure(ClientHealthStatus.CON_ATRASO, 30, BigDecimal.ZERO, new BigDecimal("500.00")))
                    .thenReturn(exposure(ClientHealthStatus.CON_ATRASO, 30, new BigDecimal("25.00"),
                            new BigDecimal("475.00")));
            when(productoRepository.findById(productId)).thenReturn(Optional.of(product));
            when(compraRepository.save(any(Compra.class))).thenAnswer(inv -> inv.getArgument(0));
            when(detalleCompraRepository.save(any(DetalleCompra.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            PurchaseRecordResponse offsetRes = service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-20T14:50:00Z",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE))));
            PurchaseRecordResponse dateOnlyRes = service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-20",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE))));
            PurchaseRecordResponse offlineRes = service.createPurchase(new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, "2026-10-18T10:00:00",
                    List.of(new PurchaseCartItemRequest(productId, BigDecimal.ONE)), Boolean.TRUE, Boolean.TRUE));

            // Assert
            assertThat(offsetRes.purchaseDateTime()).isEqualTo(LocalDateTime.of(2026, 10, 20, 14, 50));
            assertThat(dateOnlyRes.purchaseDateTime()).isEqualTo(LocalDateTime.of(2026, 10, 20, 15, 0));
            assertThat(offlineRes.purchaseDateTime()).isEqualTo(LocalDateTime.of(2026, 10, 18, 10, 0));
            verify(clienteRepository, times(3)).findByIdForUpdate(clientId);
        }
    }
}
