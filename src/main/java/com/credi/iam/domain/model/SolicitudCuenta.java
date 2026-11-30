package com.credi.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Trackable account lifecycle request entity for password recovery and account closure requests.
 */
@Entity
@Table(name = "solicitud_cuenta")
public class SolicitudCuenta {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_solicitud_cuenta", nullable = false, updatable = false)
    private UUID idSolicitudCuenta;

    @Column(name = "codigo_seguimiento", nullable = false, unique = true, length = 30)
    private String codigoSeguimiento;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 30)
    private AccountRequestType tipo;

    @Column(name = "identificador", nullable = false, length = 150)
    private String identificador;

    @Column(name = "id_usuario")
    private UUID userId;

    @Column(name = "id_tienda")
    private UUID storeId;

    @Column(name = "motivo", columnDefinition = "TEXT")
    private String motivo;

    @Column(name = "deuda_pendiente", nullable = false, precision = 14, scale = 2)
    private BigDecimal deudaPendiente;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 25)
    private AccountRequestStatus estado;

    @Column(name = "canal_contacto", nullable = false, length = 200)
    private String canalContacto;

    @Column(name = "plazo_horas", nullable = false)
    private Integer plazoHoras;

    @Column(name = "nota_resolucion", columnDefinition = "TEXT")
    private String notaResolucion;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    /**
     * Default constructor required by JPA.
     */
    protected SolicitudCuenta() {
    }

    /**
     * Creates a new trackable account lifecycle request in {@code PENDIENTE} status.
     *
     * @param codigoSeguimiento unique tracking code such as {@code SOL-2026-XXXX}
     * @param tipo request category ({@code RECUPERACION_CLAVE} or {@code BAJA_CUENTA})
     * @param identificador submitted login identifier
     * @param userId resolved user UUID when known, or {@code null}
     * @param storeId resolved store UUID when applicable, or {@code null}
     * @param motivo optional request reason or context
     * @param deudaPendiente pending obligation snapshot at submission time
     * @param canalContacto official support contact channel string
     * @param plazoHoras committed service SLA in hours
     * @param createdAt Lima creation timestamp
     */
    public SolicitudCuenta(
            String codigoSeguimiento,
            AccountRequestType tipo,
            String identificador,
            UUID userId,
            UUID storeId,
            String motivo,
            BigDecimal deudaPendiente,
            String canalContacto,
            Integer plazoHoras,
            LocalDateTime createdAt) {
        this.codigoSeguimiento = codigoSeguimiento;
        this.tipo = tipo;
        this.identificador = identificador;
        this.userId = userId;
        this.storeId = storeId;
        this.motivo = motivo;
        this.deudaPendiente = deudaPendiente;
        this.estado = AccountRequestStatus.PENDIENTE;
        this.canalContacto = canalContacto;
        this.plazoHoras = plazoHoras;
        this.createdAt = createdAt;
    }

    /**
     * Marks the request as resolved with an administrative status and optional note.
     *
     * @param targetStatus final status ({@code ATENDIDA} or {@code RECHAZADA})
     * @param resolutionNote optional resolution explanation
     * @param resolvedAt Lima resolution timestamp
     */
    public void resolve(AccountRequestStatus targetStatus, String resolutionNote, LocalDateTime resolvedAt) {
        this.estado = targetStatus;
        this.notaResolucion = resolutionNote;
        this.resolvedAt = resolvedAt;
    }

    /**
     * Returns the primary key of this account request.
     *
     * @return request UUID
     */
    public UUID getIdSolicitudCuenta() {
        return idSolicitudCuenta;
    }

    /**
     * Returns the public tracking code.
     *
     * @return tracking code such as {@code SOL-2026-XXXX}
     */
    public String getCodigoSeguimiento() {
        return codigoSeguimiento;
    }

    /**
     * Returns the request classification.
     *
     * @return account request type
     */
    public AccountRequestType getTipo() {
        return tipo;
    }

    /**
     * Returns the normalized login identifier linked to the request.
     *
     * @return identifier string
     */
    public String getIdentificador() {
        return identificador;
    }

    /**
     * Returns the optional linked user UUID.
     *
     * @return user UUID or {@code null}
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Returns the optional linked store UUID.
     *
     * @return store UUID or {@code null}
     */
    public UUID getStoreId() {
        return storeId;
    }

    /**
     * Returns the requester's reason or context.
     *
     * @return reason text or {@code null}
     */
    public String getMotivo() {
        return motivo;
    }

    /**
     * Returns the pending obligation amount recorded at submission time.
     *
     * @return pending debt snapshot
     */
    public BigDecimal getDeudaPendiente() {
        return deudaPendiente;
    }

    /**
     * Returns the current request status.
     *
     * @return request status
     */
    public AccountRequestStatus getEstado() {
        return estado;
    }

    /**
     * Returns the support contact channel displayed for this request.
     *
     * @return support channel details
     */
    public String getCanalContacto() {
        return canalContacto;
    }

    /**
     * Returns the SLA target window in hours.
     *
     * @return SLA hours
     */
    public Integer getPlazoHoras() {
        return plazoHoras;
    }

    /**
     * Returns the administrative resolution note if resolved.
     *
     * @return resolution note or {@code null}
     */
    public String getNotaResolucion() {
        return notaResolucion;
    }

    /**
     * Returns the Lima creation timestamp.
     *
     * @return creation timestamp
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Returns the Lima resolution timestamp if resolved.
     *
     * @return resolution timestamp or {@code null}
     */
    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }
}
