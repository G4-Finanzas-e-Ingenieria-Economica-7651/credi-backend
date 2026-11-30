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
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.iam.application.dto.AuthSessionResponse;
import com.credi.iam.application.dto.ChangePasswordRequest;
import com.credi.iam.application.dto.ChangePasswordResponse;
import com.credi.iam.application.dto.LoginRequest;
import com.credi.iam.application.dto.RecoverPasswordRequest;
import com.credi.iam.application.dto.RecoverPasswordResponse;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.JwtTokenService;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link AuthService} covering profile-validated login, current session lookup,
 * tenant/account status checks, and non-enumerating password recovery.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private TiendaRepository tiendaRepository;

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenService jwtTokenService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private SolicitudCuentaRepository solicitudCuentaRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                usuarioRepository,
                tiendaRepository,
                clienteRepository,
                passwordEncoder,
                jwtTokenService,
                auditLogService,
                solicitudCuentaRepository,
                Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for login across roles and current session retrieval.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that an active ADMIN_NEGOCIO user in an active store receives a signed JWT session.
         */
        @Test
        void loginSucceedsForActiveStoreAdmin() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            Rol role = new Rol("ADMIN_NEGOCIO", "Administrador de Negocio");
            Usuario user = new Usuario(
                    role, storeId, "admin@store.pe", "Carlos Perez", "$2a$10$hash",
                    UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(user, "idUsuario", UUID.randomUUID());
            Tienda tienda = new Tienda(
                    "20512345678", "Bodega SAC", "Bodega", "Abarrotes",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now());
            LoginRequest request = new LoginRequest("TIENDA", "admin@store.pe", "Secret123!", false);

            when(usuarioRepository.findByCorreoIgnoreCase("admin@store.pe")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("Secret123!", "$2a$10$hash")).thenReturn(true);
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(jwtTokenService.generateToken(any(), eq(false))).thenReturn("jwt-token");

            // Act
            AuthSessionResponse response = authService.login(request);

            // Assert
            assertThat(response.token()).isEqualTo("jwt-token");
            assertThat(response.role()).isEqualTo("ADMIN_NEGOCIO");
            assertThat(response.storeName()).isEqualTo("Bodega");
        }

        /**
         * Verifies that an active CLIENTE and ADMIN_SISTEMA authenticate with expected tenant scopes.
         */
        @Test
        void loginSucceedsForClienteAndSystemAdmin() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID clientUserId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            UUID sysAdminId = UUID.randomUUID();

            Usuario clientUser = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "maria.mendoza", "Maria Mendoza",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(clientUser, "idUsuario", clientUserId);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now());
            Cliente cliente = new Cliente(
                    storeId, clientUserId, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);

            Usuario sysAdmin = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Admin"), null, "admin@credi.pe", "Root Admin",
                    "hash2", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(sysAdmin, "idUsuario", sysAdminId);

            when(usuarioRepository.findByCorreoIgnoreCase("maria.mendoza")).thenReturn(Optional.of(clientUser));
            when(passwordEncoder.matches("Pass123!", "hash")).thenReturn(true);
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(clienteRepository.findByUserId(clientUserId)).thenReturn(Optional.of(cliente));
            when(usuarioRepository.findByCorreoIgnoreCase("admin@credi.pe")).thenReturn(Optional.of(sysAdmin));
            when(passwordEncoder.matches("Root123!", "hash2")).thenReturn(true);
            when(jwtTokenService.generateToken(any(), eq(true))).thenReturn("jwt-remember");

            // Act
            AuthSessionResponse clientRes = authService.login(
                    new LoginRequest("CLIENTE", "maria.mendoza", "Pass123!", true));
            AuthSessionResponse adminRes = authService.login(
                    new LoginRequest("ADMIN", "admin@credi.pe", "Root123!", true));

            // Assert
            assertThat(clientRes.clientId()).isEqualTo(clientId);
            assertThat(clientRes.clientCode()).isEqualTo("CLI-001");
            assertThat(adminRes.role()).isEqualTo("ADMIN_SISTEMA");
            assertThat(adminRes.storeId()).isNull();
        }

        /**
         * Verifies getCurrentUser resolves active session metadata for authenticated CLIENTE.
         */
        @Test
        void getCurrentUserReturnsAuthenticatedClientSession() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "CLIENTE", storeId, clientId, "maria.mendoza"));
            Usuario user = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "maria.mendoza", "Maria Mendoza",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now());
            Cliente cliente = new Cliente(
                    storeId, userId, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(clienteRepository.findByUserId(userId)).thenReturn(Optional.of(cliente));

            // Act
            AuthSessionResponse session = authService.getCurrentUser();

            // Assert
            assertThat(session.token()).isEmpty();
            assertThat(session.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(session.clientCode()).isEqualTo("CLI-001");
        }

        /**
         * Verifies authenticated changePassword updates BCrypt hash and logs CAMBIAR_CONTRASENA without secrets.
         */
        @Test
        void changePasswordUpdatesHashAndAuditsWithoutSecrets() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe"));
            Usuario user = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose",
                    "$2a$10$oldHash", UserStatus.ACTIVO, LocalDateTime.now());
            user.setMustChangePassword(true);
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("TiendaDonJose2026!", "$2a$10$oldHash")).thenReturn(true);
            when(passwordEncoder.matches("NuevaClave2026!", "$2a$10$oldHash")).thenReturn(false);
            when(passwordEncoder.encode("NuevaClave2026!")).thenReturn("$2a$10$newHash");

            // Act
            ChangePasswordResponse res = authService.changePassword(
                    new ChangePasswordRequest("TiendaDonJose2026!", "NuevaClave2026!"));

            // Assert
            assertThat(res.message()).contains("actualizó correctamente");
            assertThat(user.getPasswordHash()).isEqualTo("$2a$10$newHash");
            assertThat(user.isMustChangePassword()).isFalse();
            verify(usuarioRepository).save(user);
            verify(auditLogService).log(
                    eq(userId), eq(storeId), eq("CAMBIAR_CONTRASENA"), eq("USUARIO"), eq(userId), any());
        }
    }

    /**
     * Error-path tests for invalid credentials, profile mismatch, inactive accounts, and missing records.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that wrong password and profile mismatch throw BadCredentialsException.
         */
        @Test
        void loginRejectsInvalidPasswordAndProfileMismatch() {
            // Arrange
            Rol role = new Rol("ADMIN_NEGOCIO", "Administrador de Negocio");
            Usuario user = new Usuario(
                    role, UUID.randomUUID(), "admin@store.pe", "Carlos", "$2a$10$hash",
                    UserStatus.ACTIVO, LocalDateTime.now());
            when(usuarioRepository.findByCorreoIgnoreCase("admin@store.pe")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("wrong", "$2a$10$hash")).thenReturn(false);
            when(passwordEncoder.matches("Secret123!", "$2a$10$hash")).thenReturn(true);

            // Act
            Throwable wrongPassThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("TIENDA", "admin@store.pe", "wrong", false)));
            Throwable mismatchThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("CLIENTE", "admin@store.pe", "Secret123!", false)));

            // Assert
            assertThat(wrongPassThrown).isInstanceOf(BadCredentialsException.class);
            assertThat(mismatchThrown).isInstanceOf(BadCredentialsException.class);
        }

        /**
         * Verifies that inactive store, inactive user, missing store, or missing client throws Unauthorized.
         */
        @Test
        void loginRejectsInactiveStoreInactiveUserAndMissingTenantBindings() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            Rol adminRole = new Rol("ADMIN_NEGOCIO", "Admin");
            Rol clientRole = new Rol("CLIENTE", "Cliente");
            Usuario inactiveUser = new Usuario(
                    adminRole, storeId, "inactive@store.pe", "Inactive", "h",
                    UserStatus.INACTIVO, LocalDateTime.now());
            Usuario storeUser = new Usuario(
                    adminRole, storeId, "admin@store.pe", "Carlos", "h",
                    UserStatus.ACTIVO, LocalDateTime.now());
            Usuario noStoreUser = new Usuario(
                    adminRole, null, "nostore@store.pe", "NoStore", "h",
                    UserStatus.ACTIVO, LocalDateTime.now());
            Usuario noClientProfileUser = new Usuario(
                    clientRole, storeId, "noclient@store.pe", "NoClient", "h",
                    UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(noClientProfileUser, "idUsuario", UUID.randomUUID());

            Tienda inactiveStore = new Tienda(
                    "20512345678", "Bodega SAC", "Bodega", "Abarrotes",
                    "Av. Lima", "999", StoreStatus.INACTIVA, LocalDateTime.now());
            Tienda activeStore = new Tienda(
                    "20512345679", "Bodega 2 SAC", "Bodega 2", "Abarrotes",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now());

            when(passwordEncoder.matches(eq("Secret123!"), any())).thenReturn(true);
            when(usuarioRepository.findByCorreoIgnoreCase("inactive@store.pe")).thenReturn(Optional.of(inactiveUser));
            when(usuarioRepository.findByCorreoIgnoreCase("admin@store.pe")).thenReturn(Optional.of(storeUser));
            when(usuarioRepository.findByCorreoIgnoreCase("nostore@store.pe")).thenReturn(Optional.of(noStoreUser));
            when(usuarioRepository.findByCorreoIgnoreCase("noclient@store.pe"))
                    .thenReturn(Optional.of(noClientProfileUser));
            when(tiendaRepository.findById(storeId))
                    .thenReturn(Optional.of(inactiveStore))
                    .thenReturn(Optional.of(activeStore));
            when(clienteRepository.findByUserId(noClientProfileUser.getIdUsuario())).thenReturn(Optional.empty());

            // Act
            Throwable inactiveUserThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("TIENDA", "inactive@store.pe", "Secret123!", false)));
            Throwable inactiveStoreThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("TIENDA", "admin@store.pe", "Secret123!", false)));
            Throwable noStoreThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("TIENDA", "nostore@store.pe", "Secret123!", false)));
            Throwable noClientThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("CLIENTE", "noclient@store.pe", "Secret123!", false)));

            // Assert
            assertThat(inactiveUserThrown).isInstanceOf(UnauthorizedTenantAccessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "ACCOUNT_INACTIVE");
            assertThat(inactiveStoreThrown).isInstanceOf(UnauthorizedTenantAccessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "STORE_INACTIVE");
            assertThat(noStoreThrown).isInstanceOf(UnauthorizedTenantAccessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "MISSING_STORE_SCOPE");
            assertThat(noClientThrown).isInstanceOf(UnauthorizedTenantAccessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "MISSING_CLIENT_PROFILE");
        }

        /**
         * Verifies unknown profile and missing authenticated user in getCurrentUser throw exceptions.
         */
        @Test
        void loginUnknownProfileAndMissingCurrentUserThrow() {
            // Arrange
            UUID userId = UUID.randomUUID();
            LoginRequest request = new LoginRequest("UNKNOWN", "admin@store.pe", "Secret123!", false);
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "ADMIN_SISTEMA", null, null, "root@credi.pe"));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.empty());

            // Act
            Throwable profileThrown = catchThrowable(() -> authService.login(request));
            Throwable userMissingThrown = catchThrowable(() -> authService.getCurrentUser());

            // Assert
            assertThat(profileThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(userMissingThrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies changePassword rejects wrong current password, password reuse, and missing user.
         */
        @Test
        void changePasswordRejectsWrongCurrentPasswordReuseAndMissingUser() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID missingId = UUID.randomUUID();
            Usuario user = new Usuario(
                    new Rol("CLIENTE", "Cliente"), UUID.randomUUID(), "maria.mendoza", "Maria",
                    "$2a$10$oldHash", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(user, "idUsuario", userId);

            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(usuarioRepository.findById(missingId)).thenReturn(Optional.empty());
            when(passwordEncoder.matches("Wrong1!", "$2a$10$oldHash")).thenReturn(false);
            when(passwordEncoder.matches("ClienteMaria2026!", "$2a$10$oldHash")).thenReturn(true);

            // Act
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "CLIENTE", user.getStoreId(), UUID.randomUUID(), "maria"));
            Throwable wrongCurrent = catchThrowable(() -> authService.changePassword(
                    new ChangePasswordRequest("Wrong1!", "NuevaClave2026!")));
            Throwable reuseLiteral = catchThrowable(() -> authService.changePassword(
                    new ChangePasswordRequest("ClienteMaria2026!", "ClienteMaria2026!")));
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(missingId, "CLIENTE", user.getStoreId(), null, "ghost"));
            Throwable missingUser = catchThrowable(() -> authService.changePassword(
                    new ChangePasswordRequest("ClienteMaria2026!", "NuevaClave2026!")));

            // Assert
            assertThat(wrongCurrent)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_CURRENT_PASSWORD");
            assertThat(reuseLiteral)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PASSWORD_REUSE_NOT_ALLOWED");
            assertThat(missingUser).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral-path tests for non-enumerating password recovery.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies password recovery returns identical non-enumerating messages for known and unknown users.
         */
        @Test
        void recoverPasswordReturnsUniformNonEnumeratingMessageForKnownAndUnknownUsers() {
            // Arrange
            UUID knownId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            Usuario knownUser = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@store.pe", "Carlos",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(knownUser, "idUsuario", knownId);
            when(usuarioRepository.findByCorreoIgnoreCase("nobody@store.pe")).thenReturn(Optional.empty());
            when(usuarioRepository.findByCorreoIgnoreCase("admin@store.pe")).thenReturn(Optional.of(knownUser));
            when(solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(false);
            when(solicitudCuentaRepository.save(any(SolicitudCuenta.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            RecoverPasswordResponse unknownRes = authService.requestPasswordRecovery(
                    new RecoverPasswordRequest("nobody@store.pe", null));
            RecoverPasswordResponse knownRes = authService.requestPasswordRecovery(
                    new RecoverPasswordRequest("admin@store.pe", "NEGOCIO"));
            RecoverPasswordResponse legacyRes = new RecoverPasswordResponse("Msg", "Note");

            // Assert
            assertThat(unknownRes.message()).contains("Si tu cuenta existe");
            assertThat(knownRes.message()).isEqualTo(unknownRes.message());
            assertThat(unknownRes.trackingCode()).startsWith("SOL-2026-");
            assertThat(unknownRes.trackingCode()).hasSize(17);
            assertThat(knownRes.trackingCode()).startsWith("SOL-2026-");
            assertThat(knownRes.trackingCode()).hasSize(17);
            assertThat(knownRes.slaHours()).isEqualTo(24);
            assertThat(knownRes.supportChannel()).contains("soporte@credi.pe");
            assertThat(legacyRes.trackingCode()).isNull();
            assertThat(legacyRes.slaHours()).isEqualTo(24);

            ArgumentCaptor<SolicitudCuenta> captor = ArgumentCaptor.forClass(SolicitudCuenta.class);
            verify(solicitudCuentaRepository, org.mockito.Mockito.times(2)).save(captor.capture());
            assertThat(captor.getAllValues().get(0).getTipo()).isEqualTo(AccountRequestType.RECUPERACION_CLAVE);
            assertThat(captor.getAllValues().get(0).getEstado()).isEqualTo(AccountRequestStatus.PENDIENTE);
            assertThat(captor.getAllValues().get(0).getUserId()).isNull();
            assertThat(captor.getAllValues().get(1).getUserId()).isEqualTo(knownId);
            verify(auditLogService).log(
                    eq(null), eq(null), eq("SOLICITUD_RECUPERACION"), eq("USUARIO"), eq(null), any());
            verify(auditLogService).log(
                    eq(knownId), eq(storeId), eq("SOLICITUD_RECUPERACION"), eq("USUARIO"), eq(knownId), any());
        }

        /**
         * Verifies dedicated identifier locks out after 5 consecutive failures and throws 429,
         * while login propagates mustChangePassword flag accurately.
         */
        @Test
        void loginLocksDedicatedIdentifierAfterFiveFailuresAndPropagatesMustChangePassword() {
            // Arrange
            Rol role = new Rol("ADMIN_SISTEMA", "Sys");
            Usuario user = new Usuario(
                    role, null, "lockout-test@credi.pe", "Test", "$2a$10$hash",
                    UserStatus.ACTIVO, LocalDateTime.now());
            user.setMustChangePassword(true);
            ReflectionTestUtils.setField(user, "idUsuario", UUID.randomUUID());
            when(usuarioRepository.findByCorreoIgnoreCase("lockout-test@credi.pe")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("Valid123!", "$2a$10$hash")).thenReturn(true);
            when(passwordEncoder.matches("Wrong!", "$2a$10$hash")).thenReturn(false);
            when(jwtTokenService.generateToken(any(), eq(false))).thenReturn("jwt-flag");

            // Act
            AuthSessionResponse flaggedSession = authService.login(
                    new LoginRequest("ADMIN", "lockout-test@credi.pe", "Valid123!", false), "10.10.0.1");
            for (int i = 0; i < 5; i++) {
                catchThrowable(() -> authService.login(
                        new LoginRequest("ADMIN", "lockout-test@credi.pe", "Wrong!", false), "10.10.0.1"));
            }
            Throwable lockedThrown = catchThrowable(() -> authService.login(
                    new LoginRequest("ADMIN", "lockout-test@credi.pe", "Valid123!", false), "10.10.0.1"));

            // Assert
            assertThat(flaggedSession.mustChangePassword()).isTrue();
            assertThat(lockedThrown).isInstanceOf(TooManyRequestsException.class)
                    .hasFieldOrPropertyWithValue("retryAfterSeconds", 900L);
        }
    }
}
