package com.credi.audit;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Persistence gateway for querying and appending {@link Auditoria} trail records.
 */
public interface AuditoriaRepository extends JpaRepository<Auditoria, UUID>, JpaSpecificationExecutor<Auditoria> {

    /**
     * Retrieves all audit entries sorted from newest to oldest.
     *
     * @return chronologically descending list of audit entries
     */
    List<Auditoria> findAllByOrderByFechaHoraDesc();

    /**
     * Retrieves audit entries scoped to a specific store from newest to oldest.
     *
     * @param storeId store tenant identifier
     * @return store-scoped audit entries
     */
    List<Auditoria> findByStoreIdOrderByFechaHoraDesc(UUID storeId);
}
