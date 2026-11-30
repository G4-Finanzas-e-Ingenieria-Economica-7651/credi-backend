package com.credi.iam.domain.repository;

import com.credi.iam.domain.model.Rol;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for platform authorization {@link Rol} definitions.
 */
public interface RolRepository extends JpaRepository<Rol, Short> {

    /**
     * Finds a platform role by its canonical name.
     *
     * @param nombre role identifier such as {@code ADMIN_NEGOCIO}
     * @return matching role if configured
     */
    Optional<Rol> findByNombre(String nombre);
}
