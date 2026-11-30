package com.credi.iam.application.dto;

import java.util.UUID;

/**
 * Unified authenticated user session payload returned by {@code POST /api/auth/login}
 * and {@code GET /api/auth/me}.
 *
 * @param token HS256 JWT bearer token (or empty string on {@code /me} refresh)
 * @param userId authenticated user UUID
 * @param role normalized platform role ({@code ADMIN_SISTEMA}, {@code ADMIN_NEGOCIO}, or {@code CLIENTE})
 * @param displayName user full display name
 * @param email login username or email address
 * @param storeId affiliated store UUID, or {@code null} for system administrators
 * @param storeName commercial name of the affiliated store, or {@code null}
 * @param clientId affiliated credit customer UUID, or {@code null} for non-client users
 * @param clientCode store-scoped customer code such as {@code CLI-001}, or {@code null}
 * @param mustChangePassword whether the user must rotate their password before accessing the portal
 */
public record AuthSessionResponse(
        String token,
        UUID userId,
        String role,
        String displayName,
        String email,
        UUID storeId,
        String storeName,
        UUID clientId,
        String clientCode,
        boolean mustChangePassword) {

    /**
     * Backward-compatible constructor defaulting {@code mustChangePassword} to {@code false}.
     *
     * @param token HS256 JWT bearer token
     * @param userId authenticated user UUID
     * @param role normalized platform role
     * @param displayName user full display name
     * @param email login username or email address
     * @param storeId affiliated store UUID
     * @param storeName commercial name of the affiliated store
     * @param clientId affiliated credit customer UUID
     * @param clientCode store-scoped customer code
     */
    public AuthSessionResponse(
            String token,
            UUID userId,
            String role,
            String displayName,
            String email,
            UUID storeId,
            String storeName,
            UUID clientId,
            String clientCode) {
        this(token, userId, role, displayName, email, storeId, storeName, clientId, clientCode, false);
    }
}
