package com.credi.audit.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.audit.Auditoria;
import com.credi.audit.AuditoriaRepository;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * REST controller tests for {@link AdminAuditController} covering query filtering,
 * date parsing, limit clamping, and JPA specification predicate generation.
 */
@ExtendWith(MockitoExtension.class)
class AdminAuditControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private AuditoriaRepository auditoriaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private TiendaRepository tiendaRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new AdminAuditController(auditoriaRepository, usuarioRepository, tiendaRepository))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying filtered audit queries, email/store enrichment, and JPA predicates.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET /api/admin/audit enriches user email and store name and builds all predicates.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        @SuppressWarnings("unchecked")
        void listAuditLogsFiltersAndEnrichesEntries() throws Exception {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID recordId = UUID.randomUUID();
            Auditoria row = new Auditoria(
                    userId, storeId, LocalDateTime.of(2026, 11, 10, 9, 30),
                    "CREAR_TIENDA", "TIENDA", recordId, Map.of("ruc", "10459281731"));
            ReflectionTestUtils.setField(row, "idAuditoria", UUID.randomUUID());

            Usuario user = new Usuario(
                    new Rol("ADMIN_SISTEMA", "Admin"), null, "admin@credi.pe", "Root",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now());
            ReflectionTestUtils.setField(user, "idUsuario", userId);
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega SAC", "Bodega Don Jose", "Bodega",
                    "Av 1", "999", StoreStatus.ACTIVA, LocalDateTime.now());
            ReflectionTestUtils.setField(tienda, "idTienda", storeId);

            when(auditoriaRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(row)));
            when(usuarioRepository.findAllById(any())).thenReturn(List.of(user));
            when(tiendaRepository.findAllById(any())).thenReturn(List.of(tienda));

            // Act
            var res = mockMvc.perform(get("/api/admin/audit")
                    .param("action", "crear")
                    .param("entity", "tienda")
                    .param("storeId", storeId.toString())
                    .param("from", "2026-11-01")
                    .param("to", "2026-11-10")
                    .param("limit", "50"));

            ArgumentCaptor<Specification<Auditoria>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            verify(auditoriaRepository).findAll(specCaptor.capture(), any(Pageable.class));

            Root<Auditoria> root = mock(Root.class);
            CriteriaQuery<?> cq = mock(CriteriaQuery.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            Path<Object> path = mock(Path.class);
            doReturn(path).when(root).get(any(String.class));
            when(cb.upper(any())).thenReturn(mock(Expression.class));
            when(cb.like(any(), any(String.class))).thenReturn(mock(Predicate.class));
            doReturn(mock(Predicate.class)).when(cb).equal(any(), eq(storeId));
            when(cb.greaterThanOrEqualTo(any(), any(LocalDateTime.class))).thenReturn(mock(Predicate.class));
            when(cb.lessThanOrEqualTo(any(), any(LocalDateTime.class))).thenReturn(mock(Predicate.class));
            when(cb.and(any(Predicate[].class))).thenReturn(mock(Predicate.class));
            Predicate predicate = specCaptor.getValue().toPredicate(root, cq, cb);

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].userEmail").value("admin@credi.pe"))
                    .andExpect(jsonPath("$[0].storeName").value("Bodega Don Jose"))
                    .andExpect(jsonPath("$[0].action").value("CREAR_TIENDA"));
            assertThat(predicate).isNotNull();
        }
    }

    /**
     * Error-path tests for malformed 'from' and 'to' parameters and null constructor args.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid 'from' and 'to' date strings return HTTP 400 INVALID_REQUEST.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsMalformedDateFiltersAndNullDependencies() throws Exception {
            // Arrange
            String badDate = "31-99-2026";

            // Act
            var badFrom = mockMvc.perform(get("/api/admin/audit").param("from", badDate));
            var badTo = mockMvc.perform(get("/api/admin/audit").param("to", badDate));
            Throwable nullRepo = catchThrowable(
                    () -> new AdminAuditController(null, usuarioRepository, tiendaRepository));
            Throwable nullUserRepo = catchThrowable(
                    () -> new AdminAuditController(auditoriaRepository, null, tiendaRepository));
            Throwable nullStoreRepo = catchThrowable(
                    () -> new AdminAuditController(auditoriaRepository, usuarioRepository, null));

            // Assert
            badFrom.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            badTo.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            assertThat(nullRepo).isInstanceOf(NullPointerException.class);
            assertThat(nullUserRepo).isInstanceOf(NullPointerException.class);
            assertThat(nullStoreRepo).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests for ISO timestamp bounds, blank filters, null user/store IDs, and limit clamping.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies ISO LocalDateTime filters, blank strings, null foreign IDs, and non-positive limit defaults.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        @SuppressWarnings("unchecked")
        void handlesIsoTimestampsBlankFiltersNullActorsAndLimitClamping() throws Exception {
            // Arrange
            Auditoria anonRow = new Auditoria(
                    null, null, LocalDateTime.of(2026, 11, 10, 8, 0),
                    "SOLICITUD_RECUPERACION", "USUARIO", null, null);
            ReflectionTestUtils.setField(anonRow, "idAuditoria", UUID.randomUUID());
            when(auditoriaRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(anonRow)));

            // Act
            var res = mockMvc.perform(get("/api/admin/audit")
                    .param("action", "   ")
                    .param("entity", "")
                    .param("from", "2026-11-10T00:00:00")
                    .param("to", "2026-11-10T23:59:59")
                    .param("limit", "0"));

            ArgumentCaptor<Specification<Auditoria>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
            verify(auditoriaRepository).findAll(specCaptor.capture(), pageCaptor.capture());

            Root<Auditoria> root = mock(Root.class);
            CriteriaQuery<?> cq = mock(CriteriaQuery.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            doReturn(mock(Path.class)).when(root).get(any(String.class));
            when(cb.greaterThanOrEqualTo(any(), any(LocalDateTime.class))).thenReturn(mock(Predicate.class));
            when(cb.lessThanOrEqualTo(any(), any(LocalDateTime.class))).thenReturn(mock(Predicate.class));
            when(cb.and(any(Predicate[].class))).thenReturn(mock(Predicate.class));
            Predicate pred = specCaptor.getValue().toPredicate(root, cq, cb);

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].userEmail").doesNotExist())
                    .andExpect(jsonPath("$[0].storeName").doesNotExist());
            assertThat(pageCaptor.getValue().getPageSize()).isEqualTo(100);
            assertThat(pred).isNotNull();
        }
    }
}
