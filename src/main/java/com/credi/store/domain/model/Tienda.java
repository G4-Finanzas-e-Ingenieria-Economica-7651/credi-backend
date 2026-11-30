package com.credi.store.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Affiliated retail store tenant entity mapped to the {@code tienda} table.
 *
 * <p>Serves as the primary multi-tenant boundary isolating store catalogs, customers,
 * credit lines, purchases, billing cut-offs, and collections.</p>
 */
@Entity
@Table(name = "tienda")
public class Tienda {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_tienda", nullable = false, updatable = false)
    private UUID idTienda;

    @Column(name = "ruc", nullable = false, unique = true, length = 11)
    private String ruc;

    @Column(name = "razon_social", nullable = false, length = 150)
    private String razonSocial;

    @Column(name = "nombre_comercial", nullable = false, length = 120)
    private String nombreComercial;

    @Column(name = "giro", nullable = false, length = 80)
    private String giro;

    @Column(name = "direccion", nullable = false, length = 200)
    private String direccion;

    @Column(name = "telefono", nullable = false, length = 20)
    private String telefono;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private StoreStatus estado;

    @Column(name = "fecha_baja")
    private LocalDate fechaBaja;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /**
     * Default constructor required by JPA.
     */
    protected Tienda() {
    }

    /**
     * Creates a new affiliated store tenant entity.
     *
     * @param ruc 11-digit Peruvian taxpayer identification number
     * @param razonSocial legal registered corporate name
     * @param nombreComercial commercial display name shown to clients
     * @param giro retail business line category
     * @param direccion physical store street address
     * @param telefono store contact phone number
     * @param estado initial affiliation status
     * @param createdAt Lima creation timestamp
     */
    public Tienda(
            String ruc,
            String razonSocial,
            String nombreComercial,
            String giro,
            String direccion,
            String telefono,
            StoreStatus estado,
            LocalDateTime createdAt) {
        this.ruc = ruc;
        this.razonSocial = razonSocial;
        this.nombreComercial = nombreComercial;
        this.giro = giro;
        this.direccion = direccion;
        this.telefono = telefono;
        this.estado = estado;
        this.createdAt = createdAt;
    }

    /**
     * Marks the store as deactivated and records the deactivation date.
     *
     * @param deactivationDate Lima date when the store was deactivated
     */
    public void deactivate(LocalDate deactivationDate) {
        this.estado = StoreStatus.INACTIVA;
        this.fechaBaja = deactivationDate;
    }

    /**
     * Reactivates a previously deactivated store and clears its deactivation date.
     */
    public void reactivate() {
        this.estado = StoreStatus.ACTIVA;
        this.fechaBaja = null;
    }

    /**
     * Updates the store's contact phone number and physical street address.
     *
     * @param telefono updated contact phone number
     * @param direccion updated physical street address
     */
    public void updateContactInfo(String telefono, String direccion) {
        this.telefono = telefono;
        this.direccion = direccion;
    }

    /**
     * Returns the primary key of this store tenant.
     *
     * @return store UUID
     */
    public UUID getIdTienda() {
        return idTienda;
    }

    /**
     * Returns the 11-digit RUC assigned to this store.
     *
     * @return 11-digit RUC string
     */
    public String getRuc() {
        return ruc;
    }

    /**
     * Returns the legal registered name of the business.
     *
     * @return legal name
     */
    public String getRazonSocial() {
        return razonSocial;
    }

    /**
     * Returns the commercial name displayed on statements and receipts.
     *
     * @return commercial name
     */
    public String getNombreComercial() {
        return nombreComercial;
    }

    /**
     * Returns the store's retail business line.
     *
     * @return business line
     */
    public String getGiro() {
        return giro;
    }

    /**
     * Returns the physical street address of the store.
     *
     * @return street address
     */
    public String getDireccion() {
        return direccion;
    }

    /**
     * Returns the store's contact phone number.
     *
     * @return phone number
     */
    public String getTelefono() {
        return telefono;
    }

    /**
     * Returns the current affiliation status of the store.
     *
     * @return store status
     */
    public StoreStatus getEstado() {
        return estado;
    }

    /**
     * Returns the deactivation date if the store is currently inactive.
     *
     * @return deactivation date or {@code null}
     */
    public LocalDate getFechaBaja() {
        return fechaBaja;
    }

    /**
     * Returns the Lima creation timestamp of this store record.
     *
     * @return creation timestamp
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
