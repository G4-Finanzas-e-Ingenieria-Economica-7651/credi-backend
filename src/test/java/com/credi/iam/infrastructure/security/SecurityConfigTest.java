package com.credi.iam.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.audit.interfaces.rest.AdminAuditController;
import com.credi.billing.interfaces.rest.AccountStatementController;
import com.credi.billing.interfaces.rest.CollectionController;
import com.credi.billing.interfaces.rest.CutOffController;
import com.credi.billing.interfaces.rest.PaymentController;
import com.credi.credit.interfaces.rest.ClientCreditController;
import com.credi.credit.interfaces.rest.ClientPortalController;
import com.credi.credit.interfaces.rest.PurchaseController;
import com.credi.credit.interfaces.rest.SimulationController;
import com.credi.iam.application.AccountSelfService;
import com.credi.iam.application.AuthService;
import com.credi.iam.application.dto.AccountProfileResponse;
import com.credi.iam.application.dto.ChangePasswordResponse;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.interfaces.rest.AccountSelfServiceController;
import com.credi.iam.interfaces.rest.AdminUserController;
import com.credi.iam.interfaces.rest.AuthController;
import com.credi.iam.interfaces.rest.HealthController;
import com.credi.iam.interfaces.rest.PublicAccountRequestController;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.shared.infrastructure.config.JacksonConfig;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.ProductCatalogService;
import com.credi.store.application.RateCapService;
import com.credi.store.application.StockImageSearchService;
import com.credi.store.application.StoreAffiliationService;
import com.credi.store.application.dto.ActiveRateCapSummaryResponse;
import com.credi.store.application.dto.StockImageSuggestionResponse;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.domain.model.AffiliationStatus;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import com.credi.store.interfaces.rest.AdminRateCapController;
import com.credi.store.interfaces.rest.AdminStoreController;
import com.credi.store.interfaces.rest.ProductCatalogController;
import com.credi.store.interfaces.rest.PublicAffiliationController;
import com.credi.store.interfaces.rest.RateCapController;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * WebMvc security integration tests for {@link SecurityConfig} verifying RBAC rules,
 * JWT filter entry points, CORS configuration, and BCrypt password encoding.
 */
