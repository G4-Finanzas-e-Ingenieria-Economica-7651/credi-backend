package com.credi.audit;

import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service responsible for recording sanitized audit trail entries.
 *
 * <p>Guarantees deterministic timestamps via {@link Clock} and strips credentials,
 * tokens, and password hashes from JSON metadata before persistence.</p>
 */
@Service
public class AuditLogService {

    private static final Set<String> SENSITIVE_KEY_FRAGMENTS = Set.of(
            "password",
            "pass",
            "clave",
            "secret",
            "token",
            "jwt",
            "hash",
            "authorization",
            "credential",
            "apikey");

    private static final String REDACTED = "[REDACTED]";
    private static final int MAX_STRING_LEN = 60;

    private final AuditoriaRepository auditoriaRepository;
    private final Clock clock;

    /**
     * Constructs the audit log service with repository and clock dependencies.
     *
     * @param auditoriaRepository repository for persisting audit records
     * @param clock deterministic application clock
     */
    public AuditLogService(AuditoriaRepository auditoriaRepository, Clock clock) {
        this.auditoriaRepository = Objects.requireNonNull(auditoriaRepository, "AuditoriaRepository must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Persists an audit trail entry for the explicit actor and store scope.
     *
     * @param userId actor user identifier, or {@code null} when unauthenticated
     * @param storeId tenant store identifier, or {@code null} for system-level events
     * @param action action verb (truncated to 60 characters if necessary)
     * @param entity entity classification (truncated to 60 characters if necessary)
     * @param recordId optional primary key of the affected record
     * @param details optional key-value metadata sanitized against secret leakage
     * @return persisted {@link Auditoria} entity
     */
    @Transactional
    public Auditoria log(
            UUID userId,
            UUID storeId,
            String action,
            String entity,
            UUID recordId,
            Map<String, Object> details) {
        String normalizedAction = normalizeRequiredCode(action, "action");
        String normalizedEntity = normalizeRequiredCode(entity, "entity");
        Map<String, Object> sanitized = sanitizeMap(details);
        Auditoria entry = new Auditoria(
                userId,
                storeId,
                LocalDateTime.now(clock),
                normalizedAction,
                normalizedEntity,
                recordId,
                sanitized);
        return auditoriaRepository.save(entry);
    }

    /**
     * Persists an audit trail entry inferring actor and store from {@link TenantContext}.
     *
     * @param action action verb
     * @param entity entity classification
     * @param recordId optional affected record identifier
     * @param details optional key-value metadata sanitized against secret leakage
     * @return persisted {@link Auditoria} entity
     */
    @Transactional
    public Auditoria logCurrent(
            String action,
            String entity,
            UUID recordId,
            Map<String, Object> details) {
        AuthenticatedPrincipal principal = TenantContext.findCurrentPrincipal().orElse(null);
        UUID userId = principal != null ? principal.userId() : null;
        UUID storeId = principal != null ? principal.storeId() : null;
        return log(userId, storeId, action, entity, recordId, details);
    }

    private String normalizeRequiredCode(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Audit " + field + " must not be blank.");
        }
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        return trimmed.length() > MAX_STRING_LEN ? trimmed.substring(0, MAX_STRING_LEN) : trimmed;
    }

    private Map<String, Object> sanitizeMap(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }
            if (isSensitiveKey(key)) {
                clean.put(key, REDACTED);
            } else {
                clean.put(key, sanitizeValue(entry.getValue()));
            }
        }
        return clean;
    }

    private Object sanitizeValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> nestedMap) {
            Map<String, Object> typed = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : nestedMap.entrySet()) {
                if (entry.getKey() != null) {
                    typed.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            return sanitizeMap(typed);
        }
        if (value instanceof List<?> nestedList) {
            List<Object> cleanList = new ArrayList<>(nestedList.size());
            for (Object item : nestedList) {
                cleanList.add(sanitizeValue(item));
            }
            return cleanList;
        }
        if (value instanceof UUID || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        return String.valueOf(value);
    }

    private boolean isSensitiveKey(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return SENSITIVE_KEY_FRAGMENTS.stream().anyMatch(lower::contains);
    }
}
