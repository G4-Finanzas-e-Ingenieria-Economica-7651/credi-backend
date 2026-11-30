package com.credi.store.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Public store affiliation request submitted by a prospective neighborhood merchant.
 */
@Entity
@Table(name = "solicitud_afiliacion_tienda")
public class SolicitudAfiliacionTienda {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_solicitud", nullable = false, updatable = false)
    private UUID idSolicitud;

    @Column(name = "codigo_seguimiento", nullable = false, unique = true, length = 30)
    private String codigoSeguimiento;

    @Column(name = "ruc", nullable = false, length = 11)
    private String ruc;

    @Column(name = "razon_social", nullable = false, length = 180)
    private String razonSocial;

    @Column(name = "nombre_comercial", nullable = false, length = 120)
    private String nombreComercial;

    @Column(name = "rubro", nullable = false, length = 80)
    private String rubro;

    @Column(name = "direccion", nullable = false, length = 200)
    private String direccion;

    @Column(name = "telefono", nullable = false, length = 30)
    private String telefono;

    @Column(name = "nombre_titular", nullable = false, length = 150)
    private String nombreTitular;

    @Column(name = "dni_titular", nullable = false, length = 15)
    private String dniTitular;

    @Column(name = "correo_titular", nullable = false, length = 150)
    private String correoTitular;

    @Column(name = "codigo_verificacion", nullable = false, length = 12)
    private String codigoVerificacion;

    @Column(name = "verificado", nullable = false)
    private boolean verificado;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 30)
    private AffiliationStatus estado;

    @Column(name = "motivo_resolucion", columnDefinition = "TEXT")
    private String motivoResolucion;

    @Column(name = "id_tienda_creada")
    private UUID idTiendaCreada;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    /**
     * Default constructor required by JPA.
     */
    protected SolicitudAfiliacionTienda() {
    }

    /**
     * Creates a new pending store affiliation request awaiting contact code verification.
     *
     * @param codigoSeguimiento unique public tracking code
     * @param ruc 11-digit Peruvian RUC
     * @param razonSocial registered legal name
     * @param nombreComercial commercial store name
     * @param rubro retail business category
     * @param direccion physical street address
     * @param telefono contact phone number
     * @param nombreTitular business owner's full name
     * @param dniTitular business owner's 8-digit DNI
     * @param correoTitular business owner's contact email
     * @param codigoVerificacion 6-digit verification code
     * @param createdAt Lima creation timestamp
     */
    public SolicitudAfiliacionTienda(
            String codigoSeguimiento,
            String ruc,
            String razonSocial,
            String nombreComercial,
            String rubro,
            String direccion,
            String telefono,
            String nombreTitular,
            String dniTitular,
            String correoTitular,
            String codigoVerificacion,
            LocalDateTime createdAt) {
        this.codigoSeguimiento = codigoSeguimiento;
        this.ruc = ruc;
        this.razonSocial = razonSocial;
        this.nombreComercial = nombreComercial;
        this.rubro = rubro;
        this.direccion = direccion;
        this.telefono = telefono;
        this.nombreTitular = nombreTitular;
        this.dniTitular = dniTitular;
        this.correoTitular = correoTitular;
        this.codigoVerificacion = codigoVerificacion;
        this.verificado = false;
        this.estado = AffiliationStatus.PENDIENTE_VERIFICACION;
        this.createdAt = createdAt;
    }

    /**
     * Marks the request as verified and ready for System Administrator review.
     */
    public void markVerified() {
        this.verificado = true;
        this.estado = AffiliationStatus.PENDIENTE_REVISION;
    }

    /**
     * Rotates the 6-digit verification code while the affiliation remains pending verification.
     *
     * @param newCode newly generated 6-digit verification code
     */
    public void rotateVerificationCode(String newCode) {
        this.codigoVerificacion = newCode;
    }

    /**
     * Marks the affiliation request as approved and links the newly created store tenant.
     *
     * @param storeId newly created {@code tienda} UUID
     * @param resolvedAt Lima resolution timestamp
     */
    public void approve(UUID storeId, LocalDateTime resolvedAt) {
        this.idTiendaCreada = storeId;
        this.estado = AffiliationStatus.APROBADA;
        this.motivoResolucion = "Afiliacion aprobada y comercio activado.";
        this.resolvedAt = resolvedAt;
    }

    /**
     * Marks the affiliation request as rejected with a documented resolution reason.
     *
     * @param reason administrative rejection explanation
     * @param resolvedAt Lima resolution timestamp
     */
    public void reject(String reason, LocalDateTime resolvedAt) {
        this.estado = AffiliationStatus.RECHAZADA;
        this.motivoResolucion = reason;
        this.resolvedAt = resolvedAt;
    }

    /**
     * Returns the primary key of this affiliation request.
     *
     * @return request UUID
     */
    public UUID getIdSolicitud() {
        return idSolicitud;
    }

    /**
     * Returns the public tracking code.
     *
     * @return tracking code such as {@code AFI-2026-XXXX}
     */
    public String getCodigoSeguimiento() {
        return codigoSeguimiento;
    }

    /**
     * Returns the applicant store's 11-digit RUC.
     *
     * @return 11-digit RUC
     */
    public String getRuc() {
        return ruc;
    }

    /**
     * Returns the legal business name.
     *
     * @return legal name
     */
    public String getRazonSocial() {
        return razonSocial;
    }

    /**
     * Returns the commercial display name.
     *
     * @return commercial name
     */
    public String getNombreComercial() {
        return nombreComercial;
    }

    /**
     * Returns the store business category.
     *
     * @return retail category
     */
    public String getRubro() {
        return rubro;
    }

    /**
     * Returns the store physical address.
     *
     * @return physical address
     */
    public String getDireccion() {
        return direccion;
    }

    /**
     * Returns the store contact phone number.
     *
     * @return contact phone number
     */
    public String getTelefono() {
        return telefono;
    }

    /**
     * Returns the store owner's full name.
     *
     * @return owner full name
     */
    public String getNombreTitular() {
        return nombreTitular;
    }

    /**
     * Returns the store owner's DNI number.
     *
     * @return owner DNI
     */
    public String getDniTitular() {
        return dniTitular;
    }

    /**
     * Returns the store owner's contact email address.
     *
     * @return owner email
     */
    public String getCorreoTitular() {
        return correoTitular;
    }

    /**
     * Returns the 6-digit verification code.
     *
     * @return verification code
     */
    public String getCodigoVerificacion() {
        return codigoVerificacion;
    }

    /**
     * Returns whether the applicant verified the 6-digit confirmation code.
     *
     * @return {@code true} if verified
     */
    public boolean isVerificado() {
        return verificado;
    }

    /**
     * Returns the current affiliation workflow status.
     *
     * @return affiliation status
     */
    public AffiliationStatus getEstado() {
        return estado;
    }

    /**
     * Returns the administrative resolution note or rejection reason.
     *
     * @return resolution note or {@code null}
     */
    public String getMotivoResolucion() {
        return motivoResolucion;
    }

    /**
     * Returns the created store UUID once approved.
     *
     * @return store UUID or {@code null}
     */
    public UUID getIdTiendaCreada() {
        return idTiendaCreada;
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
