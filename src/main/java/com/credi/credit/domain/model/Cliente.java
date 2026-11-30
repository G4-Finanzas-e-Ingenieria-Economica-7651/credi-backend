package com.credi.credit.domain.model;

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
 * Affiliated store customer entity eligible for commercial credit lines.
 *
 * <p>Scoped strictly to an owning store ({@code id_tienda}) and optionally linked to a
 * portal login account ({@code id_usuario}).</p>
 */
@Entity
@Table(name = "cliente")
public class Cliente {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_cliente", nullable = false, updatable = false)
    private UUID idCliente;

    @Column(name = "id_tienda", nullable = false)
    private UUID storeId;

    @Column(name = "id_usuario", unique = true)
    private UUID userId;

    @Column(name = "codigo_cliente", nullable = false, length = 20)
    private String codigoCliente;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_documento", nullable = false, length = 10)
    private DocumentType tipoDocumento;

    @Column(name = "numero_documento", nullable = false, length = 20)
    private String numeroDocumento;

    @Column(name = "nombres", nullable = false, length = 100)
    private String nombres;

    @Column(name = "apellidos", nullable = false, length = 120)
    private String apellidos;

    @Column(name = "telefono", nullable = false, length = 20)
    private String telefono;

    @Column(name = "direccion", length = 250)
    private String direccion;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private ClientStatus estado;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * Default constructor required by JPA.
     */
    protected Cliente() {
    }

    /**
     * Creates a new customer aggregate belonging to an affiliated store.
     *
     * @param storeId owning store UUID
     * @param userId optional linked portal user UUID
     * @param codigoCliente store-unique customer code such as {@code CLI-001}
     * @param tipoDocumento identity document type
     * @param numeroDocumento identity document number
     * @param nombres customer given names
     * @param apellidos customer family names
     * @param telefono contact or WhatsApp phone number
     * @param direccion optional residential street address
     * @param estado initial customer credit status
     * @param createdAt Lima creation timestamp
     */
    public Cliente(
            UUID storeId,
            UUID userId,
            String codigoCliente,
            DocumentType tipoDocumento,
            String numeroDocumento,
            String nombres,
            String apellidos,
            String telefono,
            String direccion,
            ClientStatus estado,
            LocalDateTime createdAt) {
        this.storeId = storeId;
        this.userId = userId;
        this.codigoCliente = codigoCliente;
        this.tipoDocumento = tipoDocumento;
        this.numeroDocumento = numeroDocumento;
        this.nombres = nombres;
        this.apellidos = apellidos;
        this.telefono = telefono;
        this.direccion = direccion;
        this.estado = estado;
        this.createdAt = createdAt;
    }

    /**
     * Returns the primary key of this customer.
     *
     * @return customer UUID
     */
    public UUID getIdCliente() {
        return idCliente;
    }

    /**
     * Returns the identifier of the store that owns this customer relationship.
     *
     * @return store UUID
     */
    public UUID getStoreId() {
        return storeId;
    }

    /**
     * Returns the optional login user UUID linked to this customer.
     *
     * @return user UUID or {@code null}
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Links or updates the portal user UUID assigned to this customer.
     *
     * @param userId portal user UUID
     */
    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    /**
     * Returns the store-scoped customer code.
     *
     * @return customer code such as {@code CLI-001}
     */
    public String getCodigoCliente() {
        return codigoCliente;
    }

    /**
     * Returns the customer identity document type.
     *
     * @return document type
     */
    public DocumentType getTipoDocumento() {
        return tipoDocumento;
    }

    /**
     * Updates the customer identity document type.
     *
     * @param tipoDocumento new document type
     */
    public void setTipoDocumento(DocumentType tipoDocumento) {
        this.tipoDocumento = tipoDocumento;
    }

    /**
     * Returns the customer identity document number.
     *
     * @return document number
     */
    public String getNumeroDocumento() {
        return numeroDocumento;
    }

    /**
     * Updates the customer identity document number.
     *
     * @param numeroDocumento new document number
     */
    public void setNumeroDocumento(String numeroDocumento) {
        this.numeroDocumento = numeroDocumento;
    }

    /**
     * Returns the customer's given names.
     *
     * @return given names
     */
    public String getNombres() {
        return nombres;
    }

    /**
     * Updates the customer's given names.
     *
     * @param nombres updated given names
     */
    public void setNombres(String nombres) {
        this.nombres = nombres;
    }

    /**
     * Returns the customer's family names.
     *
     * @return family names
     */
    public String getApellidos() {
        return apellidos;
    }

    /**
     * Updates the customer's family names.
     *
     * @param apellidos updated family names
     */
    public void setApellidos(String apellidos) {
        this.apellidos = apellidos;
    }

    /**
     * Returns the concatenated full name of the customer.
     *
     * @return given names followed by family names
     */
    public String getNombreCompleto() {
        return nombres + " " + apellidos;
    }

    /**
     * Returns the customer's contact or WhatsApp phone number.
     *
     * @return phone number
     */
    public String getTelefono() {
        return telefono;
    }

    /**
     * Updates the customer's contact or WhatsApp phone number.
     *
     * @param telefono updated phone number
     */
    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    /**
     * Returns the optional residential address of the customer.
     *
     * @return street address or {@code null}
     */
    public String getDireccion() {
        return direccion;
    }

    /**
     * Updates the optional residential address of the customer.
     *
     * @param direccion updated street address
     */
    public void setDireccion(String direccion) {
        this.direccion = direccion;
    }

    /**
     * Returns the operational status of the customer's credit profile.
     *
     * @return customer status
     */
    public ClientStatus getEstado() {
        return estado;
    }

    /**
     * Updates the operational status of the customer's credit profile.
     *
     * @param estado updated status
     */
    public void setEstado(ClientStatus estado) {
        this.estado = estado;
    }

    /**
     * Returns the Lima creation timestamp of this customer record.
     *
     * @return creation timestamp
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
