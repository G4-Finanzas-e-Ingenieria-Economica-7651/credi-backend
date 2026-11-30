package com.credi.iam.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.shared.infrastructure.config.ClockConfig;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * REST controller tests for {@link HealthController}.
 */
class HealthControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new HealthController()).build();
    }

    /**
     * Positive-path tests verifying both /api/health and fixed-clock operational metadata.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/health on the no-arg controller returns UP and fixedClock false.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void apiHealthReturnsUp() throws Exception {
            // Arrange
            String path = "/api/health";

            // Act
            var res = mockMvc.perform(get(path));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.serverTime").isNotEmpty())
                    .andExpect(jsonPath("$.operationalDate").isNotEmpty())
                    .andExpect(jsonPath("$.fixedClock").value(false));
        }

        /**
         * Verifies injected fixed clock returns deterministic serverTime, operationalDate, and fixedClock true.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void fixedClockReturnsDeterministicTimeAndFixedFlag() throws Exception {
            // Arrange
            Clock fixedClock = Clock.fixed(Instant.parse("2026-11-10T15:30:15Z"), ClockConfig.LIMA_ZONE);
            MockMvc fixedMockMvc = MockMvcBuilders.standaloneSetup(new HealthController(fixedClock)).build();

            // Act
            var res = fixedMockMvc.perform(get("/api/health"));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.serverTime").value("2026-11-10T10:30:15-05:00"))
                    .andExpect(jsonPath("$.operationalDate").value("2026-11-10"))
                    .andExpect(jsonPath("$.fixedClock").value(true));
        }
    }

    /**
     * Error-path tests verifying unsupported HTTP methods and null clock guard are rejected cleanly.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies POST /api/health returns HTTP 405 and null clock constructor rejects null.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void postToHealthReturnsMethodNotAllowedAndRejectsNullClock() throws Exception {
            // Arrange
            String path = "/api/health";

            // Act
            var res = mockMvc.perform(post(path));
            Throwable nullThrown = catchThrowable(() -> new HealthController(null));

            // Assert
            res.andExpect(status().isMethodNotAllowed());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests verifying actuator health alias route.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies GET /actuator/health returns identical UP payload with operational clock metadata.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void actuatorHealthAliasReturnsUp() throws Exception {
            // Arrange
            String path = "/actuator/health";

            // Act
            var res = mockMvc.perform(get(path));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.serverTime").isNotEmpty())
                    .andExpect(jsonPath("$.operationalDate").isNotEmpty())
                    .andExpect(jsonPath("$.fixedClock").value(false));
        }
    }
}
