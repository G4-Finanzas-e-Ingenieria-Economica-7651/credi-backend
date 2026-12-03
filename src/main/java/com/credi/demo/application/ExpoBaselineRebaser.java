package com.credi.demo.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Dynamically shifts {@code demo/baseline-expo.json} from its design anchor ({@code 2026-12-03})
 * to the operational clock date while preserving BCRP rate windows and keeping Luis ({@code CLI-005})
 * on a closed cut-off cycle strictly before today.
 */
public final class ExpoBaselineRebaser {

    /** Design anchor date of {@code demo/baseline-expo.json}. */
    public static final LocalDate ANCHOR_DATE = LocalDate.of(2026, 12, 3);

    private static final String LUIS_CLIENT_CODE = "CLI-005";
    private static final String REC_9052 = "REC-9052";
    private static final String REC_9098 = "REC-9098";
    private static final int MAX_CYCLE_DAY = 28;
    private static final int LUIS_CUTOFF_OFFSET_DAYS = 2;
    private static final int LUIS_PAYMENT_OFFSET_DAYS = 10;
    private static final int LUIS_OLDER_PURCHASE_OFFSET_DAYS = 12;
    private static final int LUIS_NEWER_PURCHASE_OFFSET_DAYS = 1;
    private static final int MAIN_CYCLE_CUTOFF_OFFSET_DAYS = 16;
    private static final int MAIN_CYCLE_PAYMENT_OFFSET_DAYS = 25;

    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Map<String, List<String>> TIMESTAMP_FIELDS = Map.ofEntries(
            Map.entry("auditoria", List.of("fecha_hora")),
            Map.entry("cliente", List.of("created_at")),
            Map.entry("compra", List.of("fecha_hora")),
            Map.entry("condicion_crediticia", List.of("vigente_desde", "vigente_hasta")),
            Map.entry("corte", List.of("fecha_hora_corte")),
            Map.entry("pago", List.of("fecha_hora")),
            Map.entry("solicitud_afiliacion_tienda", List.of("created_at", "resolved_at")),
            Map.entry("solicitud_cuenta", List.of("created_at", "resolved_at")),
            Map.entry("tienda", List.of("created_at")),
            Map.entry("usuario", List.of("created_at")));

    private static final Map<String, List<String>> DATE_FIELDS = Map.of(
            "corte", List.of("fecha_pago"),
            "cuota", List.of("fecha_vencimiento"),
            "financiamiento", List.of("fecha_primer_pago"),
            "tienda", List.of("fecha_baja"));

    private ExpoBaselineRebaser() {
    }

    /**
     * Rebases the expo baseline JSON payload to {@code LocalDate.now(clock)}.
     *
     * @param baselineJson raw {@code demo/baseline-expo.json} document
     * @param clock operational application clock
     * @return rebased restore-point JSON string
     */
    public static String rebase(String baselineJson, Clock clock) {
        Objects.requireNonNull(clock, "Clock must not be null.");
        return rebase(baselineJson, LocalDate.now(clock));
    }

    /**
     * Rebases the expo baseline JSON payload to {@code today}, leaving {@code parametro_tasa} untouched
     * and adjusting credit cycle days so Luis ({@code CLI-005}) always resolves a closed cut-off
     * strictly before {@code today} with {@code S/ 128.14} total.
     *
     * @param baselineJson raw {@code demo/baseline-expo.json} document
     * @param today target operational date
     * @return rebased restore-point JSON string
     * @throws UncheckedIOException if the JSON document cannot be parsed or serialized
     * @throws IllegalArgumentException if the JSON root lacks a {@code tables} object
     */
    public static String rebase(String baselineJson, LocalDate today) {
        Objects.requireNonNull(baselineJson, "Baseline JSON must not be null.");
        Objects.requireNonNull(today, "Target date must not be null.");

        JsonNode parsed;
        try {
            parsed = MAPPER.readTree(baselineJson);
        } catch (JsonProcessingException ex) {
            throw new UncheckedIOException("Unable to parse expo baseline JSON.", ex);
        }
        if (!(parsed instanceof ObjectNode root) || !(root.get("tables") instanceof ObjectNode tables)) {
            throw new IllegalArgumentException("Expo baseline JSON must contain a tables object.");
        }

        long deltaDays = ChronoUnit.DAYS.between(ANCHOR_DATE, today);
        if (deltaDays != 0L) {
            shiftTableTemporals(tables, deltaDays);
        }

        alignCycleConditionsAndLuisPurchases(tables, today);

        try {
            return MAPPER.writeValueAsString(root);
        } catch (JsonProcessingException ex) {
            throw new UncheckedIOException("Unable to serialize rebased expo baseline JSON.", ex);
        }
    }

    /**
     * Resolves Luis's ({@code CLI-005}) closed cut-off date strictly before {@code today} such that both
     * {@code dia_corte} and {@code dia_pago} (cut-off + 10 days) fall within {@code 1..28}.
     *
     * @param today target operational date
     * @return resolved closed cut-off date for {@code CLI-005}
     */
    public static LocalDate resolveLuisCutoffDate(LocalDate today) {
        Objects.requireNonNull(today, "Target date must not be null.");
        LocalDate cutoff = today.minusDays(LUIS_CUTOFF_OFFSET_DAYS);
        while (cutoff.getDayOfMonth() > MAX_CYCLE_DAY
                || cutoff.plusDays(LUIS_PAYMENT_OFFSET_DAYS).getDayOfMonth() > MAX_CYCLE_DAY) {
            cutoff = cutoff.minusDays(1);
        }
        return cutoff;
    }

