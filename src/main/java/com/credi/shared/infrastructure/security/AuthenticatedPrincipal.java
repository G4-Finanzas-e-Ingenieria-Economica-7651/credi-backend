package com.credi.shared.infrastructure.security;

import java.util.Objects;
import java.util.UUID;

/**
 * Authenticated user identity extracted from a validated JWT token and bound to the request.
 *
 * @param userId unique identifier of the authenticated user
 * @param role assigned platform role ({@code ADMIN_SISTEMA}, {@code ADMIN_NEGOCIO}, or {@code CLIENTE})
 * @param storeId affiliated store identifier, or {@code null} for system administrators
 * @param clientId affiliated client identifier, or {@code null} for non-client users
 * @param email login username or email address of the user
 */
public record AuthenticatedPrincipal(
        UUID userId,
        String role,
        UUID storeId,
        UUID clientId,
        String email) {

    /**
     * Validates mandatory identity fields on construction.
     *
     * @param userId user UUID
     * @param role role code
     * @param storeId optional store UUID
     * @param clientId optional client UUID
     * @param email user login identifier
     */
    public AuthenticatedPrincipal {
        Objects.requireNonNull(userId, "Authenticated userId must not be null.");
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Authenticated role must not be blank.");
        }
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Authenticated email/username must not be blank.");
        }
    }

    /**
     * Indicates whether the authenticated user is a global system administrator.
     *
     * @return {@code true} if role equals {@code ADMIN_SISTEMA}
     */
    public boolean isSystemAdmin() {
        return "ADMIN_SISTEMA".equals(role);
    }

    /**
     * Indicates whether the authenticated user is a store administrator or clerk.
     *
     * @return {@code true} if role equals {@code ADMIN_NEGOCIO}
     */
    public boolean isStoreAdmin() {
        return "ADMIN_NEGOCIO".equals(role);
    }

    /**
     * Indicates whether the authenticated user is a credit customer.
     *
     * @return {@code true} if role equals {@code CLIENTE}
     */
    public boolean isClient() {
        return "CLIENTE".equals(role);
    }
}
