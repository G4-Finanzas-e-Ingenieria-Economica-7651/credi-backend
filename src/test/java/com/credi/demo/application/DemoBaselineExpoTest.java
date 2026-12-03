package com.credi.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.offset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Integrity checks for the expo restore point {@code demo/baseline-expo.json}: the seed story moved
 * 23 days forward to 03/12/2026 with cycle days 17/28, plus CLI-005 for the live cut-off.
 */
class DemoBaselineExpoTest {

    private static final LocalDateTime EXPO_DAY_END = LocalDateTime.parse("2026-12-03T00:00:00");

    private static JsonNode load(String resource) throws IOException {
        try (InputStream in = DemoBaselineExpoTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).as(resource).isNotNull();
            return new ObjectMapper().readTree(in);
        }
    }

    private static Map<String, JsonNode> byKey(JsonNode rows, String key) {
        Map<String, JsonNode> map = new HashMap<>();
        rows.forEach(row -> map.put(row.get(key).asText(), row));
        return map;
    }

    /**
     * Positive-path integrity tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies the expo data keeps the seed tables and sets compra_ticket_seq to 9106 for Paso 5.
         */
        @Test
        void keepsTablesAndSequences() throws IOException {
            // Act
            JsonNode seed = load(DemoCheckpointService.BASELINE_RESOURCE);
            JsonNode expo = load(DemoCheckpointService.EXPO_BASELINE_RESOURCE);
            List<String> seedTables = new ArrayList<>();
            seed.get("tables").fieldNames().forEachRemaining(seedTables::add);
            List<String> expoTables = new ArrayList<>();
            expo.get("tables").fieldNames().forEachRemaining(expoTables::add);

            // Assert
            assertThat(expoTables).containsExactlyInAnyOrderElementsOf(seedTables);
            assertThat(expo.at("/sequences/pago_folio_seq")).isEqualTo(seed.at("/sequences/pago_folio_seq"));
            assertThat(expo.at("/sequences/rol_id_rol_seq")).isEqualTo(seed.at("/sequences/rol_id_rol_seq"));
            assertThat(expo.at("/sequences/compra_ticket_seq/last_value").asInt()).isEqualTo(9106);
            assertThat(expo.at("/sequences/compra_ticket_seq/is_called").asBoolean()).isFalse();
        }

        /**
         * Verifies every seed purchase moved exactly 23 days and the seed clients now cut on 17 and pay on 28.
         */
        @Test
        void shiftsSeedStoryTwentyThreeDays() throws IOException {
            // Act
            JsonNode seed = load(DemoCheckpointService.BASELINE_RESOURCE).get("tables");
            JsonNode expo = load(DemoCheckpointService.EXPO_BASELINE_RESOURCE).get("tables");
            Map<String, JsonNode> expoPurchases = byKey(expo.get("compra"), "id_compra");
            Map<String, JsonNode> expoConditions = byKey(expo.get("condicion_crediticia"), "id_condicion");

            // Assert
            seed.get("compra").forEach(row -> {
                LocalDateTime before = LocalDateTime.parse(row.get("fecha_hora").asText());
                LocalDateTime after = LocalDateTime.parse(
                        expoPurchases.get(row.get("id_compra").asText()).get("fecha_hora").asText());
                assertThat(ChronoUnit.DAYS.between(before, after)).isEqualTo(23);
            });
            seed.get("condicion_crediticia").forEach(row -> {
                JsonNode moved = expoConditions.get(row.get("id_condicion").asText());
                assertThat(moved.get("dia_corte").asInt()).isEqualTo(17);
                assertThat(moved.get("dia_pago").asInt()).isEqualTo(28);
            });
            expo.get("cuota").forEach(row ->
                    assertThat(LocalDate.parse(row.get("fecha_vencimiento").asText()).getDayOfMonth()).isEqualTo(28));
            assertThat(expo.get("parametro_tasa")).isEqualTo(seed.get("parametro_tasa"));
        }

        /**
         * Verifies CLI-005 has a closed 01/12 cycle paying 11/12 with two purchases and no generated cut-off yet.
         */
        @Test
        void addsLiveCutoffClient() throws IOException {
            // Act
            JsonNode expo = load(DemoCheckpointService.EXPO_BASELINE_RESOURCE).get("tables");
            JsonNode luis = byKey(expo.get("cliente"), "codigo_cliente").get("CLI-005");
            String luisId = luis.get("id_cliente").asText();
            List<JsonNode> purchases = new ArrayList<>();
            expo.get("compra").forEach(row -> {
                if (luisId.equals(row.get("id_cliente").asText())) {
                    purchases.add(row);
                }
            });
            List<JsonNode> cutoffs = new ArrayList<>();
            expo.get("corte").forEach(row -> {
                if (luisId.equals(row.get("id_cliente").asText())) {
                    cutoffs.add(row);
                }
            });
            JsonNode condition = null;
            for (JsonNode row : expo.get("condicion_crediticia")) {
                if (luisId.equals(row.get("id_cliente").asText())) {
                    condition = row;
                }
            }

            // Assert
            assertThat(condition).isNotNull();
            assertThat(condition.get("dia_corte").asInt()).isEqualTo(1);
            assertThat(condition.get("dia_pago").asInt()).isEqualTo(11);
            assertThat(purchases).extracting(row -> row.get("codigo_ticket").asText())
                    .containsExactlyInAnyOrder("REC-9052", "REC-9098");
            assertThat(purchases).allSatisfy(row ->
                    assertThat(LocalDateTime.parse(row.get("fecha_hora").asText())).isBefore(EXPO_DAY_END));
            assertThat(purchases.stream().mapToDouble(row -> row.get("total_credito").asDouble()).sum())
                    .isEqualTo(127.10, offset(0.001));
            assertThat(cutoffs).isEmpty();
        }

        /**
         * Verifies BEB-003 is marked AGOTADO and CLI-006 (USD) and CLI-007 (PEN) are seeded cleanly.
         */
        @Test
        void marksBeb003AgotadoAndIncludesUsdAndPenClients() throws IOException {
            // Act
            JsonNode expo = load(DemoCheckpointService.EXPO_BASELINE_RESOURCE).get("tables");
            Map<String, JsonNode> products = byKey(expo.get("producto_servicio"), "codigo");
            Map<String, JsonNode> clients = byKey(expo.get("cliente"), "codigo_cliente");
            Map<String, JsonNode> conditionsByClient = byKey(expo.get("condicion_crediticia"), "id_cliente");

            // Assert
            assertThat(products.get("BEB-003").get("estado").asText()).isEqualTo("AGOTADO");
            assertThat(clients).hasSize(7);
            assertThat(clients.keySet()).containsExactlyInAnyOrder(
                    "CLI-001", "CLI-002", "CLI-003", "CLI-004", "CLI-005", "CLI-006", "CLI-007");
            JsonNode cli006 = clients.get("CLI-006");
            JsonNode cli007 = clients.get("CLI-007");
            assertThat(cli006.get("numero_documento").asText()).matches("^\\d{8}$");
            assertThat(cli007.get("numero_documento").asText()).matches("^\\d{8}$");
            assertThat(conditionsByClient.get(cli006.get("id_cliente").asText()).get("moneda").asText())
                    .isEqualTo("USD");
            assertThat(conditionsByClient.get(cli007.get("id_cliente").asText()).get("moneda").asText())
                    .isEqualTo("PEN");
        }

        /**
         * Verifies baseline names resolve to their classpath resources.
         */
        @Test
        void resolvesBaselineNames() {
            // Assert
            assertThat(DemoCheckpointService.resolveBaselineResource(null))
                    .isEqualTo(DemoCheckpointService.BASELINE_RESOURCE);
            assertThat(DemoCheckpointService.resolveBaselineResource(" seed "))
                    .isEqualTo(DemoCheckpointService.BASELINE_RESOURCE);
            assertThat(DemoCheckpointService.resolveBaselineResource("EXPO"))
                    .isEqualTo(DemoCheckpointService.EXPO_BASELINE_RESOURCE);
        }

        /**
         * Verifies appliance catalog items use dedicated studio JPEG assets in the expo baseline.
         */
        @Test
        void usesDedicatedStudioImagesForAppliances() throws IOException {
            // Act
            JsonNode expo = load(DemoCheckpointService.EXPO_BASELINE_RESOURCE).get("tables");
            Map<String, JsonNode> products = byKey(expo.get("producto_servicio"), "codigo");

            // Assert
            assertThat(products.get("ELE-001").get("imagen_url").asText())
                    .isEqualTo("/assets/products/licuadora-oster.jpg");
            assertThat(products.get("ELE-002").get("imagen_url").asText())
                    .isEqualTo("/assets/products/cocina-mesa-4h.jpg");
            assertThat(products.get("ELE-003").get("imagen_url").asText())
                    .isEqualTo("/assets/products/frigobar-93l.jpg");
        }
    }

    /**
     * Error-path tests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies an unknown baseline name fails fast at startup.
         */
        @Test
        void rejectsUnknownBaselineName() {
            // Act
            Throwable thrown = catchThrowable(() -> DemoCheckpointService.resolveBaselineResource("prod"));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("prod");
        }
    }
}
