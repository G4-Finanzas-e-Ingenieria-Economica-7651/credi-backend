package com.credi.iam.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * REST controller tests for {@link PublicAccountRequestController}.
 */
@ExtendWith(MockitoExtension.class)
class PublicAccountRequestControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SolicitudCuentaRepository solicitudCuentaRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(new PublicAccountRequestController(solicitudCuentaRepository))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for non-PII public account request tracking lookup.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/public/account-requests/{trackingCode} returns status without user PII.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getStatusReturnsTrackingMetadata() throws Exception {
            // Arrange
            SolicitudCuenta solicitud = new SolicitudCuenta(
                    "SOL-2026-REC9", AccountRequestType.RECUPERACION_CLAVE, "maria@credi.pe",
                    UUID.randomUUID(), UUID.randomUUID(), "Recuperacion", BigDecimal.ZERO,
                    "soporte@credi.pe", 24, LocalDateTime.of(2026, 11, 10, 10, 0));
            when(solicitudCuentaRepository.findByCodigoSeguimientoIgnoreCase("SOL-2026-REC9"))
                    .thenReturn(Optional.of(solicitud));

            // Act
            var res = mockMvc.perform(get("/api/public/account-requests/ SOL-2026-REC9 "));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.trackingCode").value("SOL-2026-REC9"))
                    .andExpect(jsonPath("$.type").value("RECUPERACION_CLAVE"))
                    .andExpect(jsonPath("$.status").value("PENDIENTE"))
                    .andExpect(jsonPath("$.slaHours").value(24));
        }
    }

    /**
     * Error-path tests for unknown tracking codes.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unknown tracking code returns HTTP 404 RESOURCE_NOT_FOUND.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void unknownTrackingCodeReturnsNotFound() throws Exception {
            // Arrange
            when(solicitudCuentaRepository.findByCodigoSeguimientoIgnoreCase("SOL-2026-NOPE"))
                    .thenReturn(Optional.empty());

            // Act
            var res = mockMvc.perform(get("/api/public/account-requests/SOL-2026-NOPE"));

            // Assert
            res.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        /**
         * Verifies excessive public account-request lookups return HTTP 429 TOO_MANY_REQUESTS.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rateLimitsExcessivePublicAccountLookups() throws Exception {
            // Arrange
            LoginRateLimiter strictLimiter = new LoginRateLimiter(FIXED_CLOCK, 5, 15, 1, 60);
            MockMvc strictMvc = MockMvcBuilders
                    .standaloneSetup(new PublicAccountRequestController(solicitudCuentaRepository, strictLimiter))
                    .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                    .build();
            SolicitudCuenta solicitud = new SolicitudCuenta(
                    "SOL-2026-REC9", AccountRequestType.RECUPERACION_CLAVE, "maria@credi.pe",
                    UUID.randomUUID(), UUID.randomUUID(), "Recuperacion", BigDecimal.ZERO,
                    "soporte@credi.pe", 24, LocalDateTime.of(2026, 11, 10, 10, 0));
            when(solicitudCuentaRepository.findByCodigoSeguimientoIgnoreCase("SOL-2026-REC9"))
                    .thenReturn(Optional.of(solicitud));

            // Act
            var first = strictMvc.perform(get("/api/public/account-requests/SOL-2026-REC9"));
            var second = strictMvc.perform(get("/api/public/account-requests/SOL-2026-REC9"));

            // Assert
            first.andExpect(status().isOk());
            second.andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        }
    }

    /**
     * Neutral-path tests verifying null repository constructor guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies constructor rejects null SolicitudCuentaRepository.
         */
        @Test
        void rejectsNullRepository() {
            // Arrange
            SolicitudCuentaRepository missing = null;

            // Act
            Throwable thrown = catchThrowable(() -> new PublicAccountRequestController(missing));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }
}
