package com.credi.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.demo.application.TableOrdering.ForeignKeyEdge;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link TableOrdering} covering parents-first ordering of the Credi schema.
 */
class TableOrderingTest {

    /**
     * Positive-path ordering tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies the real Credi foreign keys produce an order where each parent precedes its children.
         */
        @Test
        void ordersCrediSchemaParentsFirst() {
            // Arrange
            List<String> tables = List.of("item_corte", "pago", "corte", "compra", "cliente", "tienda", "usuario",
                    "rol", "condicion_crediticia", "cuota", "financiamiento");
            List<ForeignKeyEdge> edges = List.of(
                    new ForeignKeyEdge("usuario", "rol"),
                    new ForeignKeyEdge("usuario", "tienda"),
                    new ForeignKeyEdge("cliente", "tienda"),
                    new ForeignKeyEdge("cliente", "usuario"),
                    new ForeignKeyEdge("condicion_crediticia", "cliente"),
                    new ForeignKeyEdge("compra", "cliente"),
                    new ForeignKeyEdge("compra", "condicion_crediticia"),
                    new ForeignKeyEdge("financiamiento", "compra"),
                    new ForeignKeyEdge("cuota", "financiamiento"),
                    new ForeignKeyEdge("corte", "cliente"),
                    new ForeignKeyEdge("corte", "condicion_crediticia"),
                    new ForeignKeyEdge("item_corte", "corte"),
                    new ForeignKeyEdge("item_corte", "cuota"),
                    new ForeignKeyEdge("pago", "corte"),
                    new ForeignKeyEdge("pago", "compra"));

            // Act
            List<String> order = TableOrdering.parentsFirst(tables, edges);

            // Assert
            assertThat(order).hasSize(tables.size());
            for (ForeignKeyEdge edge : edges) {
                assertThat(order.indexOf(edge.parent())).isLessThan(order.indexOf(edge.child()));
            }
            assertThat(order.get(0)).isEqualTo("rol");
        }

        /**
         * Verifies self references and edges to unknown tables are ignored and ties break alphabetically.
         */
        @Test
        void ignoresSelfAndForeignEdgesAndBreaksTiesAlphabetically() {
            // Arrange
            List<ForeignKeyEdge> edges = List.of(
                    new ForeignKeyEdge("b", "b"),
                    new ForeignKeyEdge("c", "external"));

            // Act
            List<String> order = TableOrdering.parentsFirst(List.of("c", "a", "b"), edges);

            // Assert
            assertThat(order).containsExactly("a", "b", "c");
        }
    }

    /**
     * Error-path ordering tests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies a foreign key cycle is rejected.
         */
        @Test
        void rejectsCycles() {
            // Arrange
            List<ForeignKeyEdge> edges = List.of(new ForeignKeyEdge("a", "b"), new ForeignKeyEdge("b", "a"));

            // Act
            Throwable thrown = catchThrowable(() -> TableOrdering.parentsFirst(List.of("a", "b"), edges));

            // Assert
            assertThat(thrown).isInstanceOf(IllegalStateException.class);
        }
    }
}
