package com.credi.iam.domain.repository;

import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for {@link Usuario} platform identity accounts.
 */
public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {

    /**
     * Finds a user account matching the supplied login identifier ignoring case.
     *
     * @param correo email address or login username
     * @return matching user if present
     */
    Optional<Usuario> findByCorreoIgnoreCase(String correo);

    /**
     * Checks whether a login identifier is already registered ignoring case.
     *
     * @param correo candidate email or username
     * @return {@code true} if already in use
     */
    boolean existsByCorreoIgnoreCase(String correo);

    /**
     * Lists all user accounts ordered newest first.
     *
     * @return descending list of platform users
     */
    List<Usuario> findAllByOrderByCreatedAtDesc();

    /**
     * Finds all users assigned to a store with a specific role name.
     *
     * @param storeId affiliated store UUID
     * @param roleName role code such as {@code ADMIN_NEGOCIO}
     * @return matching store user accounts
     */
    List<Usuario> findByStoreIdAndRolNombreOrderByCreatedAtAsc(UUID storeId, String roleName);

    /**
     * Counts users holding a given role and operational status.
     *
     * @param roleName role code
     * @param estado account status
     * @return matching account count
     */
    long countByRolNombreAndEstado(String roleName, UserStatus estado);
}
