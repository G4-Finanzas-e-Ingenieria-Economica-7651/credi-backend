package com.credi.store.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.domain.model.UserStatus;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.store.application.dto.ApproveAffiliationResponse;
import com.credi.store.application.dto.CreateStoreAffiliationRequest;
import com.credi.store.application.dto.CreateStoreAffiliationResponse;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.RejectAffiliationRequest;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.StoreSummaryResponse;
import com.credi.store.application.dto.VerifyAffiliationRequest;
import com.credi.store.domain.model.AffiliationStatus;
import com.credi.store.domain.model.SolicitudAfiliacionTienda;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.repository.SolicitudAfiliacionTiendaRepository;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link StoreAffiliationService} covering public affiliation submission,
 * duplicate RUC rejection, 6-digit OTP verification, status tracking, and admin review.
 */
@ExtendWith(MockitoExtension.class)
class StoreAffiliationServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SolicitudAfiliacionTiendaRepository affiliationRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private AdminStoreService adminStoreService;
    @Mock
    private AuditLogService auditLogService;

    private StoreAffiliationService service;

    @BeforeEach
    void setUp() {
        service = new StoreAffiliationService(
                affiliationRepository,
                tiendaRepository,
                adminStoreService,
                auditLogService,
                FIXED_CLOCK);
    }

    private CreateStoreAffiliationRequest validRequest() {
        return new CreateStoreAffiliationRequest(
                "20512345678",
                "Bodega Sol SAC",
                "Bodega Sol",
                "Abarrotes",
                "Av. Sol 123",
                "987654321",
                "Ana Torres",
                "70123456",
                "Ana.Torres@Sol.pe");
    }

    private SolicitudAfiliacionTienda buildSolicitud(UUID id, String trackingCode, String otp) {
        SolicitudAfiliacionTienda entity = new SolicitudAfiliacionTienda(
                trackingCode,
                "20512345678",
                "Bodega Sol SAC",
                "Bodega Sol",
                "Abarrotes",
                "Av. Sol 123",
                "987654321",
                "Ana Torres",
                "70123456",
                "ana.torres@sol.pe",
                otp,
                LocalDateTime.now(FIXED_CLOCK));
        ReflectionTestUtils.setField(entity, "idSolicitud", id);
        return entity;
    }

    /**
     * Happy-path tests for submitting, verifying, listing, approving, and rejecting affiliations.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies submitAffiliation generates an AFI-2026 tracking code, 6-digit OTP, and audit log.
         */
        @Test
        void submitAffiliationGeneratesTrackingCodeAndOtp() {
            // Arrange
            when(affiliationRepository.existsByRucAndEstadoIn(eq("20512345678"), any())).thenReturn(false);
            when(tiendaRepository.existsByRuc("20512345678")).thenReturn(false);
            when(affiliationRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(false);
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class))).thenAnswer(inv -> {
                SolicitudAfiliacionTienda s = inv.getArgument(0);
                ReflectionTestUtils.setField(s, "idSolicitud", UUID.randomUUID());
                return s;
            });

            // Act
            CreateStoreAffiliationResponse res = service.submitAffiliation(validRequest());

            // Assert
            assertThat(res.trackingCode()).startsWith("AFI-2026-");
            assertThat(res.trackingCode()).hasSize(17);
            assertThat(res.status()).isEqualTo(AffiliationStatus.PENDIENTE_VERIFICACION);
            assertThat(res.demoVerificationCode()).matches("^[0-9]{6}$");
            assertThat(res.slaHours()).isEqualTo(24);
            verify(auditLogService).log(
                    eq(null), eq(null), eq("SOLICITAR_AFILIACION_TIENDA"),
                    eq("SOLICITUD_AFILIACION_TIENDA"), any(), any());
        }

        /**
         * Verifies valid 6-digit OTP promotes request to PENDIENTE_REVISION and lookup/list return it.
         */
        @Test
        void verifyAffiliationGetStatusAndListAffiliationsSucceed() {
            // Arrange
            UUID affId = UUID.randomUUID();
            SolicitudAfiliacionTienda solicitud = buildSolicitud(affId, "AFI-2026-AB12", "123456");
            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-AB12"))
                    .thenReturn(Optional.of(solicitud));
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class)))
                    .thenAnswer(inv -> inv.getArgument(0));
            when(affiliationRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(solicitud));

            // Act
            StoreAffiliationStatusResponse verified = service.verifyAffiliation(
                    " AFI-2026-AB12 ", new VerifyAffiliationRequest("123456"));
            StoreAffiliationStatusResponse status = service.getAffiliationStatus("AFI-2026-AB12");
            List<StoreAffiliationStatusResponse> all = service.listAffiliations();

            // Assert
            assertThat(verified.status()).isEqualTo(AffiliationStatus.PENDIENTE_REVISION);
            assertThat(verified.verified()).isTrue();
            assertThat(status.ownerEmail()).isEqualTo("ana.torres@sol.pe");
            assertThat(all).hasSize(1);
            verify(auditLogService).log(
                    eq(null), eq(null), eq("VERIFICAR_AFILIACION_TIENDA"),
                    eq("SOLICITUD_AFILIACION_TIENDA"), eq(affId), any());
        }

        /**
         * Verifies approveAffiliation provisions Tienda and ADMIN_NEGOCIO via AdminStoreService.
         */
        @Test
        void approveAffiliationCreatesStoreAdminAndTemporaryPassword() {
            // Arrange
            UUID affId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            SolicitudAfiliacionTienda solicitud = buildSolicitud(affId, "AFI-2026-AB12", "123456");
            solicitud.markVerified();

            StoreSummaryResponse storeSummary = new StoreSummaryResponse(
                    storeId, "20512345678", "Bodega Sol SAC", "Bodega Sol", "Abarrotes",
                    "Av. Sol 123", "987654321", "ana.torres@sol.pe", StoreStatus.ACTIVA,
                    null, LocalDateTime.now(FIXED_CLOCK));
            AdminUserSummaryResponse adminSummary = new AdminUserSummaryResponse(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", storeId, "Bodega Sol",
                    "ana.torres@sol.pe", "Ana Torres", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            CreateStoreResponse created = new CreateStoreResponse(storeSummary, adminSummary, "Temp#2026");

            when(affiliationRepository.findById(affId)).thenReturn(Optional.of(solicitud));
            when(adminStoreService.createStore(any(CreateStoreRequest.class))).thenReturn(created);
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Act
            ApproveAffiliationResponse response = service.approveAffiliation(affId);

            // Assert
            assertThat(response.status()).isEqualTo(AffiliationStatus.APROBADA);
            assertThat(response.storeId()).isEqualTo(storeId);
            assertThat(response.adminEmail()).isEqualTo("ana.torres@sol.pe");
            assertThat(response.temporaryPassword()).isEqualTo("Temp#2026");
            assertThat(solicitud.getIdTiendaCreada()).isEqualTo(storeId);
            verify(auditLogService).logCurrent(
                    eq("APROBAR_AFILIACION_TIENDA"), eq("SOLICITUD_AFILIACION_TIENDA"), eq(affId), any());
        }

        /**
         * Verifies rejectAffiliation marks request RECHAZADA with documented reason and audits action.
         */
        @Test
        void rejectAffiliationMarksRejectedAndAudits() {
            // Arrange
            UUID affId = UUID.randomUUID();
            SolicitudAfiliacionTienda solicitud = buildSolicitud(affId, "AFI-2026-RJ12", "123456");
            solicitud.markVerified();
            when(affiliationRepository.findById(affId)).thenReturn(Optional.of(solicitud));
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Act
            StoreAffiliationStatusResponse rejected = service.rejectAffiliation(
                    affId, new RejectAffiliationRequest(" Documentacion incompleta "));

            // Assert
            assertThat(rejected.status()).isEqualTo(AffiliationStatus.RECHAZADA);
            assertThat(rejected.resolutionNote()).isEqualTo("Documentacion incompleta");
            assertThat(rejected.resolvedAt()).isEqualTo(LocalDateTime.now(FIXED_CLOCK));
            verify(auditLogService).logCurrent(
                    eq("RECHAZAR_AFILIACION_TIENDA"), eq("SOLICITUD_AFILIACION_TIENDA"), eq(affId), any());
        }
    }

    /**
     * Error-path tests for duplicate RUCs, invalid OTPs, unverified approvals, and already-resolved requests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies duplicate RUC against active Tienda or pending affiliation throws RUC_ALREADY_REGISTERED.
         */
        @Test
        void submitAffiliationRejectsDuplicateActiveOrPendingRuc() {
            // Arrange
            when(affiliationRepository.existsByRucAndEstadoIn(eq("20512345678"), any()))
                    .thenReturn(false)
                    .thenReturn(true);
            when(tiendaRepository.existsByRuc("20512345678")).thenReturn(true);

            // Act
            Throwable existingStoreThrown = catchThrowable(() -> service.submitAffiliation(validRequest()));
            Throwable pendingReqThrown = catchThrowable(() -> service.submitAffiliation(validRequest()));

            // Assert
            assertThat(existingStoreThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "RUC_ALREADY_REGISTERED");
            assertThat(pendingReqThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "RUC_ALREADY_REGISTERED");
        }

        /**
         * Verifies wrong OTP code throws INVALID_VERIFICATION_CODE and resolved request rejects verification.
         */
        @Test
        void verifyAffiliationRejectsWrongOtpAndAlreadyResolvedRequest() {
            // Arrange
            UUID id1 = UUID.randomUUID();
            UUID id2 = UUID.randomUUID();
            SolicitudAfiliacionTienda pending = buildSolicitud(id1, "AFI-2026-0001", "654321");
            SolicitudAfiliacionTienda approved = buildSolicitud(id2, "AFI-2026-0002", "111111");
            approved.approve(UUID.randomUUID(), LocalDateTime.now(FIXED_CLOCK));

            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-0001"))
                    .thenReturn(Optional.of(pending));
            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-0002"))
                    .thenReturn(Optional.of(approved));
            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-MISSING"))
                    .thenReturn(Optional.empty());

            // Act
            Throwable wrongOtpThrown = catchThrowable(() -> service.verifyAffiliation(
                    "AFI-2026-0001", new VerifyAffiliationRequest("000000")));
            Throwable resolvedThrown = catchThrowable(() -> service.verifyAffiliation(
                    "AFI-2026-0002", new VerifyAffiliationRequest("111111")));
            Throwable missingStatusThrown = catchThrowable(() -> service.getAffiliationStatus("AFI-2026-MISSING"));

            // Assert
            assertThat(wrongOtpThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_VERIFICATION_CODE");
            assertThat(resolvedThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "AFFILIATION_ALREADY_RESOLVED");
            assertThat(missingStatusThrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies approve rejects unverified requests and reject rejects already resolved requests.
         */
        @Test
        void approveAndRejectEnforceLifecyclePreconditionsAndNotFound() {
            // Arrange
            UUID unverifiedId = UUID.randomUUID();
            UUID rejectedId = UUID.randomUUID();
            UUID unknownId = UUID.randomUUID();
            SolicitudAfiliacionTienda unverified = buildSolicitud(unverifiedId, "AFI-2026-UNV1", "123456");
            SolicitudAfiliacionTienda alreadyRejected = buildSolicitud(rejectedId, "AFI-2026-REJ1", "123456");
            alreadyRejected.reject("Anterior", LocalDateTime.now(FIXED_CLOCK));

            when(affiliationRepository.findById(unverifiedId)).thenReturn(Optional.of(unverified));
            when(affiliationRepository.findById(rejectedId)).thenReturn(Optional.of(alreadyRejected));
            when(affiliationRepository.findById(unknownId)).thenReturn(Optional.empty());

            // Act
            Throwable approveUnverified = catchThrowable(() -> service.approveAffiliation(unverifiedId));
            Throwable approveMissing = catchThrowable(() -> service.approveAffiliation(unknownId));
            Throwable rejectResolved = catchThrowable(() -> service.rejectAffiliation(
                    rejectedId, new RejectAffiliationRequest("Repetido")));
            Throwable rejectMissing = catchThrowable(() -> service.rejectAffiliation(
                    unknownId, new RejectAffiliationRequest("No existe")));

            // Assert
            assertThat(approveUnverified)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "AFFILIATION_NOT_READY_FOR_APPROVAL");
            assertThat(approveMissing).isInstanceOf(ResourceNotFoundException.class);
            assertThat(rejectResolved)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "AFFILIATION_ALREADY_RESOLVED");
            assertThat(rejectMissing).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral-path tests for tracking-code collision fallback and entity getter parity.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies tracking code generator falls back to UUID suffix after 20 collisions and entity exposes getters.
         */
        @Test
        void submitAffiliationFallsBackOnTrackingCollisionsAndPopulatesEntityFields() {
            // Arrange
            when(affiliationRepository.existsByRucAndEstadoIn(eq("20512345678"), any())).thenReturn(false);
            when(tiendaRepository.existsByRuc("20512345678")).thenReturn(false);
            when(affiliationRepository.existsByCodigoSeguimientoIgnoreCase(any())).thenReturn(true);
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Act
            CreateStoreAffiliationResponse res = service.submitAffiliation(validRequest());
            SolicitudAfiliacionTienda direct = buildSolicitud(UUID.randomUUID(), "AFI-2026-TEST", "123456");

            // Assert
            assertThat(res.trackingCode()).startsWith("AFI-2026-");
            assertThat(res.trackingCode()).hasSize(17);
            assertThat(direct.getDniTitular()).isEqualTo("70123456");
            assertThat(direct.getCodigoVerificacion()).isEqualTo("123456");
        }

        /**
         * Verifies resendVerificationCode rotates 6-digit OTP when pending verification and rejects otherwise.
         */
        @Test
        void resendVerificationCodeRotatesOtpWhenPendingAndRejectsVerifiedRequests() {
            // Arrange
            UUID pendingId = UUID.randomUUID();
            UUID verifiedId = UUID.randomUUID();
            SolicitudAfiliacionTienda pending = buildSolicitud(pendingId, "AFI-2026-PEND1234", "111111");
            SolicitudAfiliacionTienda verified = buildSolicitud(verifiedId, "AFI-2026-VERI1234", "222222");
            verified.markVerified();

            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-PEND1234"))
                    .thenReturn(Optional.of(pending));
            when(affiliationRepository.findByCodigoSeguimientoIgnoreCase("AFI-2026-VERI1234"))
                    .thenReturn(Optional.of(verified));
            when(affiliationRepository.save(any(SolicitudAfiliacionTienda.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Act
            StoreAffiliationStatusResponse resent = service.resendVerificationCode(" AFI-2026-PEND1234 ");
            Throwable notPending = catchThrowable(() -> service.resendVerificationCode("AFI-2026-VERI1234"));

            // Assert
            assertThat(resent.demoVerificationCode()).matches("^[0-9]{6}$");
            assertThat(resent.status()).isEqualTo(AffiliationStatus.PENDIENTE_VERIFICACION);
            assertThat(pending.getCodigoVerificacion()).isEqualTo(resent.demoVerificationCode());
            assertThat(notPending).isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "AFFILIATION_NOT_PENDING_VERIFICATION");
            verify(auditLogService).log(
                    eq(null), eq(null), eq("REENVIAR_CODIGO_AFILIACION"),
                    eq("SOLICITUD_AFILIACION_TIENDA"), eq(pendingId), any());
        }
    }
}
