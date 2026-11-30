package com.credi.iam.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.application.AuthService;
import com.credi.iam.application.dto.AuthSessionResponse;
import com.credi.iam.application.dto.ChangePasswordRequest;
import com.credi.iam.application.dto.ChangePasswordResponse;
import com.credi.iam.application.dto.LoginRequest;
import com.credi.iam.application.dto.RecoverPasswordRequest;
import com.credi.iam.application.dto.RecoverPasswordResponse;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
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
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link AuthController} covering login, session lookup,
 * password recovery, and self-service password rotation.
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying login, /me, recover-request, and change-password endpoints.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies POST /api/auth/login and GET /api/auth/me return session DTOs cleanly.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void loginAndMeReturnSessionPayload() throws Exception {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            AuthSessionResponse session = new AuthSessionResponse(
                    "jwt-token", userId, "ADMIN_NEGOCIO", "Jose Quispe",
                    "admin@donjose.pe", storeId, "Bodega Don Jose", null, null, true);
            LoginRequest request = new LoginRequest("TIENDA", "admin@donjose.pe", "TiendaDonJose2026!", false);
            when(authService.login(any(), any())).thenReturn(session);
            when(authService.getCurrentUser()).thenReturn(session);

            // Act
            var loginRes = mockMvc.perform(post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)));
            var meRes = mockMvc.perform(get("/api/auth/me"));

            // Assert
            loginRes.andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").value("jwt-token"))
                    .andExpect(jsonPath("$.role").value("ADMIN_NEGOCIO"))
                    .andExpect(jsonPath("$.mustChangePassword").value(true));
            meRes.andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value("admin@donjose.pe"))
                    .andExpect(jsonPath("$.mustChangePassword").value(true));
        }

        /**
         * Verifies POST /api/auth/change-password accepts strong password requests.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void changePasswordReturnsConfirmationMessage() throws Exception {
            // Arrange
            ChangePasswordRequest req = new ChangePasswordRequest("OldPass1!", "NewStrongPass2@");
            when(authService.changePassword(any())).thenReturn(
                    new ChangePasswordResponse("Tu contraseña se actualizó correctamente."));

            // Act
            var res = mockMvc.perform(post("/api/auth/change-password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Tu contraseña se actualizó correctamente."));
        }
    }

    /**
     * Error-path tests verifying bean validation (400), invalid credentials (401), and weak passwords.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies weak newPassword fails validation (400) and invalid login returns 401.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsWeakNewPasswordAndInvalidLoginCredentials() throws Exception {
            // Arrange
            ChangePasswordRequest weakReq = new ChangePasswordRequest("OldPass1!", "weak");
            LoginRequest badLogin = new LoginRequest("TIENDA", "admin@donjose.pe", "wrong", false);
            when(authService.login(any(), any())).thenThrow(new BadCredentialsException("Credenciales inválidas."));

            // Act
            var weakRes = mockMvc.perform(post("/api/auth/change-password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(weakReq)));
            var badLoginRes = mockMvc.perform(post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badLogin)));

            // Assert
            weakRes.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            badLoginRes.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
        }

        /**
         * Verifies rate-limited login returns HTTP 429 TOO_MANY_REQUESTS with Retry-After and
         * unknown JSON properties return HTTP 400 naming the unknown property.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsRateLimitedLoginAndUnknownJsonProperties() throws Exception {
            // Arrange
            LoginRequest lockedReq = new LoginRequest("TIENDA", "locked@donjose.pe", "wrong", false);
            when(authService.login(any(), any()))
                    .thenThrow(new TooManyRequestsException("Demasiados intentos.", 900L));

            // Act
            var rateLimitRes = mockMvc.perform(post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(lockedReq)));
            var unknownFieldRes = mockMvc.perform(post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"profile\":\"TIENDA\",\"identifier\":\"a@b.pe\","
                            + "\"password\":\"123\",\"extra\":\"x\"}"));

            // Assert
            rateLimitRes.andExpect(status().isTooManyRequests())
                    .andExpect(header().string("Retry-After", "900"))
                    .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
            unknownFieldRes.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                    .andExpect(jsonPath("$.message").value("Unknown property 'extra' is not allowed."));
        }

        /**
         * Verifies wrong current password on change-password maps to HTTP 422 without 401 logout.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsWrongCurrentPasswordWithUnprocessableEntity() throws Exception {
            // Arrange
            ChangePasswordRequest req = new ChangePasswordRequest("WrongPass1!", "NewStrongPass2@");
            when(authService.changePassword(any())).thenThrow(
                    new BusinessRuleViolationException("INVALID_CURRENT_PASSWORD", "Actual incorrecta."));

            // Act
            var res = mockMvc.perform(post("/api/auth/change-password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            res.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        }
    }

    /**
     * Neutral-path tests verifying password recovery endpoint and null constructor guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies POST /api/auth/recover-request succeeds and null AuthService is rejected.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void recoverRequestReturnsGuidanceAndNullServiceThrows() throws Exception {
            // Arrange
            RecoverPasswordRequest recoverReq = new RecoverPasswordRequest("maria.mendoza", "CLIENTE");
            when(authService.requestPasswordRecovery(any()))
                    .thenReturn(new RecoverPasswordResponse("Solicitud registrada.", "Nota soporte."));

            // Act
            var res = mockMvc.perform(post("/api/auth/recover-request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(recoverReq)));
            Throwable nullThrown = catchThrowable(() -> new AuthController(null));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Solicitud registrada."));
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
