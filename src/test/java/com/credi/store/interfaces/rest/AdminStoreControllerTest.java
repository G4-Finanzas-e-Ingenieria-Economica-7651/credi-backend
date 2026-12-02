package com.credi.store.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.domain.model.UserStatus;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.AdminStoreService;
import com.credi.store.application.StoreAffiliationService;
import com.credi.store.application.dto.ApproveAffiliationResponse;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.RejectAffiliationRequest;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.StoreListResponse;
import com.credi.store.application.dto.StoreSummaryResponse;
import com.credi.store.application.dto.UpdateStoreStatusRequest;
import com.credi.store.domain.model.AffiliationStatus;
import com.credi.store.domain.model.StoreStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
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
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link AdminStoreController}.
 */
@ExtendWith(MockitoExtension.class)
class AdminStoreControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AdminStoreService adminStoreService;

    @Mock
    private StoreAffiliationService storeAffiliationService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminStoreController(adminStoreService, storeAffiliationService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for store listing, onboarding, deactivation, reactivation, and status updates.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies all five endpoints on AdminStoreController succeed with expected HTTP codes.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listCreateDeactivateReactivateAndUpdateStatusSucceed() throws Exception {
            // Arrange
            UUID storeId = UUID.randomUUID();
            StoreSummaryResponse active = new StoreSummaryResponse(
                    storeId, "20512345678", "Bodega SAC", "Bodega", "Bodega",
                    "Av. Lima", "987654321", "admin@bodega.pe", StoreStatus.ACTIVA,
                    null, LocalDateTime.of(2026, 8, 1, 8, 0));
            StoreSummaryResponse inactive = new StoreSummaryResponse(
                    storeId, "20512345678", "Bodega SAC", "Bodega", "Bodega",
                    "Av. Lima", "987654321", "admin@bodega.pe", StoreStatus.INACTIVA,
                    LocalDate.of(2026, 11, 10), active.createdAt());
            AdminUserSummaryResponse adminUser = new AdminUserSummaryResponse(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, "Bodega",
                    "admin@bodega.pe", "Jose", UserStatus.ACTIVO, active.createdAt());
            CreateStoreRequest createReq = new CreateStoreRequest(
                    "20512345678", "Bodega SAC", "Bodega", "Bodega",
                    "Av. Lima", "987654321", "admin@bodega.pe", "Jose");

            when(adminStoreService.listStores(StoreStatus.ACTIVA, "bodega"))
                    .thenReturn(new StoreListResponse(List.of(active), 1L, 0L));
            when(adminStoreService.createStore(any()))
                    .thenReturn(new CreateStoreResponse(active, adminUser, "Temp#2026"));
            when(adminStoreService.updateStoreStatus(storeId, StoreStatus.INACTIVA)).thenReturn(inactive);
            when(adminStoreService.updateStoreStatus(storeId, StoreStatus.ACTIVA)).thenReturn(active);

            // Act
            var listRes = mockMvc.perform(get("/api/admin/stores")
                    .param("status", "ACTIVA")
                    .param("search", "bodega"));
            var createRes = mockMvc.perform(post("/api/admin/stores")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(createReq)));
            var deactRes = mockMvc.perform(patch("/api/admin/stores/" + storeId + "/deactivate"));
            var reactRes = mockMvc.perform(patch("/api/admin/stores/" + storeId + "/reactivate"));
            var statusRes = mockMvc.perform(patch("/api/admin/stores/" + storeId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new UpdateStoreStatusRequest(StoreStatus.INACTIVA))));

            // Assert
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$.activeCount").value(1));
            createRes.andExpect(status().isCreated()).andExpect(jsonPath("$.temporaryPassword").value("Temp#2026"));
            deactRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVA"));
            reactRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVA"));
            statusRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVA"));
        }

        /**
         * Verifies affiliation listing, approval, and rejection endpoints on AdminStoreController.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listApproveAndRejectAffiliationsSucceed() throws Exception {
            // Arrange
            UUID affId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            StoreAffiliationStatusResponse pending = new StoreAffiliationStatusResponse(
                    affId, "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                    "Abarrotes", "Av. Sol 123", "987654321", "Ana Torres", "ana@sol.pe",
                    AffiliationStatus.PENDIENTE_REVISION, true, null, 24,
                    LocalDateTime.of(2026, 11, 10, 9, 0), null, null);
            ApproveAffiliationResponse approved = new ApproveAffiliationResponse(
                    affId, "AFI-2026-AB12", storeId, "Bodega Sol", "ana@sol.pe",
                    "Temp#2026", AffiliationStatus.APROBADA);
            StoreAffiliationStatusResponse rejected = new StoreAffiliationStatusResponse(
                    affId, "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                    "Abarrotes", "Av. Sol 123", "987654321", "Ana Torres", "ana@sol.pe",
                    AffiliationStatus.RECHAZADA, true, "RUC observado", 24,
                    pending.createdAt(), LocalDateTime.of(2026, 11, 10, 10, 0), null);

            when(storeAffiliationService.listAffiliations()).thenReturn(List.of(pending));
            when(storeAffiliationService.approveAffiliation(affId)).thenReturn(approved);
            when(storeAffiliationService.rejectAffiliation(affId, new RejectAffiliationRequest("RUC observado")))
                    .thenReturn(rejected);

            // Act
            var listAffRes = mockMvc.perform(get("/api/admin/stores/affiliations"));
            var approveRes = mockMvc.perform(post("/api/admin/stores/affiliations/" + affId + "/approve"));
            var rejectRes = mockMvc.perform(post("/api/admin/stores/affiliations/" + affId + "/reject")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"reason\":\"RUC observado\"}"));

            // Assert
            listAffRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].trackingCode").value("AFI-2026-AB12"));
            approveRes.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("APROBADA"))
                    .andExpect(jsonPath("$.temporaryPassword").value("Temp#2026"));
            rejectRes.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECHAZADA"));
        }
    }

    /**
     * Error-path tests for RUC validation and duplicate RUC conflict responses.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid RUC format returns 400 and duplicate RUC returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidRucAndDuplicateRuc() throws Exception {
            // Arrange
            CreateStoreRequest badRuc = new CreateStoreRequest(
                    "123", "Bodega", "Bodega", "Bodega", "Av. Lima", "999", "a@b.pe", "Jose");
            CreateStoreRequest dupRuc = new CreateStoreRequest(
                    "10459281731", "Bodega", "Bodega", "Bodega", "Av. Lima", "987654321", "a@b.pe", "Jose");
            CreateStoreRequest badPhone = new CreateStoreRequest(
                    "20512345678", "Bodega", "Bodega", "Bodega", "Av. Lima",
                    "+51 987 654 321sasd", "a@b.pe", "Jose");
            when(adminStoreService.createStore(any()))
                    .thenThrow(new BusinessRuleViolationException("DUPLICATE_RUC", "RUC duplicado"));

            // Act
            var badRes = mockMvc.perform(post("/api/admin/stores")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badRuc)));
            var dupRes = mockMvc.perform(post("/api/admin/stores")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(dupRuc)));
            var badPhoneRes = mockMvc.perform(post("/api/admin/stores")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badPhone)));

            // Assert
            badRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            dupRes.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DUPLICATE_RUC"));
            badPhoneRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    /**
     * Neutral-path tests verifying query alias q and null service guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies alias q filters stores when search is omitted and constructor rejects null.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void usesQueryAliasQAndRejectsNullService() throws Exception {
            // Arrange
            when(adminStoreService.listStores(null, "Don")).thenReturn(new StoreListResponse(List.of(), 0L, 0L));

            // Act
            var res = mockMvc.perform(get("/api/admin/stores").param("q", "Don"));
            Throwable nullThrown = catchThrowable(() -> new AdminStoreController(null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
