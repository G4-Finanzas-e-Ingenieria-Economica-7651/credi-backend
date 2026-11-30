package com.credi.audit.interfaces.rest;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Audit trail entry DTO exposed on {@code GET /api/admin/audit}.
 *
 * @param id audit entry UUID
 * @param userId actor user UUID or {@code null}
 * @param userEmail actor username or email resolved from {@code usuario}, or {@code null}
 * @param storeId affiliated store UUID or {@code null}
 * @param storeName commercial name of the affiliated store or {@code null}
 * @param timestamp Lima timestamp when the action was recorded
 * @param action normalized audit action verb
 * @param entity domain entity classification
 * @param recordId affected entity UUID or {@code null}
 * @param detail sanitized JSON metadata map or {@code null}
 */
public record AuditLogEntryResponse(
        UUID id,
        UUID userId,
        String userEmail,
        UUID storeId,
        String storeName,
        LocalDateTime timestamp,
        String action,
        String entity,
        UUID recordId,
        Map<String, Object> detail) {
}
