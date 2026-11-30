package com.credi.iam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.iam.application.dto.AccountProfileResponse;
import com.credi.iam.application.dto.DeactivationRequestPayload;
import com.credi.iam.application.dto.DeactivationRequestResponse;
import com.credi.iam.application.dto.UpdateAccountProfileRequest;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.StoreStatus;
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
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link AccountSelfService} covering profile retrieval, contact updates,
 * Ley N. 29733 data retention visibility, and debt-guarded account closure requests.
 */
@ExtendWith(MockitoExtension.class)
class AccountSelfServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CondicionCrediticiaRepository condicionRepository;
    @Mock
    private ClientBalanceService clientBalanceService;
    @Mock
    private CorteRepository corteRepository;
    @Mock
    private SolicitudCuentaRepository solicitudCuentaRepository;
    @Mock
    private AuditLogService auditLogService;

    private AccountSelfService service;

    @BeforeEach
    void setUp() {
        service = new AccountSelfService(
                usuarioRepository,
                tiendaRepository,
                clienteRepository,
                condicionRepository,
                clientBalanceService,
                corteRepository,
                solicitudCuentaRepository,
                auditLogService,
                FIXED_CLOCK);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private CondicionCrediticia buildCondition(Cliente cliente, CurrencyCode currency) {
        return new CondicionCrediticia(
                cliente, currency, new BigDecimal("500.00"), (short) 12, (short) 25,
                LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.0350"), null, true, LocalDateTime.now(FIXED_CLOCK));
    }

    private ClientBalanceService.ClientExposureSnapshot exposure(BigDecimal debt) {
        return new ClientBalanceService.ClientExposureSnapshot(
                debt.compareTo(BigDecimal.ZERO) > 0 ? ClientHealthStatus.CON_ATRASO : ClientHealthStatus.AL_DIA,
                0, debt, new BigDecimal("500.00").subtract(debt),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, null, null);
    }

    /**
     * Happy-path tests for profile retrieval, contact editing, and zero-debt closure submission.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies CLIENTE profile retrieval, contact update on Usuario + Cliente, and zero-debt closure.
         */
        @Test
        void clientProfileUpdateAndZeroDebtClosureSucceed() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "CLIENTE", storeId, clientId, "carlos.ramos"));
            Usuario user = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "carlos.ramos", "Carlos Ramos",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Abarrotes",
                    "Av. Lima 100", "999111222", StoreStatus.ACTIVA, LocalDateTime.now(FIXED_CLOCK));
            Cliente cliente = new Cliente(
                    storeId, userId, "CLI-002", DocumentType.DNI, "41526374",
                    "Carlos", "Ramos", "987654321", "Jr. Arequipa 120", ClientStatus.ACTIVO,
                    LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia cond = buildCondition(cliente, CurrencyCode.PEN);

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(clienteRepository.findByUserId(userId)).thenReturn(Optional.of(cliente));
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId))
                    .thenReturn(Optional.of(cond));
            when(clientBalanceService.computeExposure(cliente, cond)).thenReturn(exposure(BigDecimal.ZERO));
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    userId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty());
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(false);
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> {
                SolicitudCuenta s = inv.getArgument(0);
                ReflectionTestUtils.setField(s, "idSolicitudCuenta", UUID.randomUUID());
                return s;
            });

            // Act
            AccountProfileResponse initial = service.getMyProfile();
            AccountProfileResponse updated = service.updateMyProfile(
                    new UpdateAccountProfileRequest("Carlos Ramos Perez", "911222333", "Av. Nueva 456"));
            DeactivationRequestResponse closure = service.requestAccountClosure(
                    new DeactivationRequestPayload("Cambio de residencia"));

            // Assert
            assertThat(initial.pendingObligationsAmount()).isEqualByComparingTo("0.00");
            assertThat(initial.canRequestClosure()).isTrue();
            assertThat(initial.dataRetentionNotice()).contains("Ley N. 29733");
            assertThat(updated.fullName()).isEqualTo("Carlos Ramos Perez");
            assertThat(updated.phone()).isEqualTo("911222333");
            assertThat(updated.address()).isEqualTo("Av. Nueva 456");
            assertThat(closure.trackingCode()).startsWith("SOL-2026-");
            assertThat(closure.status()).isEqualTo(AccountRequestStatus.PENDIENTE);
            assertThat(closure.slaHours()).isEqualTo(24);
            verify(auditLogService).logCurrent(eq("ACTUALIZAR_PERFIL_PROPIO"), eq("USUARIO"), eq(userId), any());
            verify(auditLogService).logCurrent(eq("SOLICITAR_BAJA_CUENTA"), eq("SOLICITUD_CUENTA"), any(), any());
        }

        /**
         * Verifies ADMIN_NEGOCIO profile updates Tienda contact fields and allows closure when store debt is zero.
         */
        @Test
        void storeAdminProfileUpdateAndZeroDebtClosureSucceed() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe"));
            Usuario user = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose Quispe",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Abarrotes",
                    "Av. Lima 100", "999111222", StoreStatus.ACTIVA, LocalDateTime.now(FIXED_CLOCK));

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId)).thenReturn(List.of());
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    userId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty());
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.save(any(Tienda.class))).thenAnswer(inv -> inv.getArgument(0));
            when(solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(false);
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> {
                SolicitudCuenta s = inv.getArgument(0);
                ReflectionTestUtils.setField(s, "idSolicitudCuenta", UUID.randomUUID());
                return s;
            });

            // Act
            AccountProfileResponse updated = service.updateMyProfile(
                    new UpdateAccountProfileRequest("Jose Quispe M.", "955666777", "Av. Comercio 200"));
            DeactivationRequestResponse closure = service.requestAccountClosure(
                    new DeactivationRequestPayload("Cierre de negocio"));

            // Assert
            assertThat(updated.phone()).isEqualTo("955666777");
            assertThat(updated.address()).isEqualTo("Av. Comercio 200");
            assertThat(updated.documentNumber()).isEqualTo("10459281731");
            assertThat(updated.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(closure.trackingCode()).startsWith("SOL-2026-");
        }
    }

    /**
     * Error-path tests for debt-guarded closure blocking, sole admin guard, duplicate closure, and missing user.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies CLIENTE closure is blocked with PENDING_OBLIGATIONS_BLOCK_CLOSURE when debt > 0.
         */
        @Test
        void requestAccountClosureBlocksClienteWithPendingDebt() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "CLIENTE", storeId, clientId, "maria.mendoza"));
            Usuario user = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "maria.mendoza", "Maria Mendoza",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            Cliente cliente = new Cliente(
                    storeId, userId, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", "Av. Lima", ClientStatus.ACTIVO,
                    LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia cond = buildCondition(cliente, CurrencyCode.PEN);

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.empty());
            when(clienteRepository.findByUserId(userId)).thenReturn(Optional.of(cliente));
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId))
                    .thenReturn(Optional.of(cond));
            when(clientBalanceService.computeExposure(cliente, cond)).thenReturn(exposure(new BigDecimal("142.85")));
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    userId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.requestAccountClosure(
                    new DeactivationRequestPayload("Quiero darme de baja")));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PENDING_OBLIGATIONS_BLOCK_CLOSURE")
                    .hasMessageContaining("S/ 142.85");
        }

        /**
         * Verifies ADMIN_NEGOCIO closure is blocked with PENDING_OBLIGATIONS_BLOCK_CLOSURE when store has unpaid
         * client exposure or unpaid Corte statements.
         */
        @Test
        void requestAccountClosureBlocksStoreAdminWithUnpaidStoreCutoffsOrExposure() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID clientAId = UUID.randomUUID();
            UUID clientBId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe"));
            Usuario user = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(user, "idUsuario", userId);

            Cliente clientA = new Cliente(
                    storeId, null, "CLI-001", DocumentType.DNI, "11111111",
                    "Ana", "Uno", "999", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(clientA, "idCliente", clientAId);
            Cliente clientB = new Cliente(
                    storeId, null, "CLI-002", DocumentType.DNI, "22222222",
                    "Beto", "Dos", "999", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(clientB, "idCliente", clientBId);
            CondicionCrediticia condA = buildCondition(clientA, CurrencyCode.USD);
            Corte unpaidCorte = new Corte(
                    clientBId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("100.00"), new BigDecimal("5.00"), new BigDecimal("105.00"),
                    CutoffStatus.GENERADO);

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.empty());
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId))
                    .thenReturn(List.of(clientA, clientB));
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientAId))
                    .thenReturn(Optional.of(condA));
            when(clientBalanceService.computeExposure(clientA, condA)).thenReturn(exposure(new BigDecimal("50.00")));
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientBId))
                    .thenReturn(Optional.empty());
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientBId)).thenReturn(List.of(unpaidCorte));
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    userId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.requestAccountClosure(
                    new DeactivationRequestPayload("Cerrar tienda")));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PENDING_OBLIGATIONS_BLOCK_CLOSURE")
                    .hasMessageContaining("US$ 155.00");
        }

        /**
         * Verifies sole ADMIN_SISTEMA guard, duplicate active closure request, and missing user throw properly.
         */
        @Test
        void soleSystemAdminDuplicateClosureAndMissingUserThrow() {
            // Arrange
            UUID adminId = UUID.randomUUID();
            UUID missingId = UUID.randomUUID();
            Usuario sysAdmin = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(sysAdmin, "idUsuario", adminId);

            when(usuarioRepository.findById(adminId)).thenReturn(Optional.of(sysAdmin));
            when(usuarioRepository.findById(missingId)).thenReturn(Optional.empty());
            when(usuarioRepository.countByRolNombreAndEstado("ADMIN_SISTEMA", UserStatus.ACTIVO))
                    .thenReturn(1L)
                    .thenReturn(2L);
            SolicitudCuenta activeClosure = new SolicitudCuenta(
                    "SOL-2026-PEND", AccountRequestType.BAJA_CUENTA, "root@credi.pe",
                    adminId, null, "Motivo", BigDecimal.ZERO, "soporte", 24, LocalDateTime.now(FIXED_CLOCK));
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    adminId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty())
                    .thenReturn(Optional.of(activeClosure));

            // Act
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(adminId, "ADMIN_SISTEMA", null, null, "root@credi.pe"));
            Throwable soleAdminThrown = catchThrowable(() -> service.requestAccountClosure(
                    new DeactivationRequestPayload("Salir")));
            Throwable duplicateThrown = catchThrowable(() -> service.requestAccountClosure(
                    new DeactivationRequestPayload("Salir")));
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(missingId, "ADMIN_SISTEMA", null, null, "ghost@credi.pe"));
            Throwable missingThrown = catchThrowable(() -> service.getMyProfile());

            // Assert
            assertThat(soleAdminThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PENDING_OBLIGATIONS_BLOCK_CLOSURE");
            assertThat(duplicateThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "CLOSURE_REQUEST_ALREADY_PENDING");
            assertThat(missingThrown).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral-path tests for ADMIN_SISTEMA secondary admin profile, missing client condition, and tracking fallback.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies secondary ADMIN_SISTEMA profile, client without active condition, and tracking collision fallback.
         */
        @Test
        void secondarySystemAdminAndMissingClientConditionBehaveNeutrally() {
            // Arrange
            UUID adminId = UUID.randomUUID();
            Usuario secAdmin = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "backup@credi.pe", "Backup Admin",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(secAdmin, "idUsuario", adminId);

            when(usuarioRepository.findById(adminId)).thenReturn(Optional.of(secAdmin));
            when(usuarioRepository.countByRolNombreAndEstado("ADMIN_SISTEMA", UserStatus.ACTIVO)).thenReturn(2L);
            when(solicitudCuentaRepository.findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                    adminId, AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(Optional.empty());
            when(solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(true);
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> inv.getArgument(0));
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(adminId, "ADMIN_SISTEMA", null, null, "backup@credi.pe"));

            // Act
            AccountProfileResponse adminProfile = service.getMyProfile();
            DeactivationRequestResponse fallbackClosure = service.requestAccountClosure(
                    new DeactivationRequestPayload("Rotacion"));

            // Assert
            assertThat(adminProfile.canRequestClosure()).isTrue();
            assertThat(adminProfile.phone()).isNull();
            assertThat(adminProfile.address()).isNull();
            assertThat(adminProfile.storeName()).isNull();
            assertThat(adminProfile.documentNumber()).isNull();
            assertThat(fallbackClosure.trackingCode()).startsWith("SOL-2026-");
            assertThat(fallbackClosure.trackingCode()).hasSize(17);
        }
    }
}
