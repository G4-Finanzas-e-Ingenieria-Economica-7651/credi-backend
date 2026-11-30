package com.credi.iam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.iam.application.dto.AdminAccountRequestResponse;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.application.dto.ResetPasswordResponse;
import com.credi.iam.application.dto.ResolveAccountRequestPayload;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.PasswordGenerator;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link AdminUserService} covering user listing, self-lockout protection,
 * last-admin protection, temporary password resets, and account request resolution.
 */
@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    private static final UUID ACTOR_ID = UUID.fromString("22222222-2222-2222-2222-222222222221");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private PasswordGenerator passwordGenerator;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private SolicitudCuentaRepository solicitudCuentaRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CondicionCrediticiaRepository condicionRepository;

    private AdminUserService service;

    @BeforeEach
    void setUp() {
        service = new AdminUserService(
                usuarioRepository,
                tiendaRepository,
                passwordEncoder,
                passwordGenerator,
                auditLogService,
                solicitudCuentaRepository,
                clienteRepository,
                condicionRepository,
                FIXED_CLOCK);
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(ACTOR_ID, "ADMIN_SISTEMA", null, null, "root@credi.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for listing users, updating statuses, and resetting passwords.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies listUsers applies role, status, and search filters including store names.
         */
        @Test
        void listUsersAppliesRoleStatusAndSearchFilters() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega Don Jose EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.of(2026, 8, 1, 8, 0));
            ReflectionTestUtils.setField(tienda, "idTienda", storeId);

            Usuario storeAdmin = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose Quispe",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 8, 1, 8, 5));
            ReflectionTestUtils.setField(storeAdmin, "idUsuario", UUID.randomUUID());
            Usuario sysAdmin = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root Admin",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 7, 1, 8, 0));
            ReflectionTestUtils.setField(sysAdmin, "idUsuario", ACTOR_ID);

            when(tiendaRepository.findAll()).thenReturn(List.of(tienda));
            when(usuarioRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(storeAdmin, sysAdmin));

            // Act
            List<AdminUserSummaryResponse> byStoreSearch =
                    service.listUsers("admin_negocio", UserStatus.ACTIVO, "jose");
            List<AdminUserSummaryResponse> allUsers = service.listUsers(null, null, null);

            // Assert
            assertThat(byStoreSearch).hasSize(1);
            assertThat(byStoreSearch.get(0).storeName()).isEqualTo("Bodega Don Jose");
            assertThat(allUsers).hasSize(2);
        }

        /**
         * Verifies updateUserStatus updates target user status and resetPassword generates a BCrypt hash.
         */
        @Test
        void updateUserStatusAndResetPasswordUpdateTargetUser() {
            // Arrange
            UUID targetId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.of(2026, 8, 1, 8, 0));
            Usuario target = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose Quispe",
                    "old-hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 8, 1, 8, 5));
            ReflectionTestUtils.setField(target, "idUsuario", targetId);

            when(usuarioRepository.findById(targetId)).thenReturn(Optional.of(target));
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("NewTemp#1234");
            when(passwordEncoder.encode("NewTemp#1234")).thenReturn("new-bcrypt-hash");
            SolicitudCuenta pendingRecovery = new SolicitudCuenta(
                    "SOL-2026-AB12", AccountRequestType.RECUPERACION_CLAVE, "admin@donjose.pe",
                    targetId, storeId, "Recuperacion de clave", BigDecimal.ZERO,
                    "soporte@credi.pe", 24, LocalDateTime.of(2026, 11, 10, 8, 0));
            when(solicitudCuentaRepository.findByUserIdAndTipoAndEstado(
                    targetId, AccountRequestType.RECUPERACION_CLAVE, AccountRequestStatus.PENDIENTE))
                    .thenReturn(List.of(pendingRecovery));

            // Act
            AdminUserSummaryResponse statusRes = service.updateUserStatus(targetId, UserStatus.BLOQUEADO);
            ResetPasswordResponse resetRes = service.resetPassword(targetId);

            // Assert
            assertThat(statusRes.status()).isEqualTo(UserStatus.BLOQUEADO);
            assertThat(statusRes.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(resetRes.temporaryPassword()).isEqualTo("NewTemp#1234");
            assertThat(target.getPasswordHash()).isEqualTo("new-bcrypt-hash");
            assertThat(target.isMustChangePassword()).isTrue();
            assertThat(pendingRecovery.getEstado()).isEqualTo(AccountRequestStatus.ATENDIDA);
            assertThat(pendingRecovery.getResolvedAt()).isEqualTo(LocalDateTime.now(FIXED_CLOCK));
            verify(solicitudCuentaRepository).saveAll(List.of(pendingRecovery));
            verify(auditLogService).logCurrent(eq("ACTUALIZAR_ESTADO_USUARIO"), eq("USUARIO"), eq(targetId), any());
            verify(auditLogService).logCurrent(eq("RESETEAR_CLAVE_USUARIO"), eq("USUARIO"), eq(targetId), any());
        }

        /**
         * Verifies listing account requests and resolving a BAJA_CUENTA request deactivates the user.
         */
        @Test
        void listAndResolveAccountRequestsDeactivatesUserOnAttendedClosure() {
            // Arrange
            UUID reqId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.of(2026, 8, 1, 8, 0));
            ReflectionTestUtils.setField(tienda, "idTienda", storeId);
            Usuario target = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "maria@credi.pe", "Maria",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 8, 1, 8, 5));
            ReflectionTestUtils.setField(target, "idUsuario", targetUserId);
            SolicitudCuenta closureReq = new SolicitudCuenta(
                    "SOL-2026-CLOS", AccountRequestType.BAJA_CUENTA, "maria@credi.pe",
                    targetUserId, storeId, "Ya no usare el servicio", BigDecimal.ZERO,
                    "soporte@credi.pe", 24, LocalDateTime.of(2026, 11, 10, 9, 0));
            ReflectionTestUtils.setField(closureReq, "idSolicitudCuenta", reqId);

            when(tiendaRepository.findAll()).thenReturn(List.of(tienda));
            when(usuarioRepository.findAll()).thenReturn(List.of(target));
            when(solicitudCuentaRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(closureReq));
            when(solicitudCuentaRepository.findById(reqId)).thenReturn(Optional.of(closureReq));
            when(usuarioRepository.findById(targetUserId)).thenReturn(Optional.of(target));
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            List<AdminAccountRequestResponse> listed = service.listAccountRequests();
            AdminAccountRequestResponse resolved = service.resolveAccountRequest(
                    reqId, new ResolveAccountRequestPayload(AccountRequestStatus.ATENDIDA, "Cuenta cerrada."));

            // Assert
            assertThat(listed).hasSize(1);
            assertThat(listed.get(0).userFullName()).isEqualTo("Maria");
            assertThat(listed.get(0).storeName()).isEqualTo("Bodega Don Jose");
            assertThat(resolved.status()).isEqualTo(AccountRequestStatus.ATENDIDA);
            assertThat(resolved.resolutionNote()).isEqualTo("Cuenta cerrada.");
            assertThat(target.getEstado()).isEqualTo(UserStatus.INACTIVO);
            verify(auditLogService).logCurrent(eq("RESOLVER_SOLICITUD_CUENTA"), eq("SOLICITUD_CUENTA"), eq(reqId),
                    any());
        }
    }

    /**
     * Error-path tests for self-lockout, last active system admin guard, and missing users.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies deactivating oneself or the last active ADMIN_SISTEMA is rejected.
         */
        @Test
        void updateUserStatusRejectsSelfLockoutAndLastSystemAdmin() {
            // Arrange
            UUID otherAdminId = UUID.randomUUID();
            Usuario selfUser = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root Admin",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 7, 1, 8, 0));
            ReflectionTestUtils.setField(selfUser, "idUsuario", ACTOR_ID);
            Usuario otherAdmin = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "backup@credi.pe", "Backup Admin",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 7, 1, 8, 0));
            ReflectionTestUtils.setField(otherAdmin, "idUsuario", otherAdminId);

            when(usuarioRepository.findById(ACTOR_ID)).thenReturn(Optional.of(selfUser));
            when(usuarioRepository.findById(otherAdminId)).thenReturn(Optional.of(otherAdmin));
            when(usuarioRepository.countByRolNombreAndEstado("ADMIN_SISTEMA", UserStatus.ACTIVO)).thenReturn(1L);

            // Act
            Throwable selfThrown = catchThrowable(() -> service.updateUserStatus(ACTOR_ID, UserStatus.INACTIVO));
            Throwable lastAdminThrown = catchThrowable(
                    () -> service.updateUserStatus(otherAdminId, UserStatus.INACTIVO));

            // Assert
            assertThat(selfThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "SELF_LOCKOUT_FORBIDDEN");
            assertThat(lastAdminThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "LAST_SYSTEM_ADMIN");
        }

        /**
         * Verifies updating status or resetting password for missing user throws ResourceNotFoundException.
         */
        @Test
        void operationsOnUnknownUserThrowResourceNotFound() {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            when(usuarioRepository.findById(unknownId)).thenReturn(Optional.empty());

            // Act
            Throwable statusThrown = catchThrowable(
                    () -> service.updateUserStatus(unknownId, UserStatus.ACTIVO));
            Throwable resetThrown = catchThrowable(() -> service.resetPassword(unknownId));

            // Assert
            assertThat(statusThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(resetThrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies invalid resolution status, missing request, and already resolved request are rejected.
         */
        @Test
        void resolveAccountRequestRejectsInvalidStatusMissingAndAlreadyResolved() {
            // Arrange
            UUID unknownReqId = UUID.randomUUID();
            UUID resolvedReqId = UUID.randomUUID();
            SolicitudCuenta alreadyResolved = new SolicitudCuenta(
                    "SOL-2026-DONE", AccountRequestType.RECUPERACION_CLAVE, "user@credi.pe",
                    null, null, "Motivo", BigDecimal.ZERO, "soporte@credi.pe", 24,
                    LocalDateTime.of(2026, 11, 10, 9, 0));
            alreadyResolved.resolve(AccountRequestStatus.ATENDIDA, "Listo", LocalDateTime.of(2026, 11, 10, 10, 0));
            ReflectionTestUtils.setField(alreadyResolved, "idSolicitudCuenta", resolvedReqId);

            when(solicitudCuentaRepository.findById(unknownReqId)).thenReturn(Optional.empty());
            when(solicitudCuentaRepository.findById(resolvedReqId)).thenReturn(Optional.of(alreadyResolved));

            // Act
            Throwable invalidStatus = catchThrowable(() -> service.resolveAccountRequest(
                    resolvedReqId, new ResolveAccountRequestPayload(AccountRequestStatus.PENDIENTE, null)));
            Throwable notFound = catchThrowable(() -> service.resolveAccountRequest(
                    unknownReqId, new ResolveAccountRequestPayload(AccountRequestStatus.ATENDIDA, null)));
            Throwable alreadyDone = catchThrowable(() -> service.resolveAccountRequest(
                    resolvedReqId, new ResolveAccountRequestPayload(AccountRequestStatus.RECHAZADA, "No")));

            // Assert
            assertThat(invalidStatus)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESOLUTION_STATUS");
            assertThat(notFound).isInstanceOf(ResourceNotFoundException.class);
            assertThat(alreadyDone)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "REQUEST_ALREADY_RESOLVED");
        }
    }

    /**
     * Neutral-path tests for keeping own account ACTIVO and unmatched search queries.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies keeping self status as ACTIVO succeeds and unmatched search returns empty list.
         */
        @Test
        void selfKeepActiveAndUnmatchedSearchBehaveNeutrally() {
            // Arrange
            Usuario selfUser = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root Admin",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 7, 1, 8, 0));
            ReflectionTestUtils.setField(selfUser, "idUsuario", ACTOR_ID);
            when(tiendaRepository.findAll()).thenReturn(List.of());
            when(usuarioRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(selfUser));
            when(usuarioRepository.findById(ACTOR_ID)).thenReturn(Optional.of(selfUser));
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            List<AdminUserSummaryResponse> emptySearch = service.listUsers(null, null, "nonexistent");
            AdminUserSummaryResponse keptActive = service.updateUserStatus(ACTOR_ID, UserStatus.ACTIVO);

            // Assert
            assertThat(emptySearch).isEmpty();
            assertThat(keptActive.status()).isEqualTo(UserStatus.ACTIVO);
            assertThat(keptActive.storeName()).isNull();
        }

        /**
         * Verifies rejecting a recovery request uses default resolution note and legacy constructor works.
         */
        @Test
        void rejectAccountRequestUsesDefaultNoteAndLegacyConstructorStillResetsPassword() {
            // Arrange
            UUID reqId = UUID.randomUUID();
            UUID targetId = UUID.randomUUID();
            SolicitudCuenta recoveryReq = new SolicitudCuenta(
                    "SOL-2026-REC1", AccountRequestType.RECUPERACION_CLAVE, "nobody@credi.pe",
                    null, null, "Olvide clave", BigDecimal.ZERO, "soporte@credi.pe", 24,
                    LocalDateTime.of(2026, 11, 10, 9, 0));
            ReflectionTestUtils.setField(recoveryReq, "idSolicitudCuenta", reqId);
            Usuario target = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), null, "admin@store.pe", "Admin",
                    "old", UserStatus.ACTIVO, LocalDateTime.of(2026, 8, 1, 8, 0));
            ReflectionTestUtils.setField(target, "idUsuario", targetId);

            when(solicitudCuentaRepository.findById(reqId)).thenReturn(Optional.of(recoveryReq));
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findAll()).thenReturn(List.of());
            when(usuarioRepository.findAll()).thenReturn(List.of());
            when(usuarioRepository.findById(targetId)).thenReturn(Optional.of(target));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("Legacy#2026");
            when(passwordEncoder.encode("Legacy#2026")).thenReturn("legacy-hash");

            AdminUserService legacyService = new AdminUserService(
                    usuarioRepository, tiendaRepository, passwordEncoder, passwordGenerator, auditLogService);

            // Act
            AdminAccountRequestResponse rejected = service.resolveAccountRequest(
                    reqId, new ResolveAccountRequestPayload(AccountRequestStatus.RECHAZADA, "  "));
            ResetPasswordResponse legacyReset = legacyService.resetPassword(targetId);

            // Assert
            assertThat(rejected.status()).isEqualTo(AccountRequestStatus.RECHAZADA);
            assertThat(rejected.resolutionNote()).isEqualTo("Solicitud rechazada por administracion.");
            assertThat(rejected.userFullName()).isNull();
            assertThat(rejected.storeName()).isNull();
            assertThat(legacyReset.temporaryPassword()).isEqualTo("Legacy#2026");
        }

        /**
         * Verifies listUsers page slicing, clamped size, and listAccountRequests currency/filter resolution.
         */
        @Test
        void listUsersPagesAndListAccountRequestsResolvesCurrencyAndFilters() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID clientUserId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            Rol clientRole = new Rol("CLIENTE", "Cliente");
            UUID u1Id = clientUserId;
            UUID u2Id = UUID.randomUUID();
            UUID u3Id = UUID.randomUUID();
            Usuario u1 = new Usuario(
                    clientRole, storeId, "u1@credi.pe", "Uno", "h", UserStatus.ACTIVO,
                    LocalDateTime.of(2026, 11, 10, 10, 0));
            ReflectionTestUtils.setField(u1, "idUsuario", u1Id);
            Usuario u2 = new Usuario(
                    clientRole, storeId, "u2@credi.pe", "Dos", "h", UserStatus.ACTIVO,
                    LocalDateTime.of(2026, 11, 10, 9, 0));
            ReflectionTestUtils.setField(u2, "idUsuario", u2Id);
            Usuario u3 = new Usuario(
                    clientRole, storeId, "u3@credi.pe", "Tres", "h", UserStatus.ACTIVO,
                    LocalDateTime.of(2026, 11, 10, 8, 0));
            ReflectionTestUtils.setField(u3, "idUsuario", u3Id);
            Cliente cliente = new Cliente(
                    storeId, clientUserId, "CLI-009", DocumentType.DNI, "70000001",
                    "Uno", "Cliente", "999111222", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia usdCond = new CondicionCrediticia(
                    cliente, CurrencyCode.USD, new BigDecimal("500.00"), (short) 12, (short) 20,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350"), null, true, LocalDateTime.now(FIXED_CLOCK));
            SolicitudCuenta usdClosure = new SolicitudCuenta(
                    "SOL-2026-USD12345", AccountRequestType.BAJA_CUENTA, "u1@credi.pe",
                    clientUserId, storeId, "Cierre", BigDecimal.ZERO, "soporte", 24,
                    LocalDateTime.now(FIXED_CLOCK));
            SolicitudCuenta penRecovery = new SolicitudCuenta(
                    "SOL-2026-PEN12345", AccountRequestType.RECUPERACION_CLAVE, "u2@credi.pe",
                    null, null, "Clave", BigDecimal.ZERO, "soporte", 24,
                    LocalDateTime.now(FIXED_CLOCK));

            when(tiendaRepository.findAll()).thenReturn(List.of());
            when(usuarioRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(u1, u2, u3));
            when(usuarioRepository.findAll()).thenReturn(List.of(u1, u2));
            when(solicitudCuentaRepository.findAllByOrderByCreatedAtDesc())
                    .thenReturn(List.of(usdClosure, penRecovery));
            when(clienteRepository.findByUserId(clientUserId)).thenReturn(Optional.of(cliente));
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId))
                    .thenReturn(Optional.of(usdCond));

            // Act
            AdminUserService.PagedUsersResult page1 = service.listUsers(null, null, null, 1, 2);
            AdminUserService.PagedUsersResult clamped = service.listUsers(null, null, null, -1, 500);
            List<AdminAccountRequestResponse> filteredReqs = service.listAccountRequests(
                    AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE);
            List<AdminAccountRequestResponse> allReqs = service.listAccountRequests();

            // Assert
            assertThat(page1.totalCount()).isEqualTo(3);
            assertThat(page1.totalPages()).isEqualTo(2);
            assertThat(page1.items()).hasSize(1);
            assertThat(page1.items().get(0).email()).isEqualTo("u3@credi.pe");
            assertThat(clamped.page()).isEqualTo(0);
            assertThat(clamped.size()).isEqualTo(100);
            assertThat(filteredReqs).hasSize(1);
            assertThat(filteredReqs.get(0).currency()).isEqualTo("USD");
            assertThat(allReqs).hasSize(2);
            assertThat(allReqs.get(1).currency()).isEqualTo("PEN");
        }
    }
}
