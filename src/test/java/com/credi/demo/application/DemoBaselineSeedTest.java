package com.credi.demo.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Integrity checks for the seed restore point shipped in {@code demo/baseline-seed.json}.
 */
class DemoBaselineSeedTest {

    private static JsonNode loadBaseline() throws IOException {
        try (InputStream in = DemoBaselineSeedTest.class.getClassLoader()
                .getResourceAsStream(DemoCheckpointService.BASELINE_RESOURCE)) {
            assertThat(in).as("baseline resource").isNotNull();
            return new ObjectMapper().readTree(in);
        }
    }

    /**
     * Positive-path integrity tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies every business table and sequence is present and excluded tables are not.
         */
        @Test
        void containsAllBusinessTablesAndSequences() throws IOException {
            // Act
            JsonNode baseline = loadBaseline();
            List<String> tables = new ArrayList<>();
            baseline.get("tables").fieldNames().forEachRemaining(tables::add);

            // Assert
            assertThat(baseline.get("version").asInt()).isEqualTo(1);
            assertThat(tables).containsExactlyInAnyOrder(
                    "auditoria", "cliente", "compra", "condicion_crediticia", "corte", "cuota", "detalle_compra",
                    "financiamiento", "item_corte", "pago", "parametro_tasa", "producto_servicio", "rol",
                    "solicitud_afiliacion_tienda", "solicitud_cuenta", "tienda", "usuario");
            assertThat(tables).doesNotContain("flyway_schema_history", "demo_punto_control");
            assertThat(baseline.at("/sequences/compra_ticket_seq/last_value").isMissingNode()).isFalse();
            assertThat(baseline.at("/sequences/pago_folio_seq/last_value").isMissingNode()).isFalse();
        }

        /**
         * Verifies the demo personas and catalog items the script relies on.
         */
        @Test
        void containsDemoPersonasAndCatalog() throws IOException {
            // Act
            JsonNode tables = loadBaseline().get("tables");
            List<String> clientCodes = new ArrayList<>();
            tables.get("cliente").forEach(row -> clientCodes.add(row.get("codigo_cliente").asText()));
            List<String> productCodes = new ArrayList<>();
            tables.get("producto_servicio").forEach(row -> productCodes.add(row.get("codigo").asText()));

            // Assert
            assertThat(clientCodes).containsExactlyInAnyOrder("CLI-001", "CLI-002", "CLI-003", "CLI-004");
            assertThat(productCodes).contains("CAN-001", "ELE-001", "ELE-002", "ELE-003");
            assertThat(tables.get("pago")).hasSize(1);
            tables.get("compra").forEach(row -> assertThat(row.get("id_condicion").isNull()).isFalse());
        }
    }
}
