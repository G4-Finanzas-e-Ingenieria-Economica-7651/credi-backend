package com.credi.iam.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Unit tests for {@link JwtAuthenticationFilter} verifying bearer extraction, active status checks,
 * security context population, and guaranteed thread-local cleanup.
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private TiendaRepository tiendaRepository;

    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthenticationFilter(jwtTokenService, usuarioRepository, tiendaRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /**
     * Happy-path tests for valid JWT authentication binding and cleanup.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies presenter endpoints bypass JWT resolution so a stale or restricted session never blocks them.
         */
        @Test
        void doFilterSkipsDemoEndpoints() throws ServletException, IOException {
            // Arrange
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/demo/reset");
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer token-de-sesion");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            // Act
            filter.doFilter(request, response, chain);

            // Assert
            verify(chain).doFilter(request, response);
            verify(jwtTokenService, never()).parsePrincipal(anyString());
            assertThat(response.getStatus()).isEqualTo(200);
        }

        /**
         * Verifies valid bearer token binds TenantContext and SecurityContext for active user and store,
         * then clears both after filter exit.
         */
        @Test
        void doFilterInternalBindsActiveStoreUserAndClearsAfterChain() throws ServletException, IOException {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe");
            Usuario user = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            Tienda store = new Tienda(
                    "10459281731", "Bodega SAC", "Bodega", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now());
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer valid-jwt");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            AtomicReference<AuthenticatedPrincipal> capturedTenant = new AtomicReference<>();

            when(jwtTokenService.parsePrincipal("valid-jwt")).thenReturn(Optional.of(principal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(store));
            doAnswer(inv -> {
                capturedTenant.set(TenantContext.findCurrentPrincipal().orElse(null));
                return null;
            }).when(chain).doFilter(request, response);

            // Act
            filter.doFilterInternal(request, response, chain);

            // Assert
            assertThat(capturedTenant.get()).isEqualTo(principal);
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            verify(chain).doFilter(request, response);
        }

        /**
         * Verifies system administrator tokens without a storeId authenticate without querying TiendaRepository.
         */
        @Test
        void doFilterInternalAuthenticatesSystemAdminWithoutStore() throws ServletException, IOException {
            // Arrange
            UUID userId = UUID.randomUUID();
            AuthenticatedPrincipal sysAdmin = new AuthenticatedPrincipal(
                    userId, "ADMIN_SISTEMA", null, null, "root@credi.pe");
            Usuario user = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer sys-jwt");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);
            AtomicReference<String> capturedAuthority = new AtomicReference<>();

            when(jwtTokenService.parsePrincipal("sys-jwt")).thenReturn(Optional.of(sysAdmin));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            doAnswer(inv -> {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                capturedAuthority.set(auth.getAuthorities().iterator().next().getAuthority());
                return null;
            }).when(chain).doFilter(request, response);

            // Act
            filter.doFilterInternal(request, response, chain);

            // Assert
            assertThat(capturedAuthority.get()).isEqualTo("ROLE_ADMIN_SISTEMA");
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
        }
    }

    /**
     * Error-path tests for invalid tokens, inactive users, inactive stores, and chain exceptions.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies inactive users, inactive stores, and invalid tokens leave context unauthenticated.
         */
        @Test
        void doFilterInternalSkipsAuthenticationWhenTokenInvalidOrAccountInactive()
                throws ServletException, IOException {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    userId, "ADMIN_NEGOCIO", storeId, null, "admin@donjose.pe");
            Usuario inactiveUser = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose",
                    "hash", UserStatus.INACTIVO, LocalDateTime.now());
            Usuario activeUser = new Usuario(
                    new Rol("ADMIN_NEGOCIO", "Admin"), storeId, "admin@donjose.pe", "Jose",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            Tienda inactiveStore = new Tienda(
                    "10459281731", "Bodega SAC", "Bodega", "Bodega",
                    "Av. Lima", "999", StoreStatus.INACTIVA, LocalDateTime.now());
            FilterChain chain = mock(FilterChain.class);

            MockHttpServletRequest badJwtReq = new MockHttpServletRequest();
            badJwtReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer bad");
            when(jwtTokenService.parsePrincipal("bad")).thenReturn(Optional.empty());

            MockHttpServletRequest inactiveUserReq = new MockHttpServletRequest();
            inactiveUserReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer user-off");
            when(jwtTokenService.parsePrincipal("user-off")).thenReturn(Optional.of(principal));
            when(usuarioRepository.findById(userId))
                    .thenReturn(Optional.of(inactiveUser))
                    .thenReturn(Optional.of(activeUser));

            MockHttpServletRequest inactiveStoreReq = new MockHttpServletRequest();
            inactiveStoreReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer store-off");
            when(jwtTokenService.parsePrincipal("store-off")).thenReturn(Optional.of(principal));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(inactiveStore));

            // Act
            filter.doFilterInternal(badJwtReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(inactiveUserReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(inactiveStoreReq, new MockHttpServletResponse(), chain);

            // Assert
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        /**
         * Verifies TenantContext and SecurityContextHolder are still cleared when FilterChain throws.
         */
        @Test
        void doFilterInternalCleansUpContextWhenFilterChainThrows() throws ServletException, IOException {
            // Arrange
            UUID userId = UUID.randomUUID();
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    userId, "ADMIN_SISTEMA", null, null, "root@credi.pe");
            Usuario user = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer sys-jwt");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain failingChain = mock(FilterChain.class);

            when(jwtTokenService.parsePrincipal("sys-jwt")).thenReturn(Optional.of(principal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));
            doThrow(new ServletException("boom")).when(failingChain).doFilter(request, response);

            // Act
            Throwable thrown = catchThrowable(() -> filter.doFilterInternal(request, response, failingChain));

            // Assert
            assertThat(thrown).isInstanceOf(ServletException.class);
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        /**
         * Verifies users with mustChangePassword=true are blocked with 403 PASSWORD_CHANGE_REQUIRED
         * on protected APIs while allowlisted auth, health, and public endpoints succeed.
         */
        @Test
        void doFilterInternalEnforcesMustChangePasswordBarrier() throws ServletException, IOException {
            // Arrange
            UUID userId = UUID.randomUUID();
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    userId, "ADMIN_SISTEMA", null, null, "root@credi.pe");
            Usuario user = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Sys"), null, "root@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            user.setMustChangePassword(true);
            when(jwtTokenService.parsePrincipal("rotate-jwt")).thenReturn(Optional.of(principal));
            when(usuarioRepository.findById(userId)).thenReturn(Optional.of(user));

            MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/admin/users");
            blockedReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            MockHttpServletResponse blockedRes = new MockHttpServletResponse();

            MockHttpServletRequest meReq = new MockHttpServletRequest("GET", "/api/auth/me");
            meReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            MockHttpServletRequest changeReq = new MockHttpServletRequest("POST", "/api/auth/change-password");
            changeReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            MockHttpServletRequest healthReq = new MockHttpServletRequest("GET", "/api/health");
            healthReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            MockHttpServletRequest actuatorReq = new MockHttpServletRequest("GET", "/actuator/health");
            actuatorReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/api/public/affiliations/AFI-1");
            publicReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer rotate-jwt");
            FilterChain chain = mock(FilterChain.class);

            // Act
            filter.doFilterInternal(blockedReq, blockedRes, chain);
            filter.doFilterInternal(meReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(changeReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(healthReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(actuatorReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(publicReq, new MockHttpServletResponse(), chain);

            // Assert
            assertThat(blockedRes.getStatus()).isEqualTo(403);
            assertThat(blockedRes.getContentAsString()).contains("PASSWORD_CHANGE_REQUIRED");
            verify(chain, org.mockito.Mockito.times(5)).doFilter(org.mockito.ArgumentMatchers.any(), anyResponse());
        }

        private MockHttpServletResponse anyResponse() {
            return org.mockito.ArgumentMatchers.any(MockHttpServletResponse.class);
        }
    }

    /**
     * Neutral-path tests for requests without Bearer Authorization headers.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies requests without Bearer headers pass through unauthenticated cleanly.
         */
        @Test
        void doFilterInternalPassesThroughWithoutBearerHeader() throws ServletException, IOException {
            // Arrange
            MockHttpServletRequest noHeaderReq = new MockHttpServletRequest();
            MockHttpServletRequest basicHeaderReq = new MockHttpServletRequest();
            basicHeaderReq.addHeader(HttpHeaders.AUTHORIZATION, "Basic abc");
            FilterChain chain = mock(FilterChain.class);

            // Act
            filter.doFilterInternal(noHeaderReq, new MockHttpServletResponse(), chain);
            filter.doFilterInternal(basicHeaderReq, new MockHttpServletResponse(), chain);

            // Assert
            assertThat(TenantContext.findCurrentPrincipal()).isEmpty();
            verify(chain).doFilter(org.mockito.ArgumentMatchers.eq(noHeaderReq), anyResponse());
            verify(chain).doFilter(org.mockito.ArgumentMatchers.eq(basicHeaderReq), anyResponse());
        }

        private MockHttpServletResponse anyResponse() {
            return org.mockito.ArgumentMatchers.any(MockHttpServletResponse.class);
        }
    }
}
