package com.credi.iam.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for IAM domain entities ({@link Usuario} and {@link Rol}).
 */
class IamDomainModelsTest {

    /**
     * Positive-path tests exercising constructors, getters, and setters.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link Rol} and {@link Usuario} retain and update identity properties cleanly.
         */
        @Test
        void rolAndUsuarioExposeAllPropertiesAndSetters() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            LocalDateTime createdAt = LocalDateTime.of(2026, 8, 1, 8, 5);
            Rol role = new Rol("ADMIN_NEGOCIO", "Administrador de tienda");
            Usuario user = new Usuario(
                    role, storeId, "admin@donjose.pe", "Jose Quispe",
                    "old-hash", UserStatus.ACTIVO, createdAt);

            // Act
            user.setNombreCompleto("Jose Alberto Quispe");
            user.setPasswordHash("new-hash");
            user.setEstado(UserStatus.BLOQUEADO);

            // Assert
            assertThat(role.getIdRol()).isNull();
            assertThat(role.getNombre()).isEqualTo("ADMIN_NEGOCIO");
            assertThat(role.getDescripcion()).isEqualTo("Administrador de tienda");

            assertThat(user.getIdUsuario()).isNull();
            assertThat(user.getRol()).isSameAs(role);
            assertThat(user.getStoreId()).isEqualTo(storeId);
            assertThat(user.getCorreo()).isEqualTo("admin@donjose.pe");
            assertThat(user.getNombreCompleto()).isEqualTo("Jose Alberto Quispe");
            assertThat(user.getPasswordHash()).isEqualTo("new-hash");
            assertThat(user.getEstado()).isEqualTo(UserStatus.BLOQUEADO);
            assertThat(user.getCreatedAt()).isEqualTo(createdAt);
        }
    }

    /**
     * Negative-path tests for invalid user status enum lookups.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid {@link UserStatus} names throw IllegalArgumentException.
         */
        @Test
        void invalidUserStatusThrowsIllegalArgument() {
            // Arrange
            String unknownStatus = "SUSPENDED";

            // Act
            Throwable thrown = catchThrowable(() -> UserStatus.valueOf(unknownStatus));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path tests verifying JPA protected no-argument constructors.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies {@link Rol} and {@link Usuario} expose protected no-arg constructors for ORM hydration.
         */
        @Test
        void jpaProtectedConstructorsInstantiateEmptyEntities() {
            // Arrange
            Rol emptyRole;
            Usuario emptyUser;

            // Act
            emptyRole = new Rol();
            emptyUser = new Usuario();

            // Assert
            assertThat(emptyRole.getNombre()).isNull();
            assertThat(emptyUser.getCorreo()).isNull();
        }
    }
}
