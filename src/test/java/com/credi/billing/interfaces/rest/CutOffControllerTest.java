package com.credi.billing.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.billing.application.CutOffService;
import com.credi.billing.application.dto.CutoffClientEntryResponse;
import com.credi.billing.application.dto.CutoffDetailResponse;
import com.credi.billing.application.dto.CutoffOverviewResponse;
import com.credi.billing.application.dto.GenerateCutoffsRequest;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * REST controller tests for {@link CutOffController}.
 */
@ExtendWith(MockitoExtension.class)
class CutOffControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CutOffService cutOffService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(new CutOffController(cutOffService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for listing cut-off cycles, generating statements, and viewing details.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/store/cutoffs, POST /generate, and GET /{id} succeed cleanly.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void cutOffEndpointsReturnOverviewGeneratedCycleAndDetail() throws Exception {
            // Arrange
            UUID cutoffId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            CutoffOverviewResponse overview = new CutoffOverviewResponse(
                    LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    List.of("2026-10-25"), 1, new BigDecimal("142.85"), CurrencyCode.PEN,
                    List.of(new CutoffClientEntryResponse(
                            cutoffId, clientId, "CLI-001", "Maria Mendoza",
                            ClientHealthStatus.CON_ATRASO, LocalDate.of(2026, 11, 5),
                            new BigDecimal("142.85"), "VENCIDO")));
            CutoffDetailResponse detail = new CutoffDetailResponse(
                    cutoffId, "Bodega Don Jose", clientId, "CLI-001", "Maria Mendoza",
                    "+51 987654321", CurrencyCode.PEN, LocalDateTime.of(2026, 10, 25, 23, 59),
                    LocalDate.of(2026, 11, 5), new BigDecimal("0.1850"), new BigDecimal("0.0350"),
                    List.of(), new BigDecimal("0.07"), new BigDecimal("142.85"), CutoffStatus.VENCIDO);

            when(cutOffService.getCutoffs("2026-10-25")).thenReturn(overview);
            when(cutOffService.generateCutoffs(any())).thenReturn(overview);
            when(cutOffService.getCutoffDetail(cutoffId)).thenReturn(detail);

            // Act
            var listRes = mockMvc.perform(get("/api/store/cutoffs").param("cycleDate", "2026-10-25"));
            var genRes = mockMvc.perform(post("/api/store/cutoffs/generate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new GenerateCutoffsRequest("2026-10-25", null))));
            var detailRes = mockMvc.perform(get("/api/store/cutoffs/" + cutoffId));

            // Assert
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$.totalReceivable").value(142.85));
            genRes.andExpect(status().isOk()).andExpect(jsonPath("$.generatedListsCount").value(1));
            detailRes.andExpect(status().isOk()).andExpect(jsonPath("$.lateFeeInterest").value(0.07));
        }
    }

    /**
     * Error-path tests verifying missing cut-off statements return HTTP 404.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unknown cut-off UUID returns HTTP 404 RESOURCE_NOT_FOUND.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void returnsNotFoundForUnknownCutoffId() throws Exception {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            when(cutOffService.getCutoffDetail(unknownId))
                    .thenThrow(new ResourceNotFoundException("Lista de pago no encontrada."));

            // Act
            var res = mockMvc.perform(get("/api/store/cutoffs/" + unknownId));

            // Assert
            res.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /**
     * Neutral-path tests verifying cycle alias param, optional generate body, and null service guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies alias param cycle, bodyless POST /generate, and constructor null rejection.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void handlesCycleAliasOptionalBodyAndNullService() throws Exception {
            // Arrange
            CutoffOverviewResponse emptyOverview = new CutoffOverviewResponse(
                    LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    List.of(), 0, BigDecimal.ZERO, CurrencyCode.PEN, List.of());
            when(cutOffService.getCutoffs("2026-10-25")).thenReturn(emptyOverview);
            when(cutOffService.generateCutoffs(null)).thenReturn(emptyOverview);

            // Act
            var aliasRes = mockMvc.perform(get("/api/store/cutoffs").param("cycle", "2026-10-25"));
            var genNoBody = mockMvc.perform(post("/api/store/cutoffs/generate"));
            Throwable nullThrown = catchThrowable(() -> new CutOffController(null));

            // Assert
            aliasRes.andExpect(status().isOk()).andExpect(jsonPath("$.generatedListsCount").value(0));
            genNoBody.andExpect(status().isOk()).andExpect(jsonPath("$.clients").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
