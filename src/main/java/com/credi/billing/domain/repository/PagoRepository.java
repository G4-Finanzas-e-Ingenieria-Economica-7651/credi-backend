package com.credi.billing.domain.repository;

import com.credi.billing.domain.model.Pago;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Persistence gateway for {@link Pago} settlement receipts.
 */
public interface PagoRepository extends JpaRepository<Pago, UUID> {

    /**
     * Finds the settlement payment recorded for a specific cut-off statement.
     *
     * @param idCorte cut-off UUID
     * @return payment receipt if the cut-off has been settled
     */
    Optional<Pago> findByCorteIdCorte(UUID idCorte);

    /**
     * Lists all payments made by a customer ordered newest first.
     *
     * @param clienteId customer UUID
     * @return payment receipts ordered descending by collection timestamp
     */
    List<Pago> findByCorteClienteIdOrderByFechaHoraDesc(UUID clienteId);

    /**
     * Lists all payments across a collection of store customers ordered newest first.
     *
     * @param clienteIds store customer UUIDs
     * @return store-scoped payment receipts ordered newest first
     */
    List<Pago> findByCorteClienteIdInOrderByFechaHoraDesc(Collection<UUID> clienteIds);

    /**
     * Fetches the next sequential receipt folio number from PostgreSQL sequence {@code pago_folio_seq}.
     *
     * @return next positive payment folio number
     */
    @Query(value = "SELECT nextval('pago_folio_seq')", nativeQuery = true)
    long nextFolioSequence();
}
