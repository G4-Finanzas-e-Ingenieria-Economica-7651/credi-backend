package com.credi.audit.interfaces.rest;

import com.credi.audit.Auditoria;
import com.credi.audit.AuditoriaRepository;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * System Administrator REST controller providing filtered read access to the immutable audit trail.
 */
@RestController
@RequestMapping("/api/admin/audit")
public class AdminAuditController {

    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 500;

    private final AuditoriaRepository auditoriaRepository;
    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;

    /**
     * Constructs the audit query controller.
     *
     * @param auditoriaRepository audit record repository
     * @param usuarioRepository user repository for actor email lookup
     * @param tiendaRepository store repository for store name lookup
     */
    public AdminAuditController(
            AuditoriaRepository auditoriaRepository,
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository) {
        this.auditoriaRepository = Objects.requireNonNull(auditoriaRepository, "AuditoriaRepository must not be null.");
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
    }

    /**
     * Queries audit events filtered optionally by action, entity, store, and date window.
     *
     * @param action optional partial action verb filter
     * @param entity optional partial entity name filter
     * @param storeId optional store tenant UUID filter
     * @param from optional inclusive start date or timestamp
     * @param to optional inclusive end date or timestamp
     * @param limit maximum number of returned entries (default 100, capped at 500)
     * @return HTTP 200 list of audit entries ordered newest first
     */
    @GetMapping
    public ResponseEntity<List<AuditLogEntryResponse>> listAuditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entity,
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "100") int limit) {

        int safeLimit = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        LocalDateTime fromDateTime = parseFrom(from);
        LocalDateTime toDateTime = parseTo(to);

        Specification<Auditoria> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (action != null && !action.isBlank()) {
                predicates.add(cb.like(
                        cb.upper(root.get("accion")),
                        "%" + action.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            if (entity != null && !entity.isBlank()) {
                predicates.add(cb.like(
                        cb.upper(root.get("entidad")),
                        "%" + entity.trim().toUpperCase(Locale.ROOT) + "%"));
            }
            if (storeId != null) {
                predicates.add(cb.equal(root.get("storeId"), storeId));
            }
            if (fromDateTime != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("fechaHora"), fromDateTime));
            }
            if (toDateTime != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("fechaHora"), toDateTime));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        List<Auditoria> rows = auditoriaRepository.findAll(
                spec,
                PageRequest.of(0, safeLimit, Sort.by(Sort.Direction.DESC, "fechaHora"))).getContent();

        Set<UUID> userIds = new HashSet<>();
        Set<UUID> storeIds = new HashSet<>();
        for (Auditoria row : rows) {
            if (row.getUserId() != null) {
                userIds.add(row.getUserId());
            }
            if (row.getStoreId() != null) {
                storeIds.add(row.getStoreId());
            }
        }

        Map<UUID, String> userEmails = userIds.isEmpty()
                ? Map.of()
                : usuarioRepository.findAllById(userIds).stream()
                        .collect(Collectors.toMap(Usuario::getIdUsuario, Usuario::getCorreo));

        Map<UUID, String> storeNames = storeIds.isEmpty()
                ? Map.of()
                : tiendaRepository.findAllById(storeIds).stream()
                        .collect(Collectors.toMap(Tienda::getIdTienda, Tienda::getNombreComercial));

        List<AuditLogEntryResponse> result = rows.stream()
                .map(row -> new AuditLogEntryResponse(
                        row.getIdAuditoria(),
                        row.getUserId(),
                        row.getUserId() != null ? userEmails.get(row.getUserId()) : null,
                        row.getStoreId(),
                        row.getStoreId() != null ? storeNames.get(row.getStoreId()) : null,
                        row.getFechaHora(),
                        row.getAccion(),
                        row.getEntidad(),
                        row.getIdRegistro(),
                        row.getDetalleJson()))
                .toList();

        return ResponseEntity.ok(result);
    }

    private LocalDateTime parseFrom(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return LocalDate.parse(trimmed).atStartOfDay();
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(trimmed);
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Invalid 'from' date parameter: " + raw, ex);
            }
        }
    }

    private LocalDateTime parseTo(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return LocalDate.parse(trimmed).atTime(LocalTime.MAX);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(trimmed);
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Invalid 'to' date parameter: " + raw, ex);
            }
        }
    }
}
