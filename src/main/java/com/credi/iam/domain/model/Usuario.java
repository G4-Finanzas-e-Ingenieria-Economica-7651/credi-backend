package com.credi.iam.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Platform user account entity mapped to the {@code usuario} table.
 *
 * <p>Stores BCrypt-hashed credentials, role assignment, optional store tenant scope,
 * and lifecycle state governing portal authentication.</p>
 */
@Entity
@Table(name = "usuario")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_usuario", nullable = false, updatable = false)
    private UUID idUsuario;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "id_rol", nullable = false)
    private Rol rol;

    @Column(name = "id_tienda")
    private UUID storeId;

    @Column(name = "correo", nullable = false, unique = true, length = 254)
    private String correo;

    @Column(name = "nombre_completo", nullable = false, length = 150)
    private String nombreCompleto;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private UserStatus estado;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    /**
     * Default constructor required by JPA.
     */
    protected Usuario() {
    }

    /**
     * Creates a new platform user account with a pre-hashed BCrypt password.
     *
     * @param rol assigned authorization role
     * @param storeId owning store UUID for store/client users, or {@code null} for system admins
     * @param correo unique login identifier or email address
     * @param nombreCompleto user display full name
     * @param passwordHash BCrypt-hashed secret
     * @param estado initial account operational status
     * @param createdAt Lima creation timestamp
     */
    public Usuario(
            Rol rol,
            UUID storeId,
            String correo,
            String nombreCompleto,
            String passwordHash,
            UserStatus estado,
            LocalDateTime createdAt) {
        this.rol = rol;
        this.storeId = storeId;
        this.correo = correo;
        this.nombreCompleto = nombreCompleto;
        this.passwordHash = passwordHash;
        this.estado = estado;
        this.createdAt = createdAt;
    }

    /**
     * Returns the primary key of this user account.
     *
     * @return user UUID
     */
    public UUID getIdUsuario() {
        return idUsuario;
    }

    /**
     * Returns the authorization role assigned to this user.
     *
     * @return user {@link Rol}
     */
    public Rol getRol() {
        return rol;
    }

    /**
     * Returns the store tenant identifier bound to this account when applicable.
     *
     * @return store UUID or {@code null} for {@code ADMIN_SISTEMA}
     */
    public UUID getStoreId() {
        return storeId;
    }

    /**
     * Returns the unique login username or email address.
     *
     * @return login identifier
     */
    public String getCorreo() {
        return correo;
    }

    /**
     * Returns the full display name of the user.
     *
     * @return full name
     */
    public String getNombreCompleto() {
        return nombreCompleto;
    }

    /**
     * Updates the full display name of the user.
     *
     * @param nombreCompleto updated full name
     */
    public void setNombreCompleto(String nombreCompleto) {
        this.nombreCompleto = nombreCompleto;
    }

    /**
     * Returns the BCrypt password hash stored for verification.
     *
     * @return BCrypt password hash
     */
    public String getPasswordHash() {
        return passwordHash;
    }

    /**
     * Replaces the BCrypt password hash when issuing a temporary password reset.
     *
     * @param passwordHash new BCrypt-encoded password hash
     */
    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /**
     * Returns the current operational account status.
     *
     * @return user status
     */
    public UserStatus getEstado() {
        return estado;
    }

    /**
     * Updates the operational account status.
     *
     * @param estado updated user status
     */
    public void setEstado(UserStatus estado) {
        this.estado = estado;
    }

    /**
     * Returns the Lima creation timestamp of this user account.
     *
     * @return creation timestamp
     */
    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /**
     * Returns whether the user must change their password before accessing the portal.
     *
     * @return {@code true} when a password change is required
     */
    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    /**
     * Updates the mandatory password-change flag for this user account.
     *
     * @param mustChangePassword {@code true} to require password rotation on next access
     */
    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }
}
