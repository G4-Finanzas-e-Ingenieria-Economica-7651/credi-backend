package com.credi.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.credi.credit.application.ClientExposureCache;
import com.credi.demo.application.DemoCheckpointService.CheckpointInfo;
import com.credi.demo.application.DemoCheckpointService.RestoreResult;
import com.credi.demo.application.TableOrdering.ForeignKeyEdge;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.DomainException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Unit tests for {@link DemoCheckpointService} verifying the generated SQL, ordering, cleanup
 * of in-memory state and validation of restore point names.
 */
class DemoCheckpointServiceTest {

    private static final String BASELINE = "{\"version\":1,\"tables\":{},\"sequences\":{}}";

    private JdbcTemplate jdbc;
    private ClientExposureCache cache;
    private LoginRateLimiter limiter;
    private DemoCheckpointService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        cache = mock(ClientExposureCache.class);
        limiter = mock(LoginRateLimiter.class);
        Clock clock = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneId.of("America/Lima"));
        service = new DemoCheckpointService(
                jdbc, mock(PlatformTransactionManager.class), cache, limiter, clock, () -> BASELINE);
        doReturn(List.of("cliente", "compra", "demo_punto_control", "flyway_schema_history", "pago", "tienda",
                "usuario")).when(jdbc).queryForList(contains("relkind = 'r'"), eq(String.class));
        doReturn(List.of("compra_ticket_seq"))
                .when(jdbc).queryForList(contains("relkind = 'S'"), eq(String.class));
        doReturn(List.of(new ForeignKeyEdge("cliente", "tienda")))
                .when(jdbc).query(startsWith("SELECT child.relname"), any(RowMapper.class));
    }

    /**
     * Positive-path tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies a step restore locks, truncates managed tables, re-inserts parents first, removes later
         * step points, audits, resets sequences last and clears in-memory state.
         */
        @Test
        void restoresStepCheckpointParentsFirstAndClearsState() {
            // Arrange
            doReturn(List.of(3)).when(jdbc).query(startsWith("SELECT paso"), any(RowMapper.class), eq("paso-3"));
            doReturn(List.of(Map.of("name", "compra_ticket_seq", "last_value", 9106L, "is_called", false)))
                    .when(jdbc).queryForList(startsWith("SELECT s.key"), eq("paso-3"));
            doReturn(List.of("paso-5", "paso-4"))
                    .when(jdbc).queryForList(startsWith("DELETE FROM demo_punto_control WHERE paso >"),
                            eq(String.class), eq(3));

            // Act
            RestoreResult result = service.restoreCheckpoint("Paso-3");

            // Assert
            InOrder order = inOrder(jdbc);
            order.verify(jdbc).execute(startsWith("SET LOCAL lock_timeout"));
            order.verify(jdbc).queryForList(startsWith("SELECT pg_advisory_xact_lock"), any(Long.class));
            order.verify(jdbc).execute(
                    "TRUNCATE TABLE \"cliente\", \"compra\", \"pago\", \"tienda\", \"usuario\"");
            order.verify(jdbc).update(startsWith("INSERT INTO \"tienda\""), eq("tienda"), eq("paso-3"));
            order.verify(jdbc).update(startsWith("INSERT INTO \"cliente\""), eq("cliente"), eq("paso-3"));
            order.verify(jdbc).queryForList(startsWith("DELETE FROM demo_punto_control WHERE paso >"),
                    eq(String.class), eq(3));
            order.verify(jdbc).update(startsWith("INSERT INTO auditoria"), any(UUID.class),
                    eq(LocalDateTime.parse("2026-11-10T10:00:00")), eq("paso-3"), eq(2));
            order.verify(jdbc).queryForObject(startsWith("SELECT setval"), eq(Long.class),
                    eq("\"compra_ticket_seq\""), eq(9106L), eq(false));
            verify(jdbc, never()).update(startsWith("INSERT INTO \"flyway_schema_history\""),
                    anyString(), anyString());
            verify(cache, times(2)).clear();
            verify(limiter).reset();
            assertThat(result.restored()).isEqualTo("paso-3");
            assertThat(result.removedCheckpoints()).containsExactly("paso-4", "paso-5");
        }

        /**
         * Verifies reset stores the shipped baseline as the seed point and deletes every step point.
         */
        @Test
        void resetToSeedUpsertsBaselineAndRemovesAllStepPoints() {
            // Arrange
            doReturn(Arrays.asList((Integer) null))
                    .when(jdbc).query(startsWith("SELECT paso"), any(RowMapper.class), eq("semilla"));
            doReturn(List.of("paso-1", "paso-2"))
                    .when(jdbc).queryForList(startsWith("DELETE FROM demo_punto_control WHERE paso IS NOT NULL"),
                            eq(String.class));

            // Act
            RestoreResult result = service.resetToSeed();

            // Assert
            verify(jdbc).update(startsWith("INSERT INTO demo_punto_control (nombre, paso, creado_en, datos) VALUES"),
                    eq("semilla"), eq(BASELINE));
            assertThat(result.restored()).isEqualTo(DemoCheckpointService.SEED_CHECKPOINT);
            assertThat(result.removedCheckpoints()).containsExactly("paso-1", "paso-2");
        }

        /**
         * Verifies restoring the seed by name reloads the shipped baseline instead of a stale stored copy.
         */
        @Test
        void restoringSeedByNameReloadsBaseline() {
            // Arrange
            doReturn(Arrays.asList((Integer) null))
                    .when(jdbc).query(startsWith("SELECT paso"), any(RowMapper.class), eq("semilla"));

            // Act
            RestoreResult result = service.restoreCheckpoint("Semilla");

            // Assert
            verify(jdbc).update(startsWith("INSERT INTO demo_punto_control (nombre, paso, creado_en, datos) VALUES"),
                    eq("semilla"), eq(BASELINE));
            assertThat(result.restored()).isEqualTo(DemoCheckpointService.SEED_CHECKPOINT);
        }

        /**
         * Verifies the saved payload covers business tables and sequences but never the excluded tables.
         */
        @Test
        void savesPayloadFromManagedTablesOnly() {
            // Arrange
            doReturn(new CheckpointInfo("paso-2", 2, OffsetDateTime.parse("2026-12-02T10:00:00Z")))
                    .when(jdbc).queryForObject(startsWith("INSERT INTO demo_punto_control"), any(RowMapper.class),
                            eq("paso-2"), eq(2));
            ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);

            // Act
            CheckpointInfo info = service.saveCheckpoint("paso-2", 2);

            // Assert
            verify(jdbc).execute(startsWith("SET LOCAL lock_timeout"));
            verify(jdbc).queryForObject(sql.capture(), any(RowMapper.class), eq("paso-2"), eq(2));
            assertThat(sql.getValue())
                    .contains("FROM \"cliente\" x")
                    .contains("FROM \"tienda\" x")
                    .contains("'compra_ticket_seq'")
                    .doesNotContain("flyway_schema_history")
                    .doesNotContain("FROM \"demo_punto_control\" x")
                    .contains("ON CONFLICT (nombre)")
                    .contains("RETURNING nombre, paso, creado_en");
            assertThat(info.step()).isEqualTo(2);
        }
    }

    /**
     * Error-path tests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies restoring an unknown point fails before touching any table.
         */
        @Test
        void unknownCheckpointFailsWithoutTruncating() {
            // Arrange
            doReturn(List.of()).when(jdbc).query(startsWith("SELECT paso"), any(RowMapper.class), eq("paso-9"));

            // Act
            Throwable thrown = catchThrowable(() -> service.restoreCheckpoint("paso-9"));

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(((DomainException) thrown).getErrorCode()).isEqualTo("DEMO_CHECKPOINT_NOT_FOUND");
            verify(jdbc, never()).execute(startsWith("TRUNCATE"));
            verify(limiter, never()).reset();
        }

        /**
         * Verifies reserved names, malformed names and out-of-range steps are rejected.
         */
        @Test
        void rejectsReservedOrInvalidNamesAndSteps() {
            // Act
            Throwable reserved = catchThrowable(() -> service.saveCheckpoint("semilla", null));
            Throwable malformed = catchThrowable(() -> service.saveCheckpoint("Paso 1!", 1));
            Throwable negative = catchThrowable(() -> service.saveCheckpoint("paso-1", -1));

            // Assert
            assertThat(((DomainException) reserved).getErrorCode()).isEqualTo("DEMO_CHECKPOINT_RESERVED");
            assertThat(((DomainException) malformed).getErrorCode()).isEqualTo("DEMO_CHECKPOINT_NAME_INVALID");
            assertThat(negative).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(((DomainException) negative).getErrorCode()).isEqualTo("DEMO_STEP_INVALID");
        }

        /**
         * Verifies unsafe identifiers coming from the catalog abort the operation.
         */
        @Test
        void rejectsUnsafeCatalogIdentifiers() {
            // Arrange
            doReturn(List.of("cliente; DROP TABLE pago"))
                    .when(jdbc).queryForList(contains("relkind = 'r'"), eq(String.class));

            // Act
            Throwable thrown = catchThrowable(() -> service.exportSnapshot());

            // Assert
            assertThat(thrown).isInstanceOf(IllegalStateException.class);
        }
    }
}
