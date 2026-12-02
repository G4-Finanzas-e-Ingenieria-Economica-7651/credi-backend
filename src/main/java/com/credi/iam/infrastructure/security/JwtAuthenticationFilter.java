package com.credi.iam.infrastructure.security;

import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.shared.interfaces.rest.ApiErrorResponse;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Servlet filter extracting HS256 JWT tokens, binding multi-tenant security context,
 * and enforcing mandatory password-change barriers when active.
 *
 * <p>Verifies that the authenticated user and any affiliated store remain active before
 * populating {@link SecurityContextHolder} and {@link TenantContext}, and guarantees
 * thread-local cleanup on filter exit.</p>
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenService jwtTokenService;
    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /**
     * Constructs the JWT authentication filter with token, status, serializer, and clock dependencies.
     *
     * @param jwtTokenService JWT verification service
     * @param usuarioRepository user repository verifying active user status
     * @param tiendaRepository store repository verifying active tenant affiliation
     * @param objectMapper Jackson serializer for 403 barrier responses
     * @param clock deterministic application clock
     */
    @Autowired
    public JwtAuthenticationFilter(
            JwtTokenService jwtTokenService,
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ObjectMapper objectMapper,
            Clock clock) {
        this.jwtTokenService = Objects.requireNonNull(jwtTokenService, "JwtTokenService must not be null.");
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.objectMapper = objectMapper != null ? objectMapper : defaultObjectMapper();
        this.clock = clock != null ? clock : Clock.system(ClockConfig.LIMA_ZONE);
    }

    /**
     * Legacy constructor preserving compatibility with standalone filter unit tests.
     *
     * @param jwtTokenService JWT verification service
     * @param usuarioRepository user repository verifying active user status
     * @param tiendaRepository store repository verifying active tenant affiliation
     */
    public JwtAuthenticationFilter(
            JwtTokenService jwtTokenService,
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository) {
        this(jwtTokenService, usuarioRepository, tiendaRepository, null, null);
    }

    /**
     * Skips JWT resolution for the presenter (demo) endpoints, which authenticate with their own key
     * and must keep working during a restore or for users with a pending password change.
     *
     * @param request current HTTP request
     * @return {@code true} for {@code /api/demo/**}
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && uri.startsWith("/api/demo/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        try {
            Optional<ResolvedSession> resolved = resolveActiveSession(request);
            if (resolved.isPresent()) {
                ResolvedSession session = resolved.get();
                AuthenticatedPrincipal principal = session.principal();
                TenantContext.setCurrentPrincipal(principal);
                SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + principal.role());
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(principal, null, List.of(authority));
                SecurityContextHolder.getContext().setAuthentication(authentication);

                if (session.mustChangePassword() && !isAllowedDuringPasswordChange(request)) {
                    writePasswordChangeRequiredError(response, request.getRequestURI());
                    return;
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private Optional<ResolvedSession> resolveActiveSession(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return Optional.empty();
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        Optional<AuthenticatedPrincipal> parsed = jwtTokenService.parsePrincipal(token);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        AuthenticatedPrincipal principal = parsed.get();
        Optional<Usuario> userOpt = usuarioRepository.findById(principal.userId());
        if (userOpt.isEmpty() || userOpt.get().getEstado() != UserStatus.ACTIVO) {
            return Optional.empty();
        }
        if (principal.storeId() != null) {
            Optional<Tienda> storeOpt = tiendaRepository.findById(principal.storeId());
            if (storeOpt.isEmpty() || storeOpt.get().getEstado() != StoreStatus.ACTIVA) {
                return Optional.empty();
            }
        }
        return Optional.of(new ResolvedSession(principal, userOpt.get().isMustChangePassword()));
    }

    private boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        return "/api/auth/me".equals(uri)
                || "/api/auth/change-password".equals(uri)
                || "/api/health".equals(uri)
                || "/actuator/health".equals(uri)
                || uri.startsWith("/api/public/");
    }

    private void writePasswordChangeRequiredError(HttpServletResponse response, String path) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiErrorResponse payload = ApiErrorResponse.of(
                Instant.now(clock),
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "PASSWORD_CHANGE_REQUIRED",
                "Debes cambiar tu contraseña temporal antes de continuar.",
                path);
        objectMapper.writeValue(response.getWriter(), payload);
    }

    private static ObjectMapper defaultObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    private record ResolvedSession(AuthenticatedPrincipal principal, boolean mustChangePassword) {
    }
}
