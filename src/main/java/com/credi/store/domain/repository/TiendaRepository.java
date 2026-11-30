package com.credi.store.domain.repository;

import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for affiliated {@link Tienda} store tenant aggregates.
 */
public interface TiendaRepository extends JpaRepository<Tienda, UUID> {

    /**
     * Checks whether a store with the supplied 11-digit RUC already exists.
     *
     * @param ruc 11-digit RUC number
     * @return {@code true} if already registered
     */
    boolean existsByRuc(String ruc);

    /**
     * Counts stores matching a specific affiliation status.
     *
     * @param estado store status
     * @return matching store count
     */
    long countByEstado(StoreStatus estado);

    /**
     * Lists all affiliated stores ordered newest first.
     *
     * @return descending list by creation timestamp
     */
    List<Tienda> findAllByOrderByCreatedAtDesc();
}
