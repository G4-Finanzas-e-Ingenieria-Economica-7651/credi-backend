package com.credi.shared.infrastructure.security;

import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Thread-scoped tenant and identity context enforcing strict store and client isolation.
 *
 * <p>Resolves the active {@link AuthenticatedPrincipal} from the explicit {@link ThreadLocal}
 * holder or Spring Security's {@link SecurityContextHolder} and validates multi-tenant
 * ownership before any store or client data is read or mutated.</p>
 */
public final class TenantContext {

    private static final ThreadLocal<AuthenticatedPrincipal> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    /**
     * Binds an authenticated principal to the current execution thread.
     *
     * @param principal authenticated user context
     */
    public static void setCurrentPrincipal(AuthenticatedPrincipal principal) {
        if (principal == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(principal);
        }
    }

    /**
     * Clears the thread-local principal binding at request completion.
     */
    public static void clear() {
        CURRENT.remove();
    }

    /**
     * Returns the current authenticated principal if present in thread-local or Spring Security context.
     *
     * @return optional authenticated principal
     */
    public static Optional<AuthenticatedPrincipal> findCurrentPrincipal() {
        AuthenticatedPrincipal local = CURRENT.get();
        if (local != null) {
            return Optional.of(local);
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof AuthenticatedPrincipal p) {
            return Optional.of(p);
        }
        return Optional.empty();
    }

    /**
     * Returns the current authenticated principal or fails with an authorization exception.
     *
     * @return non-null authenticated principal
     * @throws UnauthorizedTenantAccessException if no authenticated principal exists
     */
    public static AuthenticatedPrincipal getCurrentPrincipal() {
        return findCurrentPrincipal()
                .orElseThrow(() -> new UnauthorizedTenantAccessException(
                        "UNAUTHENTICATED", "No authenticated principal is bound to the current request."));
    }

    /**
     * Verifies that the current principal holds one of the allowed platform roles.
     *
     * @param allowedRoles permitted role identifiers
     * @return authenticated principal satisfying the role constraint
     * @throws UnauthorizedTenantAccessException if the principal lacks any of the allowed roles
     */
    public static AuthenticatedPrincipal requireRole(String... allowedRoles) {
        AuthenticatedPrincipal principal = getCurrentPrincipal();
        boolean matches = Arrays.stream(allowedRoles).anyMatch(r -> r.equals(principal.role()));
        if (!matches) {
            throw new UnauthorizedTenantAccessException(
                    "FORBIDDEN_ROLE",
                    "Role " + principal.role() + " is not authorized for this operation.");
        }
        return principal;
    }

    /**
     * Resolves and strictly enforces the store tenant scope for the current principal.
     *
     * <p>For {@code ADMIN_NEGOCIO} and {@code CLIENTE}, the effective store is always locked to the
     * principal's {@code storeId}; supplying a mismatched {@code requestedStoreId} raises
     * {@link UnauthorizedTenantAccessException}.</p>
     *
     * @param requestedStoreId optional store identifier supplied by caller or route
     * @return verified store UUID belonging to the authenticated scope
     * @throws UnauthorizedTenantAccessException if cross-tenant access is attempted or storeId is absent
     */
    public static UUID requireStoreId(UUID requestedStoreId) {
        AuthenticatedPrincipal principal = getCurrentPrincipal();
        if (principal.isSystemAdmin()) {
            if (requestedStoreId == null) {
                throw new UnauthorizedTenantAccessException(
                        "STORE_SCOPE_REQUIRED", "Store identifier is required for this operation.");
            }
            return requestedStoreId;
        }
        UUID ownStoreId = principal.storeId();
        if (ownStoreId == null) {
            throw new UnauthorizedTenantAccessException(
                    "MISSING_STORE_SCOPE", "Authenticated account is not bound to any store.");
        }
        if (requestedStoreId != null && !ownStoreId.equals(requestedStoreId)) {
            throw new UnauthorizedTenantAccessException(
                    "CROSS_TENANT_STORE_ACCESS", "Access to another store's records is forbidden.");
        }
        return ownStoreId;
    }

    /**
     * Resolves and strictly enforces the client scope for the current principal.
     *
     * <p>When the authenticated user is a {@code CLIENTE}, only their own {@code clientId}
     * is permitted. Store administrators must supply a target client identifier.</p>
     *
     * @param requestedClientId optional client identifier from path or request
     * @return verified client UUID
     * @throws UnauthorizedTenantAccessException if a client attempts to access another client's data
     */
    public static UUID requireClientId(UUID requestedClientId) {
        AuthenticatedPrincipal principal = getCurrentPrincipal();
        if (principal.isClient()) {
            UUID ownClientId = principal.clientId();
            if (ownClientId == null) {
                throw new UnauthorizedTenantAccessException(
                        "MISSING_CLIENT_SCOPE", "Authenticated client account has no linked client profile.");
            }
            if (requestedClientId != null && !ownClientId.equals(requestedClientId)) {
                throw new UnauthorizedTenantAccessException(
                        "CROSS_CLIENT_ACCESS", "Access to another client's credit account is forbidden.");
            }
            return ownClientId;
        }
        if (requestedClientId == null) {
            throw new UnauthorizedTenantAccessException(
                    "CLIENT_SCOPE_REQUIRED", "Client identifier is required for this operation.");
        }
        return requestedClientId;
    }

    /**
     * Validates that a target resource owned by {@code resourceStoreId} belongs to the active tenant.
     *
     * @param resourceStoreId store UUID owning the target entity
     * @throws UnauthorizedTenantAccessException if the resource belongs to a different store
     */
    public static void requireStoreOwnership(UUID resourceStoreId) {
        AuthenticatedPrincipal principal = getCurrentPrincipal();
        if (principal.isSystemAdmin()) {
            return;
        }
        if (resourceStoreId == null || !resourceStoreId.equals(principal.storeId())) {
            throw new UnauthorizedTenantAccessException(
                    "CROSS_TENANT_RESOURCE", "Resource does not belong to the authenticated store.");
        }
    }
}
