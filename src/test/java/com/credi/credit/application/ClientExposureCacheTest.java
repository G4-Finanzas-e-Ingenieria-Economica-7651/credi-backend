package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ClientExposureCache} generation handling after full clears.
 */
class ClientExposureCacheTest {

    private static final UUID CLIENT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CONDITION = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final LocalDate DATE = LocalDate.of(2026, 11, 10);

    /**
     * Positive-path tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies a snapshot computed within the same generation is cached.
         */
        @Test
        void storesSnapshotWhenGenerationUnchanged() {
            // Arrange
            ClientExposureCache cache = new ClientExposureCache();
            ClientBalanceService.ClientExposureSnapshot snapshot =
                    mock(ClientBalanceService.ClientExposureSnapshot.class);
            long generation = cache.generation();

            // Act
            cache.put(CLIENT, CONDITION, DATE, snapshot, generation);

            // Assert
            assertThat(cache.get(CLIENT, CONDITION, DATE)).isSameAs(snapshot);
        }
    }

    /**
     * Error-path tests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies a snapshot computed before a full clear (data restore) is discarded.
         */
        @Test
        void discardsSnapshotComputedBeforeClear() {
            // Arrange
            ClientExposureCache cache = new ClientExposureCache();
            ClientBalanceService.ClientExposureSnapshot stale = mock(ClientBalanceService.ClientExposureSnapshot.class);
            long generation = cache.generation();
            cache.clear();

            // Act
            cache.put(CLIENT, CONDITION, DATE, stale, generation);

            // Assert
            assertThat(cache.get(CLIENT, CONDITION, DATE)).isNull();
            assertThat(cache.generation()).isEqualTo(generation + 1);
        }
    }
}
