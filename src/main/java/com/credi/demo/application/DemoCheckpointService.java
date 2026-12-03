package com.credi.demo.application;

import com.credi.credit.application.ClientExposureCache;
import com.credi.demo.application.TableOrdering.ForeignKeyEdge;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Captures and restores whole-database restore points for the presenter console.
 *
 * <p>A restore point is a JSONB document holding every business table (as {@code to_jsonb} rows)
 * and every sequence position. The document is built and consumed entirely inside PostgreSQL, so
 * numeric values never lose precision. Restoring truncates all business tables in one statement,
 * re-inserts rows parents-first and finally resets the sequences, all in a single transaction
 * serialized with an advisory lock.</p>
 */
@Service
public class DemoCheckpointService {

    /** Reserved restore point holding the original seed data shipped with the application. */
    public static final String SEED_CHECKPOINT = "semilla";

    static final String BASELINE_RESOURCE = "demo/baseline-seed.json";
    static final String EXPO_BASELINE_RESOURCE = "demo/baseline-expo.json";
    static final Set<String> EXCLUDED_TABLES = Set.of("flyway_schema_history", "demo_punto_control");
    static final Set<String> REQUIRED_TABLES = Set.of("cliente", "compra", "pago", "usuario");

    private static final long ADVISORY_LOCK_KEY = 0x4352454449444D4FL;
    private static final String LOCK_TIMEOUT = "SET LOCAL lock_timeout = '15s'";
    private static final int MAX_PAIRS_PER_CALL = 40;
    private static final int MAX_STEP = 1000;
    private static final Pattern IDENTIFIER = Pattern.compile("^[a-z_][a-z0-9_]{0,62}$");
    private static final Pattern CHECKPOINT_NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{0,59}$");
    private static final String NOT_EXTENSION_MEMBER =
            "NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass "
                    + "AND d.objid = c.oid AND d.deptype = 'e')";
    private static final RowMapper<CheckpointInfo> CHECKPOINT_MAPPER = (rs, rowNum) -> new CheckpointInfo(
            rs.getString("nombre"),
            (Integer) rs.getObject("paso"),
            rs.getObject("creado_en", OffsetDateTime.class));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;
    private final ClientExposureCache clientExposureCache;
    private final LoginRateLimiter loginRateLimiter;
    private final Clock clock;
    private final Supplier<String> baselineLoader;

    /**
     * Constructs the service loading the seed baseline from the classpath.
     *
     * @param jdbc JDBC template bound to the application datasource
     * @param transactionManager application transaction manager
     * @param clientExposureCache exposure cache cleared after each restore
     * @param loginRateLimiter limiter reset after each restore
     * @param clock business clock used to timestamp the audit entry
     * @param baseline baseline name: {@code seed} (default) or {@code expo}
     * @throws IllegalArgumentException if {@code baseline} is not a known baseline name
     */
    @Autowired
    public DemoCheckpointService(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            ClientExposureCache clientExposureCache,
            LoginRateLimiter loginRateLimiter,
            Clock clock,
            @Value("${credi.demo.baseline:seed}") String baseline) {
        this(jdbc, transactionManager, clientExposureCache, loginRateLimiter, clock,
                baselineLoader(baseline, clock));
    }

