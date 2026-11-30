package com.credi.store.domain.repository;

import com.credi.store.domain.model.AffiliationStatus;
import com.credi.store.domain.model.SolicitudAfiliacionTienda;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for {@link SolicitudAfiliacionTienda} public store onboarding requests.
 */
public interface SolicitudAfiliacionTiendaRepository extends JpaRepository<SolicitudAfiliacionTienda, UUID> {

    /**
     * Finds a store affiliation request by its public tracking code ignoring case.
     *
     * @param codigoSeguimiento tracking code such as {@code AFI-2026-XXXX}
     * @return matching affiliation request if present
     */
    Optional<SolicitudAfiliacionTienda> findByCodigoSeguimientoIgnoreCase(String codigoSeguimiento);

    /**
     * Checks whether a tracking code already exists ignoring case.
     *
     * @param codigoSeguimiento candidate tracking code
     * @return {@code true} if already assigned
     */
    boolean existsByCodigoSeguimientoIgnoreCase(String codigoSeguimiento);

    /**
     * Checks whether an affiliation request with the given RUC already exists in any of the given states.
     *
     * @param ruc 11-digit RUC
     * @param estados active pending states
     * @return {@code true} if a matching pending request exists
     */
    boolean existsByRucAndEstadoIn(String ruc, Collection<AffiliationStatus> estados);

    /**
     * Lists all store affiliation requests ordered newest first.
     *
     * @return descending list by creation timestamp
     */
    List<SolicitudAfiliacionTienda> findAllByOrderByCreatedAtDesc();
}
