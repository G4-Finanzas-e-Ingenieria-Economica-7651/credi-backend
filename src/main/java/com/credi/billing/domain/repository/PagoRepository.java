package com.credi.billing.domain.repository;

import com.credi.billing.domain.model.Pago;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
     * Finds the direct settlement payment recorded for an unbilled purchase.
     *
     * @param compraId purchase UUID
     * @return payment receipt if settled directly
     */
    Optional<Pago> findByCompraId(UUID compraId);

    /**
     * Checks whether a purchase has already been settled directly via early settlement.
     *
     * @param compraId purchase UUID
     * @return {@code true} if settled directly
     */
    boolean existsByCompraId(UUID compraId);

    /**
     * Lists all cut-off payments made by a customer ordered newest first.
     *
     * @param clienteId customer UUID
     * @return payment receipts ordered descending by collection timestamp
     */
    List<Pago> findByCorteClienteIdOrderByFechaHoraDesc(UUID clienteId);

    /**
     * Lists all cut-off and direct purchase payments made by a customer ordered newest first.
     *
     * @param clienteId customer UUID
     * @return all customer payment receipts ordered descending by collection timestamp
     */
    @Query("SELECT p FROM Pago p LEFT JOIN p.corte c "
            + "WHERE (c IS NOT NULL AND c.clienteId = :clienteId) "
            + "OR p.compraId IN (SELECT co.idCompra FROM Compra co WHERE co.cliente.idCliente = :clienteId) "
            + "ORDER BY p.fechaHora DESC")
    List<Pago> findAllByClienteIdOrderByFechaHoraDesc(@Param("clienteId") UUID clienteId);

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