    /**
     * Constructs the service with an explicit baseline loader (used by tests).
     *
     * @param jdbc JDBC template bound to the application datasource
     * @param transactionManager application transaction manager
     * @param clientExposureCache exposure cache cleared after each restore
     * @param loginRateLimiter limiter reset after each restore
     * @param clock business clock used to timestamp the audit entry
     * @param baselineLoader supplier of the seed restore point JSON
     */
    public DemoCheckpointService(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            ClientExposureCache clientExposureCache,
            LoginRateLimiter loginRateLimiter,
            Clock clock,
            Supplier<String> baselineLoader) {
        this.jdbc = Objects.requireNonNull(jdbc, "JdbcTemplate must not be null.");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "PlatformTransactionManager must not be null."));
        this.clientExposureCache = Objects.requireNonNull(clientExposureCache, "ClientExposureCache must not be null.");
        this.loginRateLimiter = Objects.requireNonNull(loginRateLimiter, "LoginRateLimiter must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
        this.baselineLoader = Objects.requireNonNull(baselineLoader, "Baseline loader must not be null.");
    }

    /**
     * Saved restore point metadata.
     *
     * @param name restore point name
     * @param step script step that created it, or {@code null} for named points
     * @param createdAt creation timestamp (database wall clock)
     */
    public record CheckpointInfo(String name, Integer step, OffsetDateTime createdAt) {
    }

    /**
     * Outcome of a restore.
     *
     * @param restored restored point name
     * @param removedCheckpoints later step points deleted because they no longer apply
     */
    public record RestoreResult(String restored, List<String> removedCheckpoints) {
    }

    /**
     * Row counts used by the console to confirm the current state at a glance.
     *
     * @param clients number of clients
     * @param purchases number of purchases
     * @param payments number of payments
     */
    public record DemoCounts(long clients, long purchases, long payments) {
    }

    /**
     * Exports the current database state as restore point JSON.
     *
     * @return JSON document with {@code tables} and {@code sequences}
     */
    public String exportSnapshot() {
        return jdbc.queryForObject("SELECT (" + payloadExpression() + ")::text", String.class);
    }

    /**
     * Saves (or overwrites) a restore point with the current database state.
     *
     * @param name restore point name ({@code [a-z0-9-]}, max 60)
     * @param step script step, or {@code null}
     * @return saved restore point metadata
     * @throws BusinessRuleViolationException if the name is reserved or invalid, or the step is out of range
     */
    public CheckpointInfo saveCheckpoint(String name, Integer step) {
        String checkpoint = requireValidName(name);
        if (SEED_CHECKPOINT.equals(checkpoint)) {
            throw new BusinessRuleViolationException(
                    "DEMO_CHECKPOINT_RESERVED", "El punto 'semilla' es reservado y no se puede sobrescribir.");
        }
        if (step != null && (step < 0 || step > MAX_STEP)) {
            throw new BusinessRuleViolationException("DEMO_STEP_INVALID", "Número de paso fuera de rango.");
        }
        return transactionTemplate.execute(status -> {
            lockForDemo();
            return jdbc.queryForObject("INSERT INTO demo_punto_control (nombre, paso, creado_en, datos) "
                    + "SELECT ?::varchar, ?::integer, now(), " + payloadExpression() + " "
                    + "ON CONFLICT (nombre) DO UPDATE SET paso = EXCLUDED.paso, "
                    + "creado_en = EXCLUDED.creado_en, datos = EXCLUDED.datos "
                    + "RETURNING nombre, paso, creado_en", CHECKPOINT_MAPPER, checkpoint, step);
        });
    }

    /**
     * Restores a saved restore point and deletes the step points created after it. Restoring
     * {@value #SEED_CHECKPOINT} always reloads the seed shipped with the application.
     *
     * @param name restore point name
     * @return restore outcome
     */
    public RestoreResult restoreCheckpoint(String name) {
        String checkpoint = requireValidName(name);
        if (SEED_CHECKPOINT.equals(checkpoint)) {
            return resetToSeed();
        }
        return restore(checkpoint, null);
    }

    /**
     * Restores the original seed data shipped with the application and deletes every step point.
     *
     * @return restore outcome
     */
    public RestoreResult resetToSeed() {
        return restore(SEED_CHECKPOINT, baselineLoader.get());
    }

    /**
     * Lists saved restore points, step points first.
     *
     * @return restore points ordered by step then name
     */
    public List<CheckpointInfo> listCheckpoints() {
        return jdbc.query(
                "SELECT nombre, paso, creado_en FROM demo_punto_control ORDER BY paso NULLS LAST, nombre",
                CHECKPOINT_MAPPER);
    }

    /**
     * Counts clients, purchases and payments.
     *
     * @return current counts
     */
    public DemoCounts counts() {
        return jdbc.queryForObject(
                "SELECT (SELECT count(*) FROM cliente) AS clients, (SELECT count(*) FROM compra) AS purchases, "
                        + "(SELECT count(*) FROM pago) AS payments",
                (rs, rowNum) -> new DemoCounts(rs.getLong("clients"), rs.getLong("purchases"), rs.getLong("payments")));
    }

    private RestoreResult restore(String checkpoint, String seedPayload) {
        clientExposureCache.clear();
        List<String> removed = transactionTemplate.execute(status -> {
            lockForDemo();
            if (seedPayload != null) {
                jdbc.update("INSERT INTO demo_punto_control (nombre, paso, creado_en, datos) "
                        + "VALUES (?::varchar, NULL, now(), ?::jsonb) "
                        + "ON CONFLICT (nombre) DO UPDATE SET paso = NULL, creado_en = EXCLUDED.creado_en, "
                        + "datos = EXCLUDED.datos", checkpoint, seedPayload);
            }
            List<Integer> steps = jdbc.query(
                    "SELECT paso FROM demo_punto_control WHERE nombre = ?",
                    (rs, rowNum) -> (Integer) rs.getObject("paso"),
                    checkpoint);
            if (steps.isEmpty()) {
                throw new ResourceNotFoundException(
                        "DEMO_CHECKPOINT_NOT_FOUND", "No existe el punto de restauración '" + checkpoint + "'.");
            }
            Integer step = steps.get(0);
            restoreTables(checkpoint);
            List<String> deleted = step == null
                    ? jdbc.queryForList(
                            "DELETE FROM demo_punto_control WHERE paso IS NOT NULL RETURNING nombre", String.class)
                    : jdbc.queryForList(
                            "DELETE FROM demo_punto_control WHERE paso > ? RETURNING nombre", String.class, step);
            List<String> sorted = deleted.stream().sorted().toList();
            jdbc.update("INSERT INTO auditoria (id_auditoria, id_usuario, id_tienda, fecha_hora, accion, entidad, "
                            + "id_registro, detalle_json) VALUES (?, NULL, NULL, ?, 'DEMO_RESTORE', 'DEMO', NULL, "
                            + "jsonb_build_object('puntoControl', ?::text, 'puntosEliminados', ?::integer))",
                    UUID.randomUUID(), LocalDateTime.now(clock), checkpoint, sorted.size());
            // setval is not transactional: it runs last so a failure above leaves sequences untouched.
            restoreSequences(checkpoint);
            return sorted;
        });
        clientExposureCache.clear();
        loginRateLimiter.reset();
        return new RestoreResult(checkpoint, removed == null ? List.of() : removed);
    }

    private void lockForDemo() {
        jdbc.execute(LOCK_TIMEOUT);
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", ADVISORY_LOCK_KEY);
    }

    private void restoreTables(String checkpoint) {
        List<String> tables = managedTables();
        List<String> order = TableOrdering.parentsFirst(tables, foreignKeys());
        jdbc.execute("TRUNCATE TABLE " + tables.stream().map(DemoCheckpointService::quote)
                .collect(Collectors.joining(", ")));
        for (String table : order) {
            String quoted = quote(table);
            jdbc.update("INSERT INTO " + quoted + " SELECT * FROM jsonb_populate_recordset(NULL::" + quoted + ", "
                    + "(SELECT coalesce(datos->'tables'->?::text, '[]'::jsonb) "
                    + "FROM demo_punto_control WHERE nombre = ?))", table, checkpoint);
        }
    }

    private void restoreSequences(String checkpoint) {
        Set<String> existing = new HashSet<>(sequences());
        List<Map<String, Object>> saved = jdbc.queryForList(
                "SELECT s.key AS name, (s.value->>'last_value')::bigint AS last_value, "
                        + "coalesce((s.value->>'is_called')::boolean, true) AS is_called "
                        + "FROM demo_punto_control d, jsonb_each(d.datos->'sequences') s WHERE d.nombre = ?",
                checkpoint);
        for (Map<String, Object> row : saved) {
            String name = String.valueOf(row.get("name"));
            Object lastValue = row.get("last_value");
            if (!existing.contains(name) || lastValue == null) {
                continue;
            }
            jdbc.queryForObject("SELECT setval(?::regclass, ?, ?)", Long.class,
                    quote(name), ((Number) lastValue).longValue(), row.get("is_called"));
        }
    }

    private String payloadExpression() {
        String tablesJson = buildObject(managedTables(),
                table -> "(SELECT coalesce(jsonb_agg(to_jsonb(x)), '[]'::jsonb) FROM " + quote(table) + " x)");
        String sequencesJson = buildObject(sequences(),
                sequence -> "(SELECT jsonb_build_object('last_value', last_value, 'is_called', is_called) FROM "
                        + quote(sequence) + ")");
        return "jsonb_build_object('version', 1, 'tables', (" + tablesJson + "), 'sequences', ("
                + sequencesJson + "))";
    }

    List<String> managedTables() {
        List<String> tables = jdbc.queryForList(
                        "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                                + "WHERE n.nspname = current_schema() AND c.relkind = 'r' AND "
                                + NOT_EXTENSION_MEMBER + " ORDER BY c.relname",
                        String.class).stream()
                .filter(table -> !EXCLUDED_TABLES.contains(table))
                .map(DemoCheckpointService::requireIdentifier)
                .toList();
        if (!tables.containsAll(REQUIRED_TABLES)) {
            throw new IllegalStateException("Credi business tables not found in the current schema.");
        }
        return tables;
    }

    private List<String> sequences() {
        return jdbc.queryForList(
                        "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                                + "WHERE n.nspname = current_schema() AND c.relkind = 'S' AND "
                                + NOT_EXTENSION_MEMBER + " ORDER BY c.relname",
                        String.class).stream()
                .map(DemoCheckpointService::requireIdentifier)
                .toList();
    }

    private List<ForeignKeyEdge> foreignKeys() {
        return jdbc.query(
                "SELECT child.relname AS child, parent.relname AS parent FROM pg_constraint c "
                        + "JOIN pg_class child ON child.oid = c.conrelid "
                        + "JOIN pg_namespace cn ON cn.oid = child.relnamespace "
                        + "JOIN pg_class parent ON parent.oid = c.confrelid "
                        + "JOIN pg_namespace pn ON pn.oid = parent.relnamespace "
                        + "WHERE c.contype = 'f' AND cn.nspname = current_schema() AND pn.nspname = current_schema()",
                (rs, rowNum) -> new ForeignKeyEdge(rs.getString("child"), rs.getString("parent")));
    }

    private static String buildObject(List<String> keys, Function<String, String> valueSql) {
        if (keys.isEmpty()) {
            return "'{}'::jsonb";
        }
        List<String> chunks = new ArrayList<>();
        for (int start = 0; start < keys.size(); start += MAX_PAIRS_PER_CALL) {
            List<String> slice = keys.subList(start, Math.min(keys.size(), start + MAX_PAIRS_PER_CALL));
            chunks.add("jsonb_build_object(" + slice.stream()
                    .map(key -> "'" + key + "', " + valueSql.apply(key))
                    .collect(Collectors.joining(", ")) + ")");
        }
        return String.join(" || ", chunks);
    }

    private static String requireValidName(String name) {
        String normalized = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (!CHECKPOINT_NAME.matcher(normalized).matches()) {
            throw new BusinessRuleViolationException(
                    "DEMO_CHECKPOINT_NAME_INVALID", "Nombre de punto inválido: usa minúsculas, números y guiones.");
        }
        return normalized;
    }

    static String requireIdentifier(String identifier) {
        if (identifier == null || !IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalStateException("Unsupported database identifier: " + identifier);
        }
        return identifier;
    }

    private static String quote(String identifier) {
        return "\"" + requireIdentifier(identifier) + "\"";
    }

    /**
     * Maps a baseline name to its classpath resource.
     *
     * @param baseline {@code seed} (or blank) for the Flyway seed, {@code expo} for the expo data
     * @return classpath resource path
     * @throws IllegalArgumentException if the name is unknown
     */
    static String resolveBaselineResource(String baseline) {
        String name = baseline == null ? "" : baseline.trim().toLowerCase(Locale.ROOT);
        return switch (name) {
            case "", "seed" -> BASELINE_RESOURCE;
            case "expo" -> EXPO_BASELINE_RESOURCE;
            default -> throw new IllegalArgumentException("Unknown credi.demo.baseline: " + baseline);
        };
    }

    private static Supplier<String> baselineLoader(String baseline, Clock clock) {
        Supplier<String> rawLoader = classpathBaselineLoader(resolveBaselineResource(baseline));
        if (isExpoBaseline(baseline)) {
            return () -> ExpoBaselineRebaser.rebase(rawLoader.get(), clock);
        }
        return rawLoader;
    }

    static boolean isExpoBaseline(String baseline) {
        return baseline != null && "expo".equals(baseline.trim().toLowerCase(Locale.ROOT));
    }

    private static Supplier<String> classpathBaselineLoader(String resource) {
        return () -> {
            try {
                return new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new UncheckedIOException("Demo baseline not found: " + resource, ex);
            }
        };
    }
}
