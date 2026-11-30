package com.credi.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Platform authorization role persisted in the {@code rol} lookup table.
 *
 * <p>Defines the three canonical platform profiles: {@code ADMIN_SISTEMA},
 * {@code ADMIN_NEGOCIO}, and {@code CLIENTE}.</p>
 */
@Entity
@Table(name = "rol")
public class Rol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_rol")
    private Short idRol;

    @Column(name = "nombre", nullable = false, unique = true, length = 40)
    private String nombre;

    @Column(name = "descripcion", length = 200)
    private String descripcion;

    /**
     * Default constructor required by JPA.
     */
    protected Rol() {
    }

    /**
     * Constructs a platform role definition.
     *
     * @param nombre unique role code such as {@code ADMIN_NEGOCIO}
     * @param descripcion human-readable description of granted privileges
     */
    public Rol(String nombre, String descripcion) {
        this.nombre = nombre;
        this.descripcion = descripcion;
    }

    /**
     * Returns the surrogate primary key of the role.
     *
     * @return role identifier
     */
    public Short getIdRol() {
        return idRol;
    }

    /**
     * Returns the unique normalized role code.
     *
     * @return role name
     */
    public String getNombre() {
        return nombre;
    }

    /**
     * Returns the optional descriptive summary of the role.
     *
     * @return role description or {@code null}
     */
    public String getDescripcion() {
        return descripcion;
    }
}
