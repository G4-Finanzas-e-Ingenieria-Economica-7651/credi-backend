package com.credi.iam.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.application.AdminUserService;
import com.credi.iam.application.dto.AdminAccountRequestResponse;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.application.dto.ResetPasswordResponse;
import com.credi.iam.application.dto.ResolveAccountRequestPayload;
import com.credi.iam.application.dto.UpdateUserStatusRequest;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.UserStatus;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link AdminUserController}.
 */
@ExtendWith(MockitoExtension.class)
class AdminUserControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AdminUserService adminUserService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminUserController(adminUserService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for listing users, updating status, and resetting temporary passwords.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/admin/users, PATCH status, and POST reset-password endpoints.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listUpdateStatusAndResetPasswordSucceed() throws Exception {
            // Arrange
            UUID userId = UUID.randomUUID();
            AdminUserSummaryResponse dto = new AdminUserSummaryResponse(
                    userId, "ADMIN_NEGOCIO", UUID.randomUUID(), "Bodega",
                    "admin@bodega.pe", "Jose", UserStatus.ACTIVO, LocalDateTime.of(2026, 8, 1, 8, 0));
            AdminUserSummaryResponse blocked = new AdminUserSummaryResponse(
                    userId, "ADMIN_NEGOCIO", dto.storeId(), "Bodega",
                    "admin@bodega.pe", "Jose", UserStatus.BLOQUEADO, dto.createdAt());
            when(adminUserService.listUsers("ADMIN_NEGOCIO", UserStatus.ACTIVO, "jose", 0, 30))
                    .thenReturn(new AdminUserService.PagedUsersResult(List.of(dto), 1L, 0, 30, 1));
            when(adminUserService.updateUserStatus(userId, UserStatus.BLOQUEADO)).thenReturn(blocked);
            when(adminUserService.resetPassword(userId)).thenReturn(new ResetPasswordResponse("TempPass#2026"));

            // Act
            var listRes = mockMvc.perform(get("/api/admin/users")
                    .param("role", "ADMIN_NEGOCIO")
                    .param("status", "ACTIVO")
                    .param("search", "jose"));
            var patchRes = mockMvc.perform(patch("/api/admin/users/" + userId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.BLOQUEADO))));
            var resetRes = mockMvc.perform(post("/api/admin/users/" + userId + "/reset-password"));

            // Assert
            listRes.andExpect(status().isOk())
                    .andExpect(header().string("X-Total-Count", "1"))
                    .andExpect(header().string("X-Page", "0"))
                    .andExpect(header().string("X-Page-Size", "30"))
                    .andExpect(header().string("X-Total-Pages", "1"))
                    .andExpect(jsonPath("$[0].email").value("admin@bodega.pe"));
            patchRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("BLOQUEADO"));
            resetRes.andExpect(status().isOk()).andExpect(jsonPath("$.temporaryPassword").value("TempPass#2026"));
        }

        /**
         * Verifies GET /api/admin/users/requests and POST /api/admin/users/requests/{id}/resolve succeed.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listAndResolveAccountRequestsSucceed() throws Exception {
            // Arrange
            UUID reqId = UUID.randomUUID();
            AdminAccountRequestResponse pending = new AdminAccountRequestResponse(
                    reqId, "SOL-2026-AB12", AccountRequestType.BAJA_CUENTA, "maria@credi.pe",
                    UUID.randomUUID(), "Maria", UUID.randomUUID(), "Bodega",
                    "Cierre de cuenta", BigDecimal.ZERO, AccountRequestStatus.PENDIENTE,
                    "soporte@credi.pe", 24, null, LocalDateTime.of(2026, 11, 10, 9, 0), null);
            AdminAccountRequestResponse resolved = new AdminAccountRequestResponse(
                    reqId, "SOL-2026-AB12", AccountRequestType.BAJA_CUENTA, "maria@credi.pe",
                    pending.userId(), "Maria", pending.storeId(), "Bodega",
                    "Cierre de cuenta", BigDecimal.ZERO, AccountRequestStatus.ATENDIDA,
                    "soporte@credi.pe", 24, "Cuenta cerrada", pending.createdAt(),
                    LocalDateTime.of(2026, 11, 10, 10, 0));
            when(adminUserService.listAccountRequests(AccountRequestType.BAJA_CUENTA, AccountRequestStatus.PENDIENTE))
                    .thenReturn(List.of(pending));
            when(adminUserService.resolveAccountRequest(eq(reqId), eq(
                    new ResolveAccountRequestPayload(AccountRequestStatus.ATENDIDA, "Cuenta cerrada"))))
                    .thenReturn(resolved);

            // Act
            var listReqRes = mockMvc.perform(get("/api/admin/users/requests")
                    .param("type", "BAJA_CUENTA")
                    .param("status", "PENDIENTE"));
            var resolveRes = mockMvc.perform(post("/api/admin/users/requests/" + reqId + "/resolve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"ATENDIDA\",\"resolutionNote\":\"Cuenta cerrada\"}"));

            // Assert
            listReqRes.andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].trackingCode").value("SOL-2026-AB12"))
                    .andExpect(jsonPath("$[0].currency").value("PEN"));
            resolveRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ATENDIDA"));
        }
    }

    /**
     * Error-path tests for null status validation and self-lockout domain errors.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies null status payload returns 400 and self-lockout returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsMissingStatusAndSelfLockout() throws Exception {
            // Arrange
            UUID userId = UUID.randomUUID();
            when(adminUserService.updateUserStatus(eq(userId), eq(UserStatus.INACTIVO)))
                    .thenThrow(new BusinessRuleViolationException("SELF_LOCKOUT_FORBIDDEN", "No puedes"));

            // Act
            var invalidRes = mockMvc.perform(patch("/api/admin/users/" + userId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var ruleRes = mockMvc.perform(patch("/api/admin/users/" + userId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"INACTIVO\"}"));

            // Assert
            invalidRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            ruleRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SELF_LOCKOUT_FORBIDDEN"));
        }
    }

    /**
     * Neutral-path tests verifying alias 'q' parameter and null service rejection.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies alias query param q works when search is absent and constructor rejects null service.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void usesQueryAliasQWhenSearchOmittedAndRejectsNullService() throws Exception {
            // Arrange
            when(adminUserService.listUsers(null, null, "maria", 1, 15))
                    .thenReturn(new AdminUserService.PagedUsersResult(List.of(), 0L, 1, 15, 0));

            // Act
            var res = mockMvc.perform(get("/api/admin/users")
                    .param("q", "maria")
                    .param("page", "1")
                    .param("size", "15"));
            Throwable nullThrown = catchThrowable(() -> new AdminUserController(null));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(header().string("X-Total-Count", "0"))
                    .andExpect(header().string("X-Page", "1"))
                    .andExpect(header().string("X-Page-Size", "15"))
                    .andExpect(jsonPath("$").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
