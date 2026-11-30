package com.credi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link AuditLogService} and {@link Auditoria} covering clock anchoring,
 * recursive secret redaction, truncation, and tenant context attribution.
 */
@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AuditoriaRepository auditoriaRepository;

    private AuditLogService service;

    @BeforeEach
    void setUp() {
        service = new AuditLogService(auditoriaRepository, FIXED_CLOCK);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for log creation, secret redaction, and context attribution.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies logCurrent attaches active TenantContext user/store and redacts nested secrets.
         */
        @Test
        @SuppressWarnings("unchecked")
        void logCurrentRedactsSensitiveKeysAndPersistsAuditoria() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID recordId = UUID.randomUUID();
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe"));
            when(auditoriaRepository.save(any(Auditoria.class))).thenAnswer(inv -> inv.getArgument(0));

            Map<String, Object> nested = new LinkedHashMap<>();
            nested.put("jwtToken", "eyJ...");
            nested.put("safeFlag", true);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("password", "Secret123!");
            details.put("apiKey", "key-xyz");
            details.put("amount", new BigDecimal("142.85"));
            details.put("nested", nested);
            details.put("items", List.of(Map.of("secretValue", "hidden", "ticket", "REC-8840"), 42));

            // Act
            Auditoria saved = service.logCurrent("  registrar_pago  ", "pago", recordId, details);

            // Assert
            assertThat(saved.getIdAuditoria()).isNull();
            assertThat(saved.getUserId()).isEqualTo(userId);
            assertThat(saved.getStoreId()).isEqualTo(storeId);
            assertThat(saved.getFechaHora()).isEqualTo(LocalDateTime.of(2026, 11, 10, 15, 0));
            assertThat(saved.getAccion()).isEqualTo("REGISTRAR_PAGO");
            assertThat(saved.getEntidad()).isEqualTo("PAGO");
            assertThat(saved.getIdRegistro()).isEqualTo(recordId);
            assertThat(saved.getDetalleJson()).containsEntry("password", "[REDACTED]");
            assertThat(saved.getDetalleJson()).containsEntry("apiKey", "[REDACTED]");
            assertThat(saved.getDetalleJson()).containsEntry("amount", new BigDecimal("142.85"));
            Map<String, Object> sanitizedNested = (Map<String, Object>) saved.getDetalleJson().get("nested");
            assertThat(sanitizedNested).containsEntry("jwtToken", "[REDACTED]");
            assertThat(sanitizedNested).containsEntry("safeFlag", true);
        }
    }

    /**
     * Error-path tests for blank action/entity codes and null dependencies.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies blank or null action/entity values and null constructor arguments are rejected.
         */
        @Test
        void logRejectsBlankActionOrEntityAndNullDependencies() {
            // Arrange
            UUID id = UUID.randomUUID();

            // Act
            Throwable blankActionThrown = catchThrowable(() -> service.log(id, id, "   ", "PAGO", id, null));
            Throwable nullEntityThrown = catchThrowable(() -> service.log(id, id, "LOGIN", null, id, null));
            Throwable nullRepoThrown = catchThrowable(() -> new AuditLogService(null, FIXED_CLOCK));

            // Assert
            assertThat(blankActionThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(nullEntityThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(nullRepoThrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests for unauthenticated logging, truncation, empty details, and JPA constructor.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies unauthenticated logCurrent, >60-char action truncation, null details, and JPA constructor.
         */
        @Test
        void logCurrentHandlesUnauthenticatedNullDetailsTruncationAndJpaConstructor() {
            // Arrange
            when(auditoriaRepository.save(any(Auditoria.class))).thenAnswer(inv -> inv.getArgument(0));
            String longAction = "A".repeat(80);
            Map<String, Object> withNullValue = new LinkedHashMap<>();
            withNullValue.put(null, "ignored");
            withNullValue.put("note", null);

            // Act
            Auditoria emptyDetailsEntry = service.logCurrent(longAction, "ENTIDAD", null, Map.of());
            Auditoria nullValueEntry = service.log(null, null, "CHECK", "USER", null, withNullValue);
            Auditoria jpaEntity = new Auditoria();

            // Assert
            assertThat(emptyDetailsEntry.getUserId()).isNull();
            assertThat(emptyDetailsEntry.getStoreId()).isNull();
            assertThat(emptyDetailsEntry.getAccion()).hasSize(60);
            assertThat(emptyDetailsEntry.getDetalleJson()).isNull();
            assertThat(nullValueEntry.getDetalleJson()).hasSize(1).containsEntry("note", null);
            assertThat(jpaEntity.getAccion()).isNull();
        }
    }
}
