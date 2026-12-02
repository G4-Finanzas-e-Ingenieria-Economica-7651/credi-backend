package com.credi.store.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.StoreAffiliationService;
import com.credi.store.application.dto.CreateStoreAffiliationRequest;
import com.credi.store.application.dto.CreateStoreAffiliationResponse;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.VerifyAffiliationRequest;
import com.credi.store.domain.model.AffiliationStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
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
 * REST controller tests for {@link PublicAffiliationController}.
 */
@ExtendWith(MockitoExtension.class)
class PublicAffiliationControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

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
        mockMvc = MockMvcBuilders.standaloneSetup(new PublicAffiliationController(storeAffiliationService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for public affiliation submission, OTP verification, and status lookup.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies POST /api/public/affiliations, POST verify, and GET status return expected payloads.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void submitVerifyAndLookupAffiliationSucceed() throws Exception {
            // Arrange
            CreateStoreAffiliationRequest req = new CreateStoreAffiliationRequest(
                    "20512345678", "Bodega Sol SAC", "Bodega Sol", "Abarrotes",
                    "Av. Sol 123", "987654321", "Ana Torres", "70123456", "ana@sol.pe");
            CreateStoreAffiliationResponse created = new CreateStoreAffiliationResponse(
                    "AFI-2026-AB12", AffiliationStatus.PENDIENTE_VERIFICACION, "123456",
                    "Solicitud registrada.", 24, LocalDateTime.of(2026, 11, 10, 10, 0));
            StoreAffiliationStatusResponse statusDto = new StoreAffiliationStatusResponse(
                    UUID.randomUUID(), "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                    "Abarrotes", "Av. Sol 123", "987654321", "Ana Torres", "ana@sol.pe",
                    AffiliationStatus.PENDIENTE_REVISION, true, null, 24,
                    LocalDateTime.of(2026, 11, 10, 10, 0), null, null);

            when(storeAffiliationService.submitAffiliation(any())).thenReturn(created);
            when(storeAffiliationService.verifyAffiliation(eq("AFI-2026-AB12"),
                    eq(new VerifyAffiliationRequest("123456")))).thenReturn(statusDto);
            when(storeAffiliationService.getAffiliationStatus("AFI-2026-AB12")).thenReturn(statusDto);

        // Act
        var createRes = mockMvc.perform(post("/api/public/affiliations")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)));
        var verifyRes = mockMvc.perform(post("/api/public/affiliations/AFI-2026-AB12/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"123456\"}"));
        var lookupRes = mockMvc.perform(get("/api/public/affiliations/AFI-2026-AB12"));

        // Assert
        createRes.andExpect(status().isCreated())
                .andExpect(jsonPath("$.trackingCode").value("AFI-2026-AB12"))
                .andExpect(jsonPath("$.demoVerificationCode").value("123456"));
        verifyRes.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDIENTE_REVISION"))
                .andExpect(jsonPath("$.verified").value(true));
        lookupRes.andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingCode").value("AFI-2026-AB12"));
    }

    /**
     * Verifies POST /api/public/affiliations/{trackingCode}/resend-code rotates demoVerificationCode.
     *
     * @throws Exception if MockMvc invocation fails
     */
    @Test
    void resendVerificationCodeReturnsRotatedOtp() throws Exception {
        // Arrange
        StoreAffiliationStatusResponse resent = new StoreAffiliationStatusResponse(
                UUID.randomUUID(), "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                "Abarrotes", "Av. Sol 123", "987654321", "Ana Torres", "ana@sol.pe",
                AffiliationStatus.PENDIENTE_VERIFICACION, false, null, 24,
                LocalDateTime.of(2026, 11, 10, 10, 0), null, null,
                "654321", "Nuevo código de verificación generado.");
        when(storeAffiliationService.resendVerificationCode("AFI-2026-AB12")).thenReturn(resent);

        // Act
        var res = mockMvc.perform(post("/api/public/affiliations/AFI-2026-AB12/resend-code"));

        // Assert
        res.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDIENTE_VERIFICACION"))
                .andExpect(jsonPath("$.demoVerificationCode").value("654321"));
    }
}

    /**
     * Error-path tests for validation failures, wrong verification codes, and missing tracking codes.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid RUC/DNI returns 400, wrong OTP returns 422, and unknown tracking code returns 404.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidPayloadWrongOtpAndUnknownTrackingCode() throws Exception {
            // Arrange
            CreateStoreAffiliationRequest invalidReq = new CreateStoreAffiliationRequest(
                    "123", "Bodega", "Bodega", "Abarrotes", "Av 1", "999", "Ana", "123", "bad-email");
            when(storeAffiliationService.verifyAffiliation(eq("AFI-2026-AB12"),
                    eq(new VerifyAffiliationRequest("000000"))))
                    .thenThrow(new BusinessRuleViolationException("INVALID_VERIFICATION_CODE", "Codigo invalido"));
            when(storeAffiliationService.getAffiliationStatus("AFI-2026-NONE"))
                    .thenThrow(new ResourceNotFoundException("No encontrado"));

            // Act
            var badPayloadRes = mockMvc.perform(post("/api/public/affiliations")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(invalidReq)));
            var wrongOtpRes = mockMvc.perform(post("/api/public/affiliations/AFI-2026-AB12/verify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"code\":\"000000\"}"));
            var notFoundRes = mockMvc.perform(get("/api/public/affiliations/AFI-2026-NONE"));

            // Assert
            badPayloadRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            wrongOtpRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
            notFoundRes.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        /**
         * Verifies invalid phone (+51 987 654 321sasd) and owner name with digits (Maria123) fail with HTTP 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidPhoneAndOwnerNameWith400() throws Exception {
            // Arrange
            CreateStoreAffiliationRequest badPhone = new CreateStoreAffiliationRequest(
                    "20512345678", "Bodega Sol SAC", "Bodega Sol", "Abarrotes",
                    "Av. Sol 123", "+51 987 654 321sasd", "Ana Torres", "70123456", "ana@sol.pe");
            CreateStoreAffiliationRequest badOwner = new CreateStoreAffiliationRequest(
                    "20512345678", "Bodega Sol SAC", "Bodega Sol", "Abarrotes",
                    "Av. Sol 123", "01 4455667", "Maria123", "70123456", "ana@sol.pe");

            // Act & Assert
            mockMvc.perform(post("/api/public/affiliations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badPhone)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/public/affiliations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badOwner)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }

        /**
         * Verifies excessive public tracking lookups return HTTP 429 TOO_MANY_REQUESTS with Retry-After.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rateLimitsExcessivePublicLookupRequests() throws Exception {
            // Arrange
            LoginRateLimiter strictLimiter = new LoginRateLimiter(FIXED_CLOCK, 5, 15, 1, 60);
            MockMvc strictMvc = MockMvcBuilders
                    .standaloneSetup(new PublicAffiliationController(storeAffiliationService, strictLimiter))
                    .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                    .build();
            StoreAffiliationStatusResponse statusDto = new StoreAffiliationStatusResponse(
                    UUID.randomUUID(), "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                    "Abarrotes", "Av. Sol 123", "987654321", "Ana Torres", "ana@sol.pe",
                    AffiliationStatus.PENDIENTE_REVISION, true, null, 24,
                    LocalDateTime.of(2026, 11, 10, 10, 0), null, null);
            when(storeAffiliationService.getAffiliationStatus("AFI-2026-AB12")).thenReturn(statusDto);

            // Act
            var firstRes = strictMvc.perform(get("/api/public/affiliations/AFI-2026-AB12"));
            var secondRes = strictMvc.perform(get("/api/public/affiliations/AFI-2026-AB12"));

            // Assert
            firstRes.andExpect(status().isOk());
            secondRes.andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        }
    }

    /**
     * Neutral-path tests verifying null service constructor guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies constructor rejects null StoreAffiliationService.
         */
        @Test
        void rejectsNullServiceDependency() {
            // Arrange
            StoreAffiliationService missing = null;

            // Act
            Throwable thrown = catchThrowable(() -> new PublicAffiliationController(missing));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }
}
