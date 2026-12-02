package com.credi.iam.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.application.AccountSelfService;
import com.credi.iam.application.dto.AccountProfileResponse;
import com.credi.iam.application.dto.DeactivationRequestPayload;
import com.credi.iam.application.dto.DeactivationRequestResponse;
import com.credi.iam.application.dto.UpdateAccountProfileRequest;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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
 * REST controller tests for {@link AccountSelfServiceController}.
 */
@ExtendWith(MockitoExtension.class)
class AccountSelfServiceControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AccountSelfService accountSelfService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AccountSelfServiceController(accountSelfService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for GET/PUT /api/account/me and POST /api/account/me/deactivation-request.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies profile lookup, contact update, and closure request submission return HTTP 200.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void getUpdateAndRequestDeactivationSucceed() throws Exception {
            // Arrange
            AccountProfileResponse profile = new AccountProfileResponse(
                    UUID.randomUUID(), "CLIENTE", "carlos.ramos", "Carlos Ramos", "carlos.ramos",
                    "987654321", "Av. Lima 123", "Bodega Don Jose", "41526374",
                    BigDecimal.ZERO, "PEN", true, null, null, "Ley N. 29733");
            when(accountSelfService.getMyProfile()).thenReturn(profile);
            when(accountSelfService.updateMyProfile(any(UpdateAccountProfileRequest.class))).thenReturn(profile);
            when(accountSelfService.requestAccountClosure(any(DeactivationRequestPayload.class)))
                    .thenReturn(new DeactivationRequestResponse(
                            "SOL-2026-BAJ1", AccountRequestStatus.PENDIENTE, 24, "Registrada."));

            // Act
            var getRes = mockMvc.perform(get("/api/account/me"));
            var putRes = mockMvc.perform(put("/api/account/me")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(
                            new UpdateAccountProfileRequest("Carlos Ramos", "987654321", "Av. Lima 123"))));
            var postRes = mockMvc.perform(post("/api/account/me/deactivation-request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new DeactivationRequestPayload("Cambio de tienda"))));

            // Assert
            getRes.andExpect(status().isOk()).andExpect(jsonPath("$.canRequestClosure").value(true));
            putRes.andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Carlos Ramos"));
            postRes.andExpect(status().isOk()).andExpect(jsonPath("$.trackingCode").value("SOL-2026-BAJ1"));
        }
    }

    /**
     * Error-path tests for validation failures and debt-blocked closure requests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies blank update returns 400 and blocked closure returns 422 PENDING_OBLIGATIONS_BLOCK_CLOSURE.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsBlankProfileFieldsAndBlockedClosure() throws Exception {
            // Arrange
            when(accountSelfService.requestAccountClosure(any()))
                    .thenThrow(new BusinessRuleViolationException(
                            "PENDING_OBLIGATIONS_BLOCK_CLOSURE", "Tienes obligaciones pendientes."));

            // Act
            var invalidPutRes = mockMvc.perform(put("/api/account/me")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"fullName\":\"\",\"phone\":\"\",\"address\":\"\"}"));
            var blockedPostRes = mockMvc.perform(post("/api/account/me/deactivation-request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reason\":\"Cerrar cuenta\"}"));

            // Assert
            invalidPutRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            blockedPostRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PENDING_OBLIGATIONS_BLOCK_CLOSURE"));
        }

        /**
         * Verifies invalid phone and person name in profile update return HTTP 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidProfilePhoneAndNameWith400() throws Exception {
            // Arrange
            UpdateAccountProfileRequest badPhone = new UpdateAccountProfileRequest(
                    "Carlos Ramos", "+51 987 654 321sasd", "Av. Lima 123");
            UpdateAccountProfileRequest badName = new UpdateAccountProfileRequest(
                    "Maria123", "987654321", "Av. Lima 123");

            // Act & Assert
            mockMvc.perform(put("/api/account/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badPhone)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(put("/api/account/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badName)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    /**
     * Neutral-path tests verifying null service constructor guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies constructor rejects null AccountSelfService.
         */
        @Test
        void rejectsNullAccountSelfService() {
            // Arrange
            AccountSelfService missing = null;

            // Act
            Throwable thrown = catchThrowable(() -> new AccountSelfServiceController(missing));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }
}
