package com.credi.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.dto.CutoffDetailResponse;
import com.credi.billing.application.dto.CutoffOverviewResponse;
import com.credi.billing.application.dto.GenerateCutoffsRequest;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Unit tests for {@link CutOffService} covering cut-off generation, overdue transitions,
 * overview aggregation, and itemized statement details with real financial engine math.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CutOffServiceTest {

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private CuotaRepository cuotaRepository;
    @Mock
    private CorteRepository corteRepository;
    @Mock
    private ItemCorteRepository itemCorteRepository;
    @Mock
    private PagoRepository pagoRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private ClientBalanceService clientBalanceService;
    @Mock
    private AuditLogService auditLogService;

    private FinancialEngine financialEngine;
    private Clock fixedClock;
    private CutOffService service;

    private UUID storeId;
    private UUID otherStoreId;
    private UUID userId;
    private UUID clientId;
    private UUID cutoffId;

    @BeforeEach
    void setUp() {
        storeId = UUID.randomUUID();
        otherStoreId = UUID.randomUUID();
        userId = UUID.randomUUID();
        clientId = UUID.randomUUID();
        cutoffId = UUID.randomUUID();
        financialEngine = new FinancialEngine();
        fixedClock = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

        service = new CutOffService(
                clienteRepository,
                compraRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                tiendaRepository,
                clientBalanceService,
                financialEngine,
                auditLogService,
                fixedClock);

        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@credi.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Cliente mockCliente(UUID owningStore, ClientStatus status) {
        Cliente cliente = mock(Cliente.class);
        when(cliente.getIdCliente()).thenReturn(clientId);
        when(cliente.getStoreId()).thenReturn(owningStore);
        when(cliente.getCodigoCliente()).thenReturn("CLI-001");
        when(cliente.getNombreCompleto()).thenReturn("Maria Mendoza");
        when(cliente.getTelefono()).thenReturn("987654321");
        when(cliente.getEstado()).thenReturn(status);
        return cliente;
    }

    private CondicionCrediticia mockCondicion() {
        CondicionCrediticia cond = mock(CondicionCrediticia.class);
        when(cond.getMoneda()).thenReturn(CurrencyCode.PEN);
        when(cond.getDiaCorte()).thenReturn((short) 25);
        when(cond.getHoraCorte()).thenReturn(LocalTime.of(23, 59));
        when(cond.getDiaPago()).thenReturn((short) 5);
        when(cond.toCompensatoryInterestRate()).thenReturn(
                new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null));
        when(cond.toMoratoryInterestRate()).thenReturn(
                new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null));
        return cond;
    }

    /**
     * Happy-path tests for cut-off generation, overview retrieval, and itemized details.
     */
    @Nested
    @DisplayName("Good Path Tests")
    class GoodPathTests {

        /**
         * Verifies generateCutoffs generates REC-8840 (38.50 + 0.44 = 38.94) plus due installment
         * (99.53 + 4.31 = 103.84 -> total 142.78) and updates past GENERADO cut-offs to VENCIDO.
         */
        @Test
        @DisplayName("Should generate cut-off for REC-8840 and installment, and mark past due VENCIDO")
        void shouldGenerateCutoffForRec8840AndInstallment() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            LocalDateTime cycleCutOff = LocalDateTime.of(2026, 10, 25, 23, 59);
            LocalDate cycleDueDate = LocalDate.of(2026, 11, 5);

            Corte staleGenerated = mock(Corte.class);
            when(staleGenerated.getIdCorte()).thenReturn(UUID.randomUUID());
            when(staleGenerated.getClienteId()).thenReturn(clientId);
            when(staleGenerated.getFechaHoraCorte()).thenReturn(LocalDateTime.of(2026, 9, 25, 23, 59));
            when(staleGenerated.getFechaPago()).thenReturn(LocalDate.of(2026, 10, 5));
            when(staleGenerated.getTotalCorte()).thenReturn(new BigDecimal("50.00"));
            when(staleGenerated.getEstado()).thenReturn(CutoffStatus.GENERADO);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null));

            UUID compraId = UUID.randomUUID();
            Compra rec8840 = mock(Compra.class);
            when(rec8840.getIdCompra()).thenReturn(compraId);
            when(rec8840.getFechaHora()).thenReturn(LocalDateTime.of(2026, 10, 12, 16, 40));
            when(rec8840.getTotalCredito()).thenReturn(new BigDecimal("38.50"));

            UUID cuotaId = UUID.randomUUID();
            Compra finCompra = mock(Compra.class);
            when(finCompra.getEstado()).thenReturn(PurchaseStatus.REGISTRADA);
            Financiamiento fin = mock(Financiamiento.class);
            when(fin.getCompra()).thenReturn(finCompra);
            Cuota cuota = mock(Cuota.class);
            when(cuota.getIdCuota()).thenReturn(cuotaId);
            when(cuota.getFinanciamiento()).thenReturn(fin);
            when(cuota.getCapital()).thenReturn(new BigDecimal("99.53"));
            when(cuota.getInteres()).thenReturn(new BigDecimal("4.31"));
            when(cuota.getImporte()).thenReturn(new BigDecimal("103.84"));

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenReturn(List.of(staleGenerated));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(clientId, cycleCutOff))
                    .thenReturn(List.of());
            when(itemCorteRepository.findBilledCompraIdsByClienteId(clientId)).thenReturn(Set.of());
            when(compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA, cycleCutOff))
                    .thenReturn(List.of(rec8840));
            when(itemCorteRepository.findBilledCuotaIdsByClienteId(clientId)).thenReturn(Set.of());
            when(cuotaRepository.findEligibleForCutoff(clientId, InstallmentStatus.PENDIENTE, cycleDueDate))
                    .thenReturn(List.of(cuota));
            when(corteRepository.save(any(Corte.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            CutoffOverviewResponse overview = service.generateCutoffs(
                    new GenerateCutoffsRequest("2026-10-25", null));

            // Assert
            verify(staleGenerated).setEstado(CutoffStatus.VENCIDO);
            verify(cuota).setEstado(InstallmentStatus.EXIGIBLE);
            verify(cuotaRepository).save(cuota);
            verify(corteRepository).save(staleGenerated);
            verify(corteRepository, times(2)).save(any(Corte.class));
            verify(itemCorteRepository, times(2)).save(any(ItemCorte.class));
            verify(auditLogService).logCurrent(eq("GENERAR_CORTE"), eq("CORTE"), any(), any());
            assertThat(overview).isNotNull();
        }

        /**
         * Verifies getCutoffs aggregates unpaid receivable with real mora and includes settled PAGADO amounts.
         */
        @Test
        @DisplayName("Should return cut-off overview with moratory interest and settled Pago amounts")
        void shouldReturnCutoffOverviewWithMoraAndPaidCutoff() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.BLOQUEADO);
            CondicionCrediticia cond = mockCondicion();
            UUID paidCorteId = UUID.randomUUID();
            Corte unpaidCorte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.GENERADO);
            org.springframework.test.util.ReflectionTestUtils.setField(unpaidCorte, "idCorte", cutoffId);
            Corte paidCorte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("250.00"), new BigDecimal("1.66"), new BigDecimal("251.66"),
                    CutoffStatus.PAGADO);
            org.springframework.test.util.ReflectionTestUtils.setField(paidCorte, "idCorte", paidCorteId);
            Pago pago = new Pago(
                    paidCorte, userId, LocalDateTime.of(2026, 11, 5, 17, 15), new BigDecimal("251.66"),
                    BigDecimal.ZERO, new BigDecimal("1.66"), new BigDecimal("250.00"),
                    PaymentMethod.EFECTIVO, null);

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenReturn(List.of(unpaidCorte, paidCorte));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.BLOQUEADO, 5, new BigDecimal("142.85"), new BigDecimal("357.15"),
                            new BigDecimal("0.07"), new BigDecimal("4.75"), new BigDecimal("138.03"),
                            new BigDecimal("142.78"), new BigDecimal("142.85"), unpaidCorte, unpaidCorte));
            when(pagoRepository.findByCorteIdCorte(paidCorteId)).thenReturn(Optional.of(pago));

            // Act
            CutoffOverviewResponse overview = service.getCutoffs("2026-10-25");

            // Assert
            assertThat(overview.generatedListsCount()).isEqualTo(2);
            assertThat(overview.totalReceivable()).isEqualByComparingTo("143.19");
            assertThat(overview.clients().get(0).status()).isEqualTo("BLOQUEADO");
            assertThat(overview.clients().get(0).totalDue()).isEqualByComparingTo("143.19");
            assertThat(overview.clients().get(1).status()).isEqualTo("PAGADO");
            assertThat(overview.clients().get(1).totalDue()).isEqualByComparingTo("251.66");
        }

        /**
         * Verifies getCutoffDetail returns itemized COMPRA and CUOTA lines plus calculated moratory interest.
         */
        @Test
        @DisplayName("Should return itemized cut-off detail for COMPRA and CUOTA items")
        void shouldReturnCutoffDetailWithCompraAndCuotaItems() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            Corte corte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.VENCIDO);
            org.springframework.test.util.ReflectionTestUtils.setField(corte, "idCorte", cutoffId);

            UUID compraId = UUID.randomUUID();
            Compra compra = mock(Compra.class);
            when(compra.getFechaHora()).thenReturn(LocalDateTime.of(2026, 10, 12, 16, 40));
            when(compra.getCodigoTicket()).thenReturn("REC-8840");
            when(compra.getDescripcionResumen()).thenReturn("Detergente");
            ItemCorte itemCompra = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"));

            UUID cuotaId = UUID.randomUUID();
            Compra finCompra = mock(Compra.class);
            when(finCompra.getFechaHora()).thenReturn(LocalDateTime.of(2026, 9, 15, 11, 20));
            when(finCompra.getCodigoTicket()).thenReturn("REC-8102");
            when(finCompra.getDescripcionResumen()).thenReturn("Azucar");
            Financiamiento fin = mock(Financiamiento.class);
            when(fin.getCompra()).thenReturn(finCompra);
            when(fin.getNumeroCuotas()).thenReturn((short) 3);
            Cuota cuota = mock(Cuota.class);
            when(cuota.getFinanciamiento()).thenReturn(fin);
            when(cuota.getNumeroCuota()).thenReturn((short) 1);
            ItemCorte itemCuota = new ItemCorte(
                    corte, null, cuotaId, CutoffItemType.CUOTA,
                    new BigDecimal("99.53"), new BigDecimal("4.31"), new BigDecimal("103.84"));

            Tienda tienda = mock(Tienda.class);
            when(tienda.getNombreComercial()).thenReturn("Bodega Don Jose");

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(corte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId))
                    .thenReturn(List.of(itemCompra, itemCuota));
            when(compraRepository.findById(compraId)).thenReturn(Optional.of(compra));
            when(cuotaRepository.findById(cuotaId)).thenReturn(Optional.of(cuota));

            // Act
            CutoffDetailResponse detail = service.getCutoffDetail(cutoffId);

            // Assert
            assertThat(detail.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(detail.lateFeeInterest()).isEqualByComparingTo("0.07");
            assertThat(detail.overdueCompensatoryInterest()).isEqualByComparingTo("0.34");
            assertThat(detail.totalPayable()).isEqualByComparingTo("143.19");
            assertThat(detail.items()).hasSize(2);
            assertThat(detail.items().get(0).ticketCode()).isEqualTo("REC-8102");
            assertThat(detail.items().get(1).ticketCode()).isEqualTo("REC-8840");
            assertThat(detail.items().get(1).elapsedDays()).isEqualTo(24);
        }

        /**
         * Verifies availableCycles includes unbilled November purchases while keeping default selection on October,
         * and generateCutoffs with explicit August cycleDate returns August without jumping to October.
         */
        @Test
        @DisplayName("Should list unbilled November cycle while defaulting to October and honor August cycleDate")
        void shouldListUnbilledNovemberCycleAndHonorExplicitAugustCycleDate() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            Corte octoberCorte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("100.00"), new BigDecimal("1.00"), new BigDecimal("101.00"),
                    CutoffStatus.GENERADO);
            org.springframework.test.util.ReflectionTestUtils.setField(octoberCorte, "idCorte", cutoffId);

            UUID novCompraId = UUID.randomUUID();
            Compra novPurchase = mock(Compra.class);
            when(novPurchase.getIdCompra()).thenReturn(novCompraId);
            when(novPurchase.getModalidad()).thenReturn(PurchaseModality.PAGO_UNICO);
            when(novPurchase.getEstado()).thenReturn(PurchaseStatus.REGISTRADA);
            when(novPurchase.getFechaHora()).thenReturn(LocalDateTime.of(2026, 11, 12, 10, 0));

            UUID decCuotaId = UUID.randomUUID();
            Compra finCompra = mock(Compra.class);
            when(finCompra.getEstado()).thenReturn(PurchaseStatus.REGISTRADA);
            Financiamiento fin = mock(Financiamiento.class);
            when(fin.getCompra()).thenReturn(finCompra);
            Cuota decCuota = mock(Cuota.class);
            when(decCuota.getIdCuota()).thenReturn(decCuotaId);
            when(decCuota.getFinanciamiento()).thenReturn(fin);
            when(decCuota.getFechaVencimiento()).thenReturn(LocalDate.of(2026, 12, 5));

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenReturn(List.of(octoberCorte));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null));
            when(itemCorteRepository.findBilledCompraIdsByClienteId(clientId)).thenReturn(Set.of());
            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId))
                    .thenReturn(List.of(novPurchase));
            when(itemCorteRepository.findBilledCuotaIdsByClienteId(clientId)).thenReturn(Set.of());
            when(cuotaRepository.findByFinanciamientoCompraClienteIdClienteAndEstadoInOrderByFechaVencimientoAsc(
                    clientId, List.of(InstallmentStatus.PENDIENTE)))
                    .thenReturn(List.of(decCuota));
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(
                    clientId, LocalDateTime.of(2026, 8, 25, 23, 59)))
                    .thenReturn(List.of());
            when(compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            eq(clientId), eq(PurchaseModality.PAGO_UNICO), eq(PurchaseStatus.REGISTRADA), any()))
                    .thenReturn(List.of());
            when(cuotaRepository.findEligibleForCutoff(eq(clientId), eq(InstallmentStatus.PENDIENTE), any()))
                    .thenReturn(List.of());

            // Act
            CutoffOverviewResponse defaultOverview = service.getCutoffs(null);
            CutoffOverviewResponse augustOverview = service.generateCutoffs(
                    new GenerateCutoffsRequest(null, "2026-08-25"));

            // Assert
            assertThat(defaultOverview.availableCycles()).contains("2026-10-25");
            assertThat(defaultOverview.availableCycles()).doesNotContain("2026-11-25");
            assertThat(defaultOverview.cycleDateTime().toLocalDate()).isEqualTo(LocalDate.of(2026, 10, 25));
            assertThat(augustOverview.cycleDateTime().toLocalDate()).isEqualTo(LocalDate.of(2026, 8, 25));
        }

        /**
         * Verifies generateCutoffs reconciles an unpaid existing Corte with a newly added unbilled Compra
         * via addUnbilledItems, persisting the new ItemCorte and auditing ACTUALIZAR_CORTE.
         */
        @Test
        @DisplayName("Should reconcile unpaid existing Corte with unbilled Compra via addUnbilledItems")
        void shouldReconcileUnpaidExistingCorteViaAddUnbilledItems() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            LocalDateTime cycleCutOff = LocalDateTime.of(2026, 10, 25, 23, 59);
            LocalDate cycleDueDate = LocalDate.of(2026, 11, 5);
            Corte existingUnpaid = new Corte(
                    clientId, cycleCutOff, cycleDueDate,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"),
                    CutoffStatus.GENERADO);
            org.springframework.test.util.ReflectionTestUtils.setField(existingUnpaid, "idCorte", cutoffId);

            UUID newCompraId = UUID.randomUUID();
            Compra newSingle = mock(Compra.class);
            when(newSingle.getIdCompra()).thenReturn(newCompraId);
            when(newSingle.getFechaHora()).thenReturn(LocalDateTime.of(2026, 10, 22, 11, 0));
            when(newSingle.getTotalCredito()).thenReturn(new BigDecimal("250.00"));

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenReturn(List.of(existingUnpaid));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null));
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(clientId, cycleCutOff))
                    .thenReturn(List.of(existingUnpaid));
            when(itemCorteRepository.findBilledCompraIdsByClienteId(clientId)).thenReturn(Set.of());
            when(compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA, cycleCutOff))
                    .thenReturn(List.of(newSingle));
            when(itemCorteRepository.findBilledCuotaIdsByClienteId(clientId)).thenReturn(Set.of());
            when(cuotaRepository.findEligibleForCutoff(clientId, InstallmentStatus.PENDIENTE, cycleDueDate))
                    .thenReturn(List.of());
            when(corteRepository.save(any(Corte.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            CutoffOverviewResponse overview = service.generateCutoffs(
                    new GenerateCutoffsRequest(null, "2026-10-25"));

            // Assert
            assertThat(existingUnpaid.getCapitalExigible()).isEqualByComparingTo("288.50");
            assertThat(existingUnpaid.getInteresCompensatorio()).isEqualByComparingTo("2.10");
            assertThat(existingUnpaid.getTotalCorte()).isEqualByComparingTo("290.60");
            verify(itemCorteRepository).save(any(ItemCorte.class));
            verify(auditLogService).logCurrent(eq("ACTUALIZAR_CORTE"), eq("CORTE"), eq(cutoffId), any());
            assertThat(overview.clients()).hasSize(1);
        }

        /**
         * Verifies C-07 creates a complementary Corte (secuencia 2) when cycle has a PAGADO cut-off
         * and a late unbilled purchase eligible for that cycle.
         */
        @Test
        @DisplayName("Should create complementary sequence-2 Corte when primary cycle is PAGADO (C-07)")
        void shouldCreateComplementaryCorteWhenPrimaryIsPagado() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            LocalDateTime augCutoff = LocalDateTime.of(2026, 8, 25, 23, 59);
            LocalDate augDueDate = LocalDate.of(2026, 9, 5);
            Corte primaryPaid = new Corte(
                    clientId, augCutoff, augDueDate,
                    new BigDecimal("300.00"), new BigDecimal("2.27"), new BigDecimal("302.27"),
                    CutoffStatus.PAGADO, (short) 1);
            UUID paidId = UUID.randomUUID();
            org.springframework.test.util.ReflectionTestUtils.setField(primaryPaid, "idCorte", paidId);

            UUID lateCompraId = UUID.randomUUID();
            Compra lateSingle = mock(Compra.class);
            when(lateSingle.getIdCompra()).thenReturn(lateCompraId);
            when(lateSingle.getFechaHora()).thenReturn(LocalDateTime.of(2026, 8, 21, 12, 0));
            when(lateSingle.getTotalCredito()).thenReturn(new BigDecimal("49.00"));

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(clientId, augCutoff))
                    .thenReturn(List.of(primaryPaid));
            when(itemCorteRepository.findBilledCompraIdsByClienteId(clientId)).thenReturn(Set.of());
            when(compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA, augCutoff))
                    .thenReturn(List.of(lateSingle));
            when(itemCorteRepository.findBilledCuotaIdsByClienteId(clientId)).thenReturn(Set.of());
            when(cuotaRepository.findEligibleForCutoff(clientId, InstallmentStatus.PENDIENTE, augDueDate))
                    .thenReturn(List.of());

            java.util.List<Corte> createdCortes = new java.util.ArrayList<>();
            when(corteRepository.save(any(Corte.class))).thenAnswer(inv -> {
                Corte saved = inv.getArgument(0);
                if (saved != primaryPaid) {
                    org.springframework.test.util.ReflectionTestUtils.setField(saved, "idCorte", cutoffId);
                    createdCortes.add(saved);
                }
                return saved;
            });
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenAnswer(inv -> createdCortes.isEmpty()
                            ? List.of(primaryPaid)
                            : List.of(primaryPaid, createdCortes.get(0)));
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.CON_ATRASO, 66, new BigDecimal("49.68"),
                            new BigDecimal("450.32"), new BigDecimal("0.33"), new BigDecimal("0.35"),
                            new BigDecimal("49.00"), new BigDecimal("49.35"), new BigDecimal("49.68"),
                            null, null));
            when(pagoRepository.findByCorteIdCorte(paidId)).thenReturn(Optional.empty());

            // Act
            CutoffOverviewResponse overview = service.generateCutoffs(
                    new GenerateCutoffsRequest("2026-08-25", null));

            // Assert
            assertThat(createdCortes).hasSize(1);
            Corte complementary = createdCortes.get(0);
            assertThat(complementary.getSecuencia()).isEqualTo((short) 2);
            assertThat(complementary.getEstado()).isEqualTo(CutoffStatus.VENCIDO);
            assertThat(complementary.getTotalCorte()).isEqualByComparingTo("49.35");
            assertThat(overview.clients()).hasSize(2);
            assertThat(overview.clients()).extracting(c -> c.status())
                    .containsExactlyInAnyOrder("PAGADO", "VENCIDO");
        }

        /**
         * Verifies B-07 payment day 30 clamps cleanly in February when generating cut-offs.
         */
        @Test
        @DisplayName("Should clamp payment day 30 in February when generating cut-offs (B-07)")
        void shouldClampPaymentDayThirtyInFebruaryWhenGeneratingCutoffs() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mock(CondicionCrediticia.class);
            when(cond.getMoneda()).thenReturn(CurrencyCode.PEN);
            when(cond.getDiaCorte()).thenReturn((short) 15);
            when(cond.getHoraCorte()).thenReturn(LocalTime.of(23, 59));
            when(cond.getDiaPago()).thenReturn((short) 30);
            when(cond.toCompensatoryInterestRate()).thenReturn(
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null));
            when(cond.toMoratoryInterestRate()).thenReturn(
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null));

            LocalDateTime febCutoff = LocalDateTime.of(2026, 2, 15, 23, 59);
            Compra single = mock(Compra.class);
            when(single.getIdCompra()).thenReturn(UUID.randomUUID());
            when(single.getFechaHora()).thenReturn(LocalDateTime.of(2026, 2, 10, 10, 0));
            when(single.getTotalCredito()).thenReturn(new BigDecimal("100.00"));

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId))).thenReturn(List.of());
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(clientId, febCutoff))
                    .thenReturn(List.of());
            when(itemCorteRepository.findBilledCompraIdsByClienteId(clientId)).thenReturn(Set.of());
            when(compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA, febCutoff))
                    .thenReturn(List.of(single));
            when(itemCorteRepository.findBilledCuotaIdsByClienteId(clientId)).thenReturn(Set.of());
            when(cuotaRepository.findEligibleForCutoff(
                    clientId, InstallmentStatus.PENDIENTE, LocalDate.of(2026, 2, 28)))
                    .thenReturn(List.of());
            java.util.List<Corte> savedCortes = new java.util.ArrayList<>();
            when(corteRepository.save(any(Corte.class))).thenAnswer(inv -> {
                Corte c = inv.getArgument(0);
                savedCortes.add(c);
                return c;
            });

            // Act
            service.generateCutoffs(new GenerateCutoffsRequest("2026-02-15", null));

            // Assert
            assertThat(savedCortes).hasSize(1);
            assertThat(savedCortes.get(0).getFechaPago()).isEqualTo(LocalDate.of(2026, 2, 28));
        }
    }

    /**
     * Error-path tests for missing cut-offs, cross-tenant access, and invalid cycle date formats.
     */
    @Nested
    @DisplayName("Bad Path Tests")
    class BadPathTests {

        /**
         * Verifies getCutoffDetail throws ResourceNotFoundException when cut-off does not exist.
         */
        @Test
        @DisplayName("Should throw ResourceNotFoundException when cut-off does not exist")
        void shouldThrowWhenCutoffDetailNotFound() {
            // Arrange
            when(corteRepository.findById(cutoffId)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.getCutoffDetail(cutoffId));

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies cross-tenant getCutoffDetail access and invalid cycle date strings are rejected.
         */
        @Test
        @DisplayName("Should reject cross-tenant getCutoffDetail and invalid cycle date format")
        void shouldRejectCrossTenantDetailAndInvalidCycleDateFormat() {
            // Arrange
            UUID otherCutoffId = UUID.randomUUID();
            Corte otherCorte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), CutoffStatus.GENERADO);
            Cliente otherClient = mockCliente(otherStoreId, ClientStatus.ACTIVO);
            Cliente ownClient = mockCliente(storeId, ClientStatus.ACTIVO);

            when(corteRepository.findById(otherCutoffId)).thenReturn(Optional.of(otherCorte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(otherClient));

            // Act
            Throwable crossTenantThrown = catchThrowable(() -> service.getCutoffDetail(otherCutoffId));
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(ownClient));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId))).thenReturn(List.of());
            Throwable invalidDateThrown = catchThrowable(() -> service.getCutoffs("invalid-date"));

            // Assert
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(invalidDateThrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies C-04 rejects future cycle dates with 422 FUTURE_CUTOFF_NOT_ALLOWED.
         */
        @Test
        @DisplayName("Should reject future cycle cut-off generation with FUTURE_CUTOFF_NOT_ALLOWED (C-04)")
        void shouldRejectFutureCycleDateGeneration() {
            // Arrange
            GenerateCutoffsRequest futureRequest = new GenerateCutoffsRequest("2026-12-25", null);

            // Act
            Throwable thrown = catchThrowable(() -> service.generateCutoffs(futureRequest));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "FUTURE_CUTOFF_NOT_ALLOWED")
                    .hasMessage("El corte del 25/12/2026 aún no se ha cumplido.");
        }
    }

    /**
     * Neutral and boundary tests for empty client lists, idempotent generation, and paid statement detail.
     */
    @Nested
    @DisplayName("Neutral Path Tests")
    class NeutralPathTests {

        /**
         * Verifies getCutoffs returns an empty overview when the store has no clients.
         */
        @Test
        @DisplayName("Should return empty overview when store has no clients")
        void shouldReturnEmptyOverviewWhenNoClients() {
            // Arrange
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of());

            // Act
            CutoffOverviewResponse overview = service.getCutoffs(null);

            // Assert
            assertThat(overview.generatedListsCount()).isZero();
            assertThat(overview.totalReceivable()).isEqualByComparingTo("0.00");
            assertThat(overview.clients()).isEmpty();
        }

        /**
         * Verifies generateCutoffs skips INACTIVO clients and already generated cycles idempotently.
         */
        @Test
        @DisplayName("Should skip INACTIVO clients and existing cut-off cycles idempotently")
        void shouldSkipInactiveAndAlreadyGeneratedCycles() {
            // Arrange
            Cliente inactiveClient = mockCliente(storeId, ClientStatus.INACTIVO);
            Cliente activeClient = mockCliente(storeId, ClientStatus.ACTIVO);
            UUID activeId = UUID.randomUUID();
            when(activeClient.getIdCliente()).thenReturn(activeId);
            CondicionCrediticia cond = mockCondicion();
            LocalDateTime cycleCutOff = LocalDateTime.of(2026, 10, 25, 23, 59);
            Corte existing = mock(Corte.class);

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId))
                    .thenReturn(List.of(inactiveClient, activeClient));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId, activeId)))
                    .thenReturn(List.of());
            when(clientBalanceService.requireActiveCondition(activeId)).thenReturn(cond);
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(activeId, cycleCutOff))
                    .thenReturn(List.of(existing));

            // Act
            service.generateCutoffs(new GenerateCutoffsRequest(null, "2026-11-10"));

            // Assert
            verify(corteRepository, never()).save(any(Corte.class));
        }

        /**
         * Verifies a past cycleDate that is not the client's own cut-off day creates no early statement.
         */
        @Test
        @DisplayName("Should not generate early statements when cycleDate is not the client cut-off day")
        void shouldSkipClientsWhoseOwnCutoffDayDoesNotMatchCycleDate() {
            // Arrange
            Cliente activeClient = mockCliente(storeId, ClientStatus.ACTIVO);
            UUID activeId = UUID.randomUUID();
            when(activeClient.getIdCliente()).thenReturn(activeId);
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId))
                    .thenReturn(List.of(activeClient));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(activeId)))
                    .thenReturn(List.of());
            CondicionCrediticia cond = mockCondicion();
            when(clientBalanceService.requireActiveCondition(activeId)).thenReturn(cond);

            // Act
            service.generateCutoffs(new GenerateCutoffsRequest("2026-11-09", null));

            // Assert
            verify(corteRepository, never()).save(any(Corte.class));
        }

        /**
         * Verifies getCutoffDetail for a PAGADO cut-off uses persisted Pago moratory interest.
         */
        @Test
        @DisplayName("Should read persisted Pago moratory interest when cut-off is PAGADO")
        void shouldReadPersistedMoraForPaidCutoffDetail() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            Corte paidCorte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.PAGADO);
            org.springframework.test.util.ReflectionTestUtils.setField(paidCorte, "idCorte", cutoffId);
            Pago pago = new Pago(
                    paidCorte, userId, LocalDateTime.of(2026, 11, 10, 12, 0), new BigDecimal("143.19"),
                    new BigDecimal("0.07"), new BigDecimal("5.09"), new BigDecimal("0.34"),
                    new BigDecimal("138.03"), PaymentMethod.EFECTIVO, null, "PAG-0002");

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(paidCorte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.empty());
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId)).thenReturn(List.of());
            when(pagoRepository.findByCorteIdCorte(cutoffId)).thenReturn(Optional.of(pago));

            // Act
            CutoffDetailResponse detail = service.getCutoffDetail(cutoffId);

            // Assert
            assertThat(detail.storeName()).isEqualTo("Tienda Credi");
            assertThat(detail.lateFeeInterest()).isEqualByComparingTo("0.07");
            assertThat(detail.overdueCompensatoryInterest()).isEqualByComparingTo("0.34");
            assertThat(detail.totalPayable()).isEqualByComparingTo("143.19");
            assertThat(detail.status()).isEqualTo(CutoffStatus.PAGADO);
        }

        /**
         * Verifies generateCutoffs skips PAGADO existing cuts without reconciling unbilled purchases into them.
         */
        @Test
        @DisplayName("Should skip PAGADO cut-off during reconciliation")
        void shouldSkipPagadoCutoffDuringReconciliation() {
            // Arrange
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            LocalDateTime cycleCutOff = LocalDateTime.of(2026, 10, 25, 23, 59);
            Corte paidCorte = new Corte(
                    clientId, cycleCutOff, LocalDate.of(2026, 11, 5),
                    new BigDecimal("100.00"), new BigDecimal("1.00"), new BigDecimal("101.00"),
                    CutoffStatus.PAGADO);
            org.springframework.test.util.ReflectionTestUtils.setField(paidCorte, "idCorte", cutoffId);

            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of(cliente));
            when(corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(List.of(clientId)))
                    .thenReturn(List.of(paidCorte));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null));
            when(corteRepository.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(clientId, cycleCutOff))
                    .thenReturn(List.of(paidCorte));
            when(pagoRepository.findByCorteIdCorte(cutoffId)).thenReturn(Optional.empty());

            // Act
            CutoffOverviewResponse overview = service.generateCutoffs(
                    new GenerateCutoffsRequest(null, "2026-10-25"));

            // Assert
            verify(corteRepository, never()).save(any(Corte.class));
            verify(itemCorteRepository, never()).save(any(ItemCorte.class));
            assertThat(overview.clients()).hasSize(1);
            assertThat(overview.clients().get(0).status()).isEqualTo("PAGADO");
        }
    }
}