    private static void shiftTableTemporals(ObjectNode tables, long deltaDays) {
        for (Map.Entry<String, JsonNode> entry : tables.properties()) {
            String tableName = entry.getKey();
            if ("parametro_tasa".equals(tableName) || !(entry.getValue() instanceof ArrayNode rows)) {
                continue;
            }
            List<String> tsFields = TIMESTAMP_FIELDS.getOrDefault(tableName, List.of());
            List<String> dateFields = DATE_FIELDS.getOrDefault(tableName, List.of());
            for (JsonNode item : rows) {
                if (!(item instanceof ObjectNode row)) {
                    continue;
                }
                for (String field : tsFields) {
                    shiftTimestampField(row, field, deltaDays);
                }
                for (String field : dateFields) {
                    shiftDateField(row, field, deltaDays);
                }
                if ("auditoria".equals(tableName) && row.get("detalle_json") instanceof ObjectNode detail) {
                    shiftDateField(detail, "fechaBaja", deltaDays);
                }
            }
        }
    }

    private static void alignCycleConditionsAndLuisPurchases(ObjectNode tables, LocalDate today) {
        String luisClientId = findClientIdByCode(tables, LUIS_CLIENT_CODE);
        LocalDate luisCutoffDate = resolveLuisCutoffDate(today);
        LocalDate luisPaymentDate = luisCutoffDate.plusDays(LUIS_PAYMENT_OFFSET_DAYS);

        int mainCutoffDay = Math.min(today.minusDays(MAIN_CYCLE_CUTOFF_OFFSET_DAYS).getDayOfMonth(), MAX_CYCLE_DAY);
        int mainPaymentDay = Math.min(today.plusDays(MAIN_CYCLE_PAYMENT_OFFSET_DAYS).getDayOfMonth(), MAX_CYCLE_DAY);

        if (tables.get("condicion_crediticia") instanceof ArrayNode conditions) {
            for (JsonNode item : conditions) {
                if (!(item instanceof ObjectNode cond)) {
                    continue;
                }
                String clientId = textOrNull(cond, "id_cliente");
                if (luisClientId != null && luisClientId.equals(clientId)) {
                    cond.put("dia_corte", luisCutoffDate.getDayOfMonth());
                    cond.put("dia_pago", luisPaymentDate.getDayOfMonth());
                } else {
                    cond.put("dia_corte", mainCutoffDay);
                    cond.put("dia_pago", mainPaymentDay);
                }
            }
        }

        if (luisClientId == null || !(tables.get("compra") instanceof ArrayNode compras)) {
            return;
        }
        Map<String, String> purchaseTimestampUpdates = new HashMap<>();
        for (JsonNode item : compras) {
            if (!(item instanceof ObjectNode compra) || !luisClientId.equals(textOrNull(compra, "id_cliente"))) {
                continue;
            }
            String ticket = textOrNull(compra, "codigo_ticket");
            LocalDate targetDate = null;
            if (REC_9052.equals(ticket)) {
                targetDate = luisCutoffDate.minusDays(LUIS_OLDER_PURCHASE_OFFSET_DAYS);
            } else if (REC_9098.equals(ticket)) {
                targetDate = luisCutoffDate.minusDays(LUIS_NEWER_PURCHASE_OFFSET_DAYS);
            }
            if (targetDate != null) {
                String existingTs = textOrNull(compra, "fecha_hora");
                LocalDateTime timeSource = existingTs != null
                        ? LocalDateTime.parse(existingTs)
                        : targetDate.atTime(18, 0);
                String formatted = targetDate.atTime(timeSource.toLocalTime()).format(TS_FORMAT);
                compra.put("fecha_hora", formatted);
                String purchaseId = textOrNull(compra, "id_compra");
                if (purchaseId != null) {
                    purchaseTimestampUpdates.put(purchaseId, formatted);
                }
            }
        }

        if (!purchaseTimestampUpdates.isEmpty() && tables.get("auditoria") instanceof ArrayNode auditRows) {
            for (JsonNode item : auditRows) {
                if (!(item instanceof ObjectNode audit)) {
                    continue;
                }
                if ("COMPRA".equals(textOrNull(audit, "entidad"))) {
                    String updatedTs = purchaseTimestampUpdates.get(textOrNull(audit, "id_registro"));
                    if (updatedTs != null) {
                        audit.put("fecha_hora", updatedTs);
                    }
                }
            }
        }
    }

    private static String findClientIdByCode(ObjectNode tables, String code) {
        if (!(tables.get("cliente") instanceof ArrayNode clients)) {
            return null;
        }
        for (JsonNode item : clients) {
            if (code.equals(textOrNull(item, "codigo_cliente"))) {
                return textOrNull(item, "id_cliente");
            }
        }
        return null;
    }

    private static void shiftTimestampField(ObjectNode row, String field, long deltaDays) {
        String raw = textOrNull(row, field);
        if (raw == null) {
            return;
        }
        LocalDateTime shifted = LocalDateTime.parse(raw).plusDays(deltaDays);
        row.put(field, shifted.format(TS_FORMAT));
    }

    private static void shiftDateField(ObjectNode row, String field, long deltaDays) {
        String raw = textOrNull(row, field);
        if (raw == null) {
            return;
        }
        LocalDate shifted = LocalDate.parse(raw).plusDays(deltaDays);
        row.put(field, shifted.format(DATE_FORMAT));
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && child.isTextual() ? child.asText() : null;
    }
}
