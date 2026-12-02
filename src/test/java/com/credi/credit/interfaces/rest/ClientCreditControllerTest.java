package com.credi.credit.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.credit.application.ClientCreditService;
import com.credi.credit.application.dto.ClientDetailResponse;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreateClientRequest;
import com.credi.credit.application.dto.CreateClientResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.application.dto.CreditConditionInputDto;
import com.credi.credit.application.dto.UpdateClientRequest;
import com.credi.credit.application.dto.UpdateClientStatusRequest;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.DocumentType;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link ClientCreditController}.
 */
@ExtendWith(MockitoExtension.class)
class ClientCreditControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ClientCreditService clientCreditService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new ClientCreditController(clientCreditService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for listing, retrieving, creating, updating, and toggling clients.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies all five endpoints on ClientCreditController succeed with expected DTOs.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void clientCrudAndStatusEndpointsSucceed() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            ClientSummaryResponse summary = new ClientSummaryResponse(
                    clientId, "CLI-001", DocumentType.DNI, "72819043", "Maria", "Mendoza",
                    "Maria Mendoza", "+51 987654321", "Av. Lima", "maria.mendoza",
                    ClientStatus.ACTIVO, ClientHealthStatus.AL_DIA, CurrencyCode.PEN,
                    new BigDecimal("500.00"), new BigDecimal("0.00"), new BigDecimal("500.00"),
                    0, 25, 5, 6, new BigDecimal("0.1850"), new BigDecimal("0.0142457484"));
            CreditConditionDto condDto = new CreditConditionDto(
                    UUID.randomUUID(), CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25,
                    LocalTime.of(23, 59), 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, new BigDecimal("0.0142457484"),
                    new BigDecimal("0.1850"), RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350"), null, new BigDecimal("0.0350"), true,
                    LocalDateTime.of(2026, 9, 1, 9, 0));
            ClientDetailResponse detail = new ClientDetailResponse(
                    clientId, "CLI-001", DocumentType.DNI, "72819043", "Maria", "Mendoza",
                    "Maria Mendoza", "+51 987654321", "Av. Lima", "maria.mendoza",
                    ClientStatus.ACTIVO, ClientHealthStatus.AL_DIA, CurrencyCode.PEN,
                    new BigDecimal("500.00"), new BigDecimal("0.00"), new BigDecimal("500.00"),
                    0, 25, 5, 6, new BigDecimal("0.1850"), new BigDecimal("0.0142457484"),
                    storeId, "Bodega Don Jose", condDto);
            CreditConditionInputDto condInput = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreateClientRequest createReq = new CreateClientRequest(
                    DocumentType.DNI, "72819043", "Maria", "Mendoza", "+51 987654321",
                    "Av. Lima", "maria.mendoza", condInput);
            UpdateClientRequest updateReq = new UpdateClientRequest(
                    "Maria", "Mendoza", "+51 987654321", "Av. Lima 2", condInput);

            when(clientCreditService.listClients("Maria", ClientStatus.ACTIVO)).thenReturn(List.of(summary));
            when(clientCreditService.getClient(clientId)).thenReturn(detail);
            when(clientCreditService.createClient(any())).thenReturn(new CreateClientResponse(detail, "Temp#1234"));
            when(clientCreditService.updateClient(eq(clientId), any())).thenReturn(detail);
            when(clientCreditService.updateClientStatus(clientId, ClientStatus.BLOQUEADO)).thenReturn(detail);

            // Act
            var listRes = mockMvc.perform(get("/api/store/clients")
                    .param("search", "Maria")
                    .param("status", "ACTIVO"));
            var getRes = mockMvc.perform(get("/api/store/clients/" + clientId));
            var createRes = mockMvc.perform(post("/api/store/clients")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(createReq)));
            var updateRes = mockMvc.perform(put("/api/store/clients/" + clientId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(updateReq)));
            var patchRes = mockMvc.perform(patch("/api/store/clients/" + clientId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new UpdateClientStatusRequest(ClientStatus.BLOQUEADO))));

            // Assert
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].clientCode").value("CLI-001"));
            getRes.andExpect(status().isOk()).andExpect(jsonPath("$.storeName").value("Bodega Don Jose"));
            createRes.andExpect(status().isCreated()).andExpect(jsonPath("$.temporaryPassword").value("Temp#1234"));
            updateRes.andExpect(status().isOk()).andExpect(jsonPath("$.clientCode").value("CLI-001"));
            patchRes.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(clientId.toString()));
        }

        /**
         * Verifies accented names, apostrophes, hyphens, Peruvian mobile/landline formats, and CE/OTRO succeed.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void acceptsValidPeruvianPhonesAccentedNamesAndCeOtroDocuments() throws Exception {
            // Arrange
            CreditConditionInputDto condInput = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreateClientRequest ceReq = new CreateClientRequest(
                    DocumentType.CE, "  AB12345678  ", "María José", "O'Connor-Pérez",
                    "  +51 987 654 321  ", "Av. Lima", "maria.jose", condInput);
            CreateClientRequest landlineOtroReq = new CreateClientRequest(
                    DocumentType.OTRO, "PAS-998877", "José Ñandú", "Güemes",
                    "01 4455667", "Av. Lima", "jose.guemes", condInput);
            ClientDetailResponse detail = new ClientDetailResponse(
                    UUID.randomUUID(), "CLI-009", DocumentType.CE, "AB12345678", "María José", "O'Connor-Pérez",
                    "María José O'Connor-Pérez", "+51 987 654 321", "Av. Lima", "maria.jose",
                    ClientStatus.ACTIVO, ClientHealthStatus.AL_DIA, CurrencyCode.PEN,
                    new BigDecimal("500.00"), BigDecimal.ZERO, new BigDecimal("500.00"),
                    0, 25, 5, 6, new BigDecimal("0.1850"), new BigDecimal("0.0142457484"),
                    UUID.randomUUID(), "Bodega Don Jose", null);
            when(clientCreditService.createClient(any())).thenReturn(new CreateClientResponse(detail, "Temp#1234"));

            // Act & Assert
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(ceReq)))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(landlineOtroReq)))
                    .andExpect(status().isCreated());
        }
    }

    /**
     * Error-path tests for validation failures and BCRP cap violations.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies missing fields return 400 and BCRP rate cap violation returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidClientPayloadAndRateCapViolation() throws Exception {
            // Arrange
            CreditConditionInputDto highRate = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("1.5000"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreateClientRequest req = new CreateClientRequest(
                    DocumentType.DNI, "99887766", "Ana", "Lopez", "999111222", null, "ana.lopez", highRate);
            when(clientCreditService.createClient(any())).thenThrow(
                    new BusinessRuleViolationException("BCRP_COMPENSATORY_CAP_EXCEEDED", "Supera tope BCRP."));

            // Act
            var badReq = mockMvc.perform(post("/api/store/clients")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var capReq = mockMvc.perform(post("/api/store/clients")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            badReq.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            capReq.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("BCRP_COMPENSATORY_CAP_EXCEEDED"));
        }

        /**
         * Verifies invalid phone, person name with digits, invalid CE/DNI, and invalid username return HTTP 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidPhoneNameDocumentAndUsernameWith400() throws Exception {
            // Arrange
            CreditConditionInputDto cond = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);

            CreateClientRequest badPhone = new CreateClientRequest(
                    DocumentType.DNI, "72819043", "Maria", "Mendoza", "+51 987 654 321sasd",
                    "Av. Lima", "maria.mendoza", cond);
            CreateClientRequest badName = new CreateClientRequest(
                    DocumentType.DNI, "72819043", "Maria123", "Mendoza", "+51 987 654 321",
                    "Av. Lima", "maria.mendoza", cond);
            CreateClientRequest badCe = new CreateClientRequest(
                    DocumentType.CE, "12345", "María José", "O'Connor-Pérez", "987654321",
                    "Av. Lima", "maria.jose", cond);
            CreateClientRequest badDni = new CreateClientRequest(
                    DocumentType.DNI, "1234", "María", "Mendoza", "987654321",
                    "Av. Lima", "maria.mendoza", cond);
            CreateClientRequest badUsername = new CreateClientRequest(
                    DocumentType.DNI, "72819043", "Maria", "Mendoza", "987654321",
                    "Av. Lima", "maria mendoza!", cond);
            UpdateClientRequest badUpdatePhone = new UpdateClientRequest(
                    "María", "Mendoza", "+51 987 654 321sasd", "Av. Lima", cond);

            // Act & Assert
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badPhone)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badName)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badCe)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badDni)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/clients")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badUsername)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(put("/api/store/clients/" + UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badUpdatePhone)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    /**
     * Neutral-path tests verifying query alias q and constructor null check.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies alias param q works when search is absent and null service throws.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void usesQueryAliasQAndRejectsNullService() throws Exception {
            // Arrange
            when(clientCreditService.listClients("CLI-001", null)).thenReturn(List.of());

            // Act
            var res = mockMvc.perform(get("/api/store/clients").param("q", "CLI-001"));
            Throwable nullThrown = catchThrowable(() -> new ClientCreditController(null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
