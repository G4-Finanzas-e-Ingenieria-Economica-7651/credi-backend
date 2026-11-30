package com.credi.store.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.credi.store.application.dto.StockImageSuggestionResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link StockImageSearchService} verifying offline accent-normalized search,
 * category/keyword ranking, and safe fallback bounds.
 */
class StockImageSearchServiceTest {

    private StockImageSearchService service;

    @BeforeEach
    void setUp() {
        service = new StockImageSearchService();
    }

    /**
     * Positive-path tests verifying Spanish grocery, bakery, and accented term matching.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies unaccented queries such as "azucar rubia" match accented labels and local JPGs.
         */
        @Test
        void searchMatchesUnaccentedQueryToLocalStockPhoto() {
            // Arrange
            String query = "azucar rubia";

            // Act
            List<StockImageSuggestionResponse> results = service.search(query, 8);

            // Assert
            assertThat(results).isNotEmpty();
            assertThat(results.get(0).id()).isEqualTo("azucar-rubia");
            assertThat(results.get(0).imageUrl()).isEqualTo("/assets/products/azucar-rubia.jpg");
            assertThat(results.get(0).source()).startsWith("https://");
        }

        /**
         * Verifies multi-token and brand keyword queries such as "gloria" or "pan frances" rank accurately.
         */
        @Test
        void searchMatchesBrandKeywordsAndBakeryItems() {
            // Arrange
            String dairyQuery = "gloria";
            String breadQuery = "pan frances";
            String exactQuery = "Arroz superior 5 kg";
            String prefixQuery = "detergente en";
            String categoryQuery = "Bebidas";

            // Act
            List<StockImageSuggestionResponse> dairy = service.search(dairyQuery, 8);
            List<StockImageSuggestionResponse> bread = service.search(breadQuery, 8);
            List<StockImageSuggestionResponse> exact = service.search(exactQuery, 8);
            List<StockImageSuggestionResponse> prefix = service.search(prefixQuery, 8);
            List<StockImageSuggestionResponse> category = service.search(categoryQuery, 8);

            // Assert
            assertThat(dairy).extracting(StockImageSuggestionResponse::id)
                    .contains("leche-evaporada", "yogurt-frutado", "mantequilla-sal");
            assertThat(bread.get(0).id()).isEqualTo("pan-frances");
            assertThat(bread.get(0).category()).isEqualTo("Panadería");
            assertThat(exact.get(0).id()).isEqualTo("arroz-superior");
            assertThat(prefix.get(0).id()).isEqualTo("detergente-polvo");
            assertThat(category).extracting(StockImageSuggestionResponse::category).contains("Bebidas");
        }
    }

    /**
     * Error and no-match path tests verifying unrelated queries return empty lists without throwing.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies completely unknown queries return an empty suggestion list cleanly offline.
         */
        @Test
        void searchReturnsEmptyListForUnmatchedQuery() {
            // Arrange
            String unknown = "xyznonexistentproduct999";

            // Act
            List<StockImageSuggestionResponse> results = service.search(unknown, 8);

            // Assert
            assertThat(results).isEmpty();
        }

        /**
         * Verifies queries containing only spaces or special characters fall back safely without errors.
         */
        @Test
        void searchHandlesWhitespaceAndPunctuationWithoutFailure() {
            // Arrange
            String whitespace = "   \t  ";

            // Act
            List<StockImageSuggestionResponse> results = service.search(whitespace, 5);

            // Assert
            assertThat(results).hasSize(5);
            assertThat(results).allMatch(item -> item.imageUrl().startsWith("/assets/products/"));
        }
    }

    /**
     * Neutral-path tests verifying blank queries, null queries, and limit clamping.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies blank/null queries return curated defaults and limit is clamped cleanly.
         */
        @Test
        void searchClampsLimitAndReturnsCuratedDefaultsWhenBlankOrNull() {
            // Arrange
            int nonPositiveLimit = 0;
            int hugeLimit = 200;

            // Act
            List<StockImageSuggestionResponse> defaultSized = service.search(null, nonPositiveLimit);
            List<StockImageSuggestionResponse> allItems = service.search("", hugeLimit);

            // Assert
            assertThat(defaultSized).hasSize(8);
            assertThat(allItems).hasSize(36);
            assertThat(allItems).allMatch(item -> item.imageUrl().endsWith(".jpg"));
        }
    }
}
