package com.credi.shared.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Unit tests for {@link TenantContext} and {@link AuthenticatedPrincipal}.
 */
class TenantContextTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /**
     * Happy-path tests for tenant binding and role/store/client scope enforcement.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that requireStoreId returns the principal's storeId for store admins and requested store for root.
         */
        @Test
        void requireStoreIdReturnsAuthorizedStoreScope() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID requestedStore = UUID.randomUUID();
            AuthenticatedPrincipal storeAdmin = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, null, "admin@store.pe");
            AuthenticatedPrincipal sysAdmin = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe");

            // Act
            TenantContext.setCurrentPrincipal(storeAdmin);
            UUID resolvedOwn = TenantContext.requireStoreId(null);
            UUID resolvedMatching = TenantContext.requireStoreId(storeId);
            TenantContext.setCurrentPrincipal(sysAdmin);
            UUID resolvedSysAdmin = TenantContext.requireStoreId(requestedStore);

            // Assert
            assertThat(resolvedOwn).isEqualTo(storeId);
            assertThat(resolvedMatching).isEqualTo(storeId);
            assertThat(resolvedSysAdmin).isEqualTo(requestedStore);
            assertThat(storeAdmin.isStoreAdmin()).isTrue();
            assertThat(sysAdmin.isSystemAdmin()).isTrue();
        }

        /**
         * Verifies that requireClientId resolves own clientId for CLIENTE and target clientId for store admins.
         */
        @Test
        void requireClientIdResolvesClientAndAdminScopes() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            AuthenticatedPrincipal clientPrincipal = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "CLIENTE", storeId, clientId, "cli@store.pe");
            AuthenticatedPrincipal adminPrincipal = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, null, "admin@store.pe");

            // Act
            TenantContext.setCurrentPrincipal(clientPrincipal);
            UUID resolvedClient = TenantContext.requireClientId(null);
            TenantContext.setCurrentPrincipal(adminPrincipal);
            UUID resolvedAdminTarget = TenantContext.requireClientId(clientId);
            AuthenticatedPrincipal roleCheck = TenantContext.requireRole("ADMIN_NEGOCIO", "ADMIN_SISTEMA");

            // Assert
            assertThat(resolvedClient).isEqualTo(clientId);
            assertThat(resolvedAdminTarget).isEqualTo(clientId);
            assertThat(roleCheck).isEqualTo(adminPrincipal);
            assertThat(clientPrincipal.isClient()).isTrue();
        }

        /**
         * Verifies that requireStoreOwnership succeeds for matching store and system administrators.
         */
        @Test
        void requireStoreOwnershipAllowsMatchingStoreAndSystemAdmin() {
            // Arrange
            UUID storeId = UUID.randomUUID();
            AuthenticatedPrincipal storeAdmin = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, null, "admin@store.pe");
            AuthenticatedPrincipal sysAdmin = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe");

            // Act
            TenantContext.setCurrentPrincipal(storeAdmin);
            Throwable storeThrown = catchThrowable(() -> TenantContext.requireStoreOwnership(storeId));
            TenantContext.setCurrentPrincipal(sysAdmin);
            Throwable sysThrown = catchThrowable(() -> TenantContext.requireStoreOwnership(storeId));

            // Assert
            assertThat(storeThrown).isNull();
            assertThat(sysThrown).isNull();
        }
    }

    /**
     * Error-path tests for unauthenticated access, forbidden roles, and cross-tenant isolation.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that getCurrentPrincipal throws UnauthorizedTenantAccessException when unauthenticated.
         */
        @Test
        void getCurrentPrincipalThrowsWhenUnauthenticated() {
            // Arrange
            TenantContext.clear();

            // Act
            Throwable thrown = catchThrowable(TenantContext::getCurrentPrincipal);

            // Assert
            assertThat(thrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies that cross-tenant storeId access by ADMIN_NEGOCIO is rejected.
         */
        @Test
        void requireStoreIdRejectsCrossTenantAccess() {
            // Arrange
            UUID ownStore = UUID.randomUUID();
            UUID otherStore = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", ownStore, null, "admin@store.pe"));

            // Act
            Throwable storeIdThrown = catchThrowable(() -> TenantContext.requireStoreId(otherStore));
            Throwable ownershipThrown = catchThrowable(() -> TenantContext.requireStoreOwnership(otherStore));

            // Assert
            assertThat(storeIdThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(ownershipThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies that cross-client access, missing store/client scopes, and disallowed roles are rejected.
         */
        @Test
        void requireClientAndRoleRejectUnauthorizedRequests() {
            // Arrange
            UUID ownClient = UUID.randomUUID();
            UUID otherClient = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();

            // Act
            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "CLIENTE", storeId, ownClient, "cli@store.pe"));
            Throwable roleThrown = catchThrowable(() -> TenantContext.requireRole("ADMIN_SISTEMA"));
            Throwable crossClientThrown = catchThrowable(() -> TenantContext.requireClientId(otherClient));

            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe"));
            Throwable sysNoStoreThrown = catchThrowable(() -> TenantContext.requireStoreId(null));

            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, null, "admin@store.pe"));
            Throwable adminNoClientThrown = catchThrowable(() -> TenantContext.requireClientId(null));

            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", null, null, "unbound@store.pe"));
            Throwable unboundStoreThrown = catchThrowable(() -> TenantContext.requireStoreId(null));

            // Assert
            assertThat(roleThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(crossClientThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(sysNoStoreThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(adminNoClientThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(unboundStoreThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies that blank role or email throws IllegalArgumentException on AuthenticatedPrincipal construction.
         */
        @Test
        void authenticatedPrincipalRejectsBlankRoleOrEmail() {
            // Arrange
            UUID userId = UUID.randomUUID();

            // Act
            Throwable blankRoleThrown = catchThrowable(
                    () -> new AuthenticatedPrincipal(userId, "  ", null, null, "user@credi.pe"));
            Throwable blankEmailThrown = catchThrowable(
                    () -> new AuthenticatedPrincipal(userId, "CLIENTE", null, null, "  "));

            // Assert
            assertThat(blankRoleThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(blankEmailThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral-path tests for clearing, null principal binding, and SecurityContext fallback.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that clear and null binding remove the thread-local principal.
         */
        @Test
        void clearAndNullBindingRemoveBoundPrincipal() {
            // Arrange
            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe"));

            // Act
            TenantContext.setCurrentPrincipal(null);
            boolean emptyAfterNull = TenantContext.findCurrentPrincipal().isEmpty();
            TenantContext.setCurrentPrincipal(new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe"));
            TenantContext.clear();

            // Assert
            assertThat(emptyAfterNull).isTrue();
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
        }

        /**
         * Verifies that findCurrentPrincipal falls back to Spring SecurityContextHolder when thread-local is empty.
         */
        @Test
        void findCurrentPrincipalFallsBackToSecurityContext() {
            // Arrange
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", UUID.randomUUID(), null, "admin@store.pe");
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(
                            principal, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN_NEGOCIO"))));

            // Act
            var found = TenantContext.findCurrentPrincipal();

            // Assert
            assertThat(found).contains(principal);
        }
    }
}
