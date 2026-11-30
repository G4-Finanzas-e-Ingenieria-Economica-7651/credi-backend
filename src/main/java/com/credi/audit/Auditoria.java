package com.credi.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Immutable audit trail record persisted to the {@code auditoria} table.
 *
 * <p>Captures security-relevant authentication events, credit configuration updates,
 * credit sales, cut-off generation, and collections in Lima local time.</p>
 */
@Entity
@Table(name = "auditoria")
public class Auditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_auditoria", nullable = false, updatable = false)
    private UUID idAuditoria;

    @Column(name = "id_usuario")
    private UUID userId;

    @Column(name = "id_tienda")
    private UUID storeId;

    @Column(name = "fecha_hora", nullable = false)
    private LocalDateTime fechaHora;

    @Column(name = "accion", nullable = false, length = 60)
    private String accion;

    @Column(name = "entidad", nullable = false, length = 60)
    private String entidad;

    @Column(name = "id_registro")
    private UUID idRegistro;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detalle_json", columnDefinition = "jsonb")
    private Map<String, Object> detalleJson;

    /**
     * Default constructor required by JPA.
     */
    protected Auditoria() {
    }

    /**
     * Creates a new audit log entry ready for persistence.
     *
     * @param userId actor user identifier, or {@code null} for unauthenticated events
     * @param storeId store tenant identifier, or {@code null} for system-wide events
     * @param fechaHora local Lima timestamp when the action occurred
     * @param accion normalized action verb such as {@code REGISTRAR_PAGO}
     * @param entidad domain entity name such as {@code PAGO}
     * @param idRegistro optional primary key of the affected entity
     * @param detalleJson sanitized structured metadata stored as PostgreSQL {@code JSONB}
     */
    public Auditoria(
            UUID userId,
            UUID storeId,
            LocalDateTime fechaHora,
            String accion,
            String entidad,
            UUID idRegistro,
            Map<String, Object> detalleJson) {
        this.userId = userId;
        this.storeId = storeId;
        this.fechaHora = fechaHora;
        this.accion = accion;
        this.entidad = entidad;
        this.idRegistro = idRegistro;
        this.detalleJson = detalleJson;
    }

    /**
     * Returns the unique identifier of this audit record.
     *
     * @return audit UUID
     */
    public UUID getIdAuditoria() {
        return idAuditoria;
    }

    /**
     * Returns the identifier of the acting user when available.
     *
     * @return user UUID or {@code null}
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Returns the store scope associated with the audited event.
     *
     * @return store UUID or {@code null}
     */
    public UUID getStoreId() {
        return storeId;
    }

    /**
     * Returns the Lima timestamp of the audited action.
     *
     * @return action timestamp
     */
    public LocalDateTime getFechaHora() {
        return fechaHora;
    }

    /**
     * Returns the audited action verb.
     *
     * @return action code up to 60 characters
     */
    public String getAccion() {
        return accion;
    }

    /**
     * Returns the target entity classification.
     *
     * @return entity name up to 60 characters
     */
    public String getEntidad() {
        return entidad;
    }

    /**
     * Returns the optional identifier of the affected domain record.
     *
     * @return target record UUID or {@code null}
     */
    public UUID getIdRegistro() {
        return idRegistro;
    }

    /**
     * Returns the sanitized JSONB metadata attached to this audit event.
     *
     * @return metadata map or {@code null}
     */
    public Map<String, Object> getDetalleJson() {
        return detalleJson;
    }
}
