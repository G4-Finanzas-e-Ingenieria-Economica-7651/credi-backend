package com.credi.store.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.RolRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.PasswordGenerator;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.StoreListResponse;
import com.credi.store.application.dto.StoreSummaryResponse;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link AdminStoreService} covering store onboarding,
 * duplicate RUC/email checks, deactivation/reactivation cascades, and filtering.
 */
@ExtendWith(MockitoExtension.class)
class AdminStoreServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-10-15T12:00:00Z"), ZoneOffset.UTC);

    @Mock
    private TiendaRepository tiendaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private RolRepository rolRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private PasswordGenerator passwordGenerator;

    @Mock
    private AuditLogService auditLogService;

    private AdminStoreService adminStoreService;

    @BeforeEach
    void setUp() {
        adminStoreService = new AdminStoreService(
                tiendaRepository,
                usuarioRepository,
                rolRepository,
                passwordEncoder,
                passwordGenerator,
                auditLogService,
                FIXED_CLOCK);
    }

    /**
     * Happy-path tests for store onboarding and lifecycle management.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that creating a store provisions its ADMIN_NEGOCIO user with a temporary password.
         */
        @Test
        void createStoreProvisionsStoreAndAdminUser() {
            // Arrange
            CreateStoreRequest request = new CreateStoreRequest(
                    "20512345678",
                    "Bodega San Martin SAC",
                    "Bodega San Martin",
                    "Abarrotes",
                    "Av. Lima 123",
                    "987654321",
                    "admin@sanmartin.pe",
                    "Carlos Perez");
            Rol role = new Rol("ADMIN_NEGOCIO", "Administrador de Negocio");
            when(tiendaRepository.existsByRuc("20512345678")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("admin@sanmartin.pe")).thenReturn(false);
            when(rolRepository.findByNombre("ADMIN_NEGOCIO")).thenReturn(Optional.of(role));
            when(tiendaRepository.save(any(Tienda.class))).thenAnswer(inv -> inv.getArgument(0));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("TempPass123!");
            when(passwordEncoder.encode("TempPass123!")).thenReturn("$2a$10$encoded");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            CreateStoreResponse response = adminStoreService.createStore(request);

            // Assert
            assertThat(response.store().ruc()).isEqualTo("20512345678");
            assertThat(response.temporaryPassword()).isEqualTo("TempPass123!");
            assertThat(response.adminUser().email()).isEqualTo("admin@sanmartin.pe");
            org.mockito.ArgumentCaptor<Usuario> userCaptor = org.mockito.ArgumentCaptor.forClass(Usuario.class);
            verify(usuarioRepository).save(userCaptor.capture());
            assertThat(userCaptor.getValue().isMustChangePassword()).isTrue();
            verify(auditLogService).logCurrent(eq("CREAR_TIENDA"), eq("TIENDA"), any(), any());
        }

        /**
         * Verifies deactivating and reactivating a store cascades to its ADMIN_NEGOCIO accounts.
         */
        @Test
        void updateStoreStatusDeactivatesAndReactivatesStoreAndAdmins() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            Tienda tienda = new Tienda(
                    "20512345678", "Bodega SAC", "Bodega", "Abarrotes",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(tienda, "idTienda", storeId);
            Usuario admin = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@bodega.pe", "Carlos",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));
            when(usuarioRepository.findByStoreIdAndRolNombreOrderByCreatedAtAsc(storeId, "ADMIN_NEGOCIO"))
                    .thenReturn(List.of(admin));
            when(tiendaRepository.save(any(Tienda.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            StoreSummaryResponse deactivated = adminStoreService.updateStoreStatus(storeId, StoreStatus.INACTIVA);
            StoreSummaryResponse reactivated = adminStoreService.updateStoreStatus(storeId, StoreStatus.ACTIVA);

            // Assert
            assertThat(deactivated.status()).isEqualTo(StoreStatus.INACTIVA);
            assertThat(deactivated.deactivatedAt()).isEqualTo(LocalDate.of(2026, 10, 15));
            assertThat(reactivated.status()).isEqualTo(StoreStatus.ACTIVA);
            assertThat(reactivated.deactivatedAt()).isNull();
            assertThat(admin.getEstado()).isEqualTo(UserStatus.ACTIVO);
            verify(auditLogService).logCurrent(eq("BAJA_TIENDA"), eq("TIENDA"), eq(storeId), any());
            verify(auditLogService).logCurrent(eq("REACTIVAR_TIENDA"), eq("TIENDA"), eq(storeId), any());
        }
    }

    /**
     * Error-path tests for duplicate RUC, duplicate admin email, missing store names, and missing stores.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that registering a store with a duplicate RUC is rejected.
         */
        @Test
        void createStoreRejectsDuplicateRuc() {
            // Arrange
            CreateStoreRequest request = new CreateStoreRequest(
                    "20512345678",
                    "Bodega SAC",
                    "Bodega",
                    "Abarrotes",
                    "Av. Lima 123",
                    "987654321",
                    "admin@bodega.pe",
                    "Ana");
            when(tiendaRepository.existsByRuc("20512345678")).thenReturn(true);

            // Act
            Throwable thrown = catchThrowable(() -> adminStoreService.createStore(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("20512345678");
        }

        /**
         * Verifies that registering a store with an already used admin email is rejected.
         */
        @Test
        void createStoreRejectsDuplicateAdminEmail() {
            // Arrange
            CreateStoreRequest request = new CreateStoreRequest(
                    "20512345679",
                    "Bodega SAC",
                    "Bodega",
                    "Abarrotes",
                    "Av. Lima 123",
                    "987654321",
                    "used@bodega.pe",
                    "Ana");
            when(tiendaRepository.existsByRuc("20512345679")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("used@bodega.pe")).thenReturn(true);

            // Act
            Throwable thrown = catchThrowable(() -> adminStoreService.createStore(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("used@bodega.pe");
        }

        /**
         * Verifies blank store names and unknown store UUID updates throw domain exceptions.
         */
        @Test
        void createStoreBlankNamesAndUnknownStoreUpdateThrowDomainExceptions() {
            // Arrange
            CreateStoreRequest blankNames = new CreateStoreRequest(
                    "20512345680", "  ", null, "Abarrotes", "Av. Lima 123", "987654321",
                    "new@bodega.pe", "Ana");
            UUID unknownId = UUID.randomUUID();
            when(tiendaRepository.existsByRuc("20512345680")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("new@bodega.pe")).thenReturn(false);
            when(tiendaRepository.findById(unknownId)).thenReturn(Optional.empty());

            // Act
            Throwable nameThrown = catchThrowable(() -> adminStoreService.createStore(blankNames));
            Throwable updateThrown = catchThrowable(
                    () -> adminStoreService.updateStoreStatus(unknownId, StoreStatus.INACTIVA));

            // Assert
            assertThat(nameThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "STORE_NAME_REQUIRED");
            assertThat(updateThrown).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral and filtering tests for store listing and fallback naming.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that listStores returns active and inactive counts alongside filtered items.
         */
        @Test
        void listStoresReturnsCountsAndFilteredItems() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            Tienda active = new Tienda(
                    "20512345678", "Bodega SAC", "Bodega", "Abarrotes",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(active, "idTienda", storeId);
            Usuario admin = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@bodega.pe", "Carlos",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            when(tiendaRepository.countByEstado(StoreStatus.ACTIVA)).thenReturn(1L);
            when(tiendaRepository.countByEstado(StoreStatus.INACTIVA)).thenReturn(0L);
            when(usuarioRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(admin));
            when(tiendaRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(active));

            // Act
            StoreListResponse filtered = adminStoreService.listStores(StoreStatus.ACTIVA, "bodega");
            StoreListResponse byRazonSocial = adminStoreService.listStores(null, "sac");
            StoreListResponse unfiltered = adminStoreService.listStores(null, null);

            // Assert
            assertThat(filtered.activeCount()).isEqualTo(1L);
            assertThat(filtered.inactiveCount()).isEqualTo(0L);
            assertThat(filtered.items()).hasSize(1);
            assertThat(filtered.items().get(0).adminEmail()).isEqualTo("admin@bodega.pe");
            assertThat(byRazonSocial.items()).hasSize(1);
            assertThat(unfiltered.items()).hasSize(1);
        }

        /**
         * Verifies fallback naming when commercial name or admin full name is omitted.
         */
        @Test
        void createStoreFallsBackToBusinessNameAndDefaultAdminName() {
            // Arrange
            CreateStoreRequest request = new CreateStoreRequest(
                    "20512345681", "Panaderia Norte SAC", " ", "Panaderia",
                    "Jr. Sol 50", "987111222", "pan@norte.pe", null);
            Rol role = new Rol("ADMIN_NEGOCIO", "Admin");
            when(tiendaRepository.existsByRuc("20512345681")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("pan@norte.pe")).thenReturn(false);
            when(rolRepository.findByNombre("ADMIN_NEGOCIO")).thenReturn(Optional.of(role));
            when(tiendaRepository.save(any(Tienda.class))).thenAnswer(inv -> inv.getArgument(0));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("Temp#1234");
            when(passwordEncoder.encode("Temp#1234")).thenReturn("hash");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            CreateStoreResponse response = adminStoreService.createStore(request);

            // Assert
            assertThat(response.store().commercialName()).isEqualTo("Panaderia Norte SAC");
            assertThat(response.adminUser().fullName()).isEqualTo("Administrador Panaderia Norte SAC");
        }
    }
}