@WebMvcTest(
        controllers = {
                HealthController.class,
                AuthController.class,
                ProductCatalogController.class,
                RateCapController.class,
                PublicAffiliationController.class,
                PublicAccountRequestController.class,
                AccountSelfServiceController.class
        },
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = {
                        AdminAuditController.class,
                        AdminRateCapController.class,
                        AdminStoreController.class,
                        AdminUserController.class,
                        ClientCreditController.class,
                        PurchaseController.class,
                        SimulationController.class,
                        ClientPortalController.class,
                        AccountStatementController.class,
                        CollectionController.class,
                        CutOffController.class,
                        PaymentController.class
                }))
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        LoginRateLimiter.class,
        GlobalExceptionHandler.class,
        ClockConfig.class,
        JacksonConfig.class
})
@TestPropertySource(properties = {
        "credi.clock.fixed-instant=2026-11-10T10:00:00",
        "credi.cors.allowed-origins=http://localhost:4200,http://localhost:80, "
})
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private ProductCatalogService productCatalogService;

    @MockitoBean
    private StockImageSearchService stockImageSearchService;

    @MockitoBean
    private RateCapService rateCapService;

    @MockitoBean
    private JwtTokenService jwtTokenService;

    @MockitoBean
    private UsuarioRepository usuarioRepository;

    @MockitoBean
    private TiendaRepository tiendaRepository;

    @MockitoBean
    private StoreAffiliationService storeAffiliationService;

    @MockitoBean
    private SolicitudCuentaRepository solicitudCuentaRepository;

    @MockitoBean
    private AccountSelfService accountSelfService;

    /**
     * Positive-path tests verifying permitted public endpoints, RBAC role grants, and BCrypt encoder.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies unauthenticated requests can access health and active BCRP rate-cap endpoints.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void publicHealthAndActiveRateCapsPermitAnonymousAccess() throws Exception {
            // Arrange
            ActiveRateCapSummaryResponse summary = new ActiveRateCapSummaryResponse(
                    CurrencyCode.PEN, new BigDecimal("1.1468"), new BigDecimal("0.1720"),
                    LocalDate.of(2026, 11, 1), "BCRP");
            when(rateCapService.getActiveRateCapSummary(CurrencyCode.PEN)).thenReturn(summary);

            // Act
            var healthResult = mockMvc.perform(get("/api/health"));
            var capResult = mockMvc.perform(get("/api/rate-caps/active").param("currency", "PEN"));

            // Assert
            healthResult.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
                    .andExpect(header().string(
                            "Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"));
            capResult.andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("PEN"));
        }

        /**
         * Verifies authenticated users reach /api/auth/change-password and store/sysadmin reach stock-images.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void authenticatedUsersChangePasswordAndStoreOrAdminAccessStockImages() throws Exception {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            AuthenticatedPrincipal adminPrincipal = new AuthenticatedPrincipal(
                    userId, "ADMIN_SISTEMA", null, null, "admin@credi.pe");
            Usuario adminUser = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Admin"), null, "admin@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            when(jwtTokenService.parsePrincipal("admin-jwt")).thenReturn(Optional.of(adminPrincipal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(adminUser));
            when(authService.changePassword(any())).thenReturn(new ChangePasswordResponse("OK"));
            when(stockImageSearchService.search("arroz", 8)).thenReturn(List.of(
                    new StockImageSuggestionResponse(
                            "arroz-superior", "Arroz superior 5 kg", "Abarrotes",
                            "/assets/products/arroz-superior.jpg", "https://commons.wikimedia.org")));

            UUID storeUserId = UUID.randomUUID();
            AuthenticatedPrincipal storePrincipal = new AuthenticatedPrincipal(
                    storeUserId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe");
            Usuario storeUser = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Store"), storeId, "admin@donjose.pe", "Jose",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega", "Bodega", "Bodega", "Av 1", "999",
                    StoreStatus.ACTIVA, LocalDateTime.now());
            when(jwtTokenService.parsePrincipal("store-jwt")).thenReturn(Optional.of(storePrincipal));
            when(usuarioRepository.findById(storeUserId)).thenReturn(Optional.of(storeUser));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));

            // Act
            var changeRes = mockMvc.perform(post("/api/auth/change-password")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\":\"OldPass1!\",\"newPassword\":\"NewPass2@\"}"));
            var adminStockRes = mockMvc.perform(get("/api/store/products/stock-images")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt")
                    .param("q", "arroz"));
            var storeStockRes = mockMvc.perform(get("/api/store/products/stock-images")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer store-jwt")
                    .param("q", "arroz"));

            // Assert
            changeRes.andExpect(status().isOk()).andExpect(jsonPath("$.message").value("OK"));
            adminStockRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("arroz-superior"));
            storeStockRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("arroz-superior"));
        }

        /**
         * Verifies /api/public/** permits anonymous access while /api/account/me allows authenticated users.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void publicOnboardingEndpointsPermitAnonymousAndAccountMeAllowsAuthenticated() throws Exception {
            // Arrange
            UUID userId = UUID.randomUUID();
            AuthenticatedPrincipal adminPrincipal = new AuthenticatedPrincipal(
                    userId, "ADMIN_SISTEMA", null, null, "admin@credi.pe");
            Usuario adminUser = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Admin"), null, "admin@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            StoreAffiliationStatusResponse affStatus = new StoreAffiliationStatusResponse(
                    UUID.randomUUID(), "AFI-2026-AB12", "Bodega Sol", "Bodega Sol SAC", "20512345678",
                    "Abarrotes", "Av. Sol 123", "987654321", "Ana", "ana@sol.pe",
                    AffiliationStatus.PENDIENTE_REVISION, true, null, 24,
                    LocalDateTime.of(2026, 11, 10, 10, 0), null, null);
            SolicitudCuenta accReq = new SolicitudCuenta(
                    "SOL-2026-REC1", AccountRequestType.RECUPERACION_CLAVE, "ana@sol.pe",
                    null, null, "Recuperacion", BigDecimal.ZERO, "soporte@credi.pe", 24,
                    LocalDateTime.of(2026, 11, 10, 10, 0));
            AccountProfileResponse profile = new AccountProfileResponse(
                    userId, "ADMIN_SISTEMA", "admin@credi.pe", "Root", "admin@credi.pe",
                    null, null, null, null, BigDecimal.ZERO, "PEN", false, "Main admin",
                    null, "Ley N. 29733");

            when(storeAffiliationService.getAffiliationStatus("AFI-2026-AB12")).thenReturn(affStatus);
            when(solicitudCuentaRepository.findByCodigoSeguimientoIgnoreCase("SOL-2026-REC1"))
                    .thenReturn(Optional.of(accReq));
            when(jwtTokenService.parsePrincipal("admin-jwt")).thenReturn(Optional.of(adminPrincipal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(adminUser));
            when(accountSelfService.getMyProfile()).thenReturn(profile);

            // Act
            var pubAffRes = mockMvc.perform(get("/api/public/affiliations/AFI-2026-AB12"));
            var pubAccRes = mockMvc.perform(get("/api/public/account-requests/SOL-2026-REC1"));
            var accountMeRes = mockMvc.perform(get("/api/account/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer admin-jwt"));

            // Assert
            pubAffRes.andExpect(status().isOk()).andExpect(jsonPath("$.trackingCode").value("AFI-2026-AB12"));
            pubAccRes.andExpect(status().isOk()).andExpect(jsonPath("$.trackingCode").value("SOL-2026-REC1"));
            accountMeRes.andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN_SISTEMA"));
        }
    }

    /**
     * Error-path tests verifying 401 UNAUTHENTICATED and 403 ACCESS_DENIED JSON responses.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies unauthenticated protected calls return HTTP 401 JSON with code UNAUTHENTICATED.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void unauthenticatedProtectedEndpointReturns401Json() throws Exception {
            // Arrange
            String body = "{\"currentPassword\":\"Old1!\",\"newPassword\":\"NewPass2@\"}";

            // Act
            var res = mockMvc.perform(post("/api/auth/change-password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body));
            var accountMeUnauth = mockMvc.perform(get("/api/account/me"));

            // Assert
            res.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            accountMeUnauth.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }

        /**
         * Verifies wrong-role requests return HTTP 403 JSON with code ACCESS_DENIED.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void clienteAccessingStoreProductsReturns403Json() throws Exception {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            AuthenticatedPrincipal clientPrincipal = new AuthenticatedPrincipal(
                    userId, "CLIENTE", storeId, clientId, "maria.mendoza");
            Usuario clientUser = new Usuario(
                    new Rol("CLIENTE", "Cliente"), storeId, "maria.mendoza", "Maria",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega", "Bodega", "Bodega", "Av 1", "999",
                    StoreStatus.ACTIVA, LocalDateTime.now());
            when(jwtTokenService.parsePrincipal("client-jwt")).thenReturn(Optional.of(clientPrincipal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(clientUser));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));

            // Act
            var res = mockMvc.perform(get("/api/store/products/stock-images")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer client-jwt")
                    .param("q", "arroz"));

            // Assert
            res.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    /**
     * Neutral-path tests verifying CORS preflight headers and BCrypt password encoder bean.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies OPTIONS CORS preflight succeeds and PasswordEncoder encodes/verifies BCrypt hashes.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void corsPreflightAndPasswordEncoderOperateAsConfigured() throws Exception {
            // Arrange
            String raw = "TiendaDonJose2026!";

            // Act
            var preflight = mockMvc.perform(options("/api/auth/login")
                    .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"));
            String hash = passwordEncoder.encode(raw);

            // Assert
            preflight.andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
            assertThat(preflight.andReturn().getResponse()
                    .getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS)).contains("GET", "POST");
            assertThat(passwordEncoder.matches(raw, hash)).isTrue();
            assertThat(passwordEncoder.matches("Wrong1!", hash)).isFalse();
        }

        /**
         * Verifies Swagger UI and OpenAPI routes permit anonymous access with documentation CSP
         * while API routes retain strict default-src 'none'.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void swaggerRoutesArePublicWithRelaxedDocsCspWhileApiRemainsStrict() throws Exception {
            var swaggerReq = mockMvc.perform(get("/swagger/index.html"));
            var apiDocsReq = mockMvc.perform(get("/v3/api-docs"));
            var healthReq = mockMvc.perform(get("/api/health"));

            int swaggerStatus = swaggerReq.andReturn().getResponse().getStatus();
            int apiDocsStatus = apiDocsReq.andReturn().getResponse().getStatus();
            assertThat(swaggerStatus).isNotIn(401, 403);
            assertThat(apiDocsStatus).isNotIn(401, 403);
            swaggerReq.andExpect(header().string(
                    "Content-Security-Policy",
                    org.hamcrest.Matchers.containsString("script-src 'self' 'unsafe-inline'")));
            healthReq.andExpect(status().isOk())
                    .andExpect(header().string(
                            "Content-Security-Policy",
                            "default-src 'none'; frame-ancestors 'none'"));
        }
    }
}
