package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence gateway for commercial credit {@link Compra} records.
 */
public interface CompraRepository extends JpaRepository<Compra, UUID> {

    /**
     * Lists all purchases for a customer ordered from newest to oldest.
     *
     * @param idCliente customer UUID
     * @return purchase list sorted descending by purchase timestamp
     */
    List<Compra> findByClienteIdClienteOrderByFechaHoraDesc(UUID idCliente);

    /**
     * Pages customer purchases ordered from newest to oldest.
     *
     * @param idCliente customer UUID
     * @param pageable page request parameters
     * @return bounded page of purchases
     */
    Page<Compra> findByClienteIdClienteOrderByFechaHoraDesc(UUID idCliente, Pageable pageable);

    /**
     * Lists unbilled purchases of a given modality and status for a customer.
     *
     * @param idCliente customer UUID
     * @param modalidad purchase modality
     * @param estado active purchase status
     * @return unbilled purchases ordered newest first
     */
    @Query("SELECT co FROM Compra co "
            + "WHERE co.cliente.idCliente = :idCliente "
            + "AND co.modalidad = :modalidad "
            + "AND co.estado = :estado "
            + "AND NOT EXISTS (SELECT 1 FROM ItemCorte ic WHERE ic.compraId = co.idCompra) "
            + "ORDER BY co.fechaHora DESC")
    List<Compra> findUnbilledPurchases(
            @Param("idCliente") UUID idCliente,
            @Param("modalidad") PurchaseModality modalidad,
            @Param("estado") PurchaseStatus estado);

    /**
     * Fetches the next sequential ticket number from PostgreSQL sequence {@code compra_ticket_seq}.
     *
     * @return next positive ticket sequence number
     */
    @Query(value = "SELECT nextval('compra_ticket_seq')", nativeQuery = true)
    long nextTicketSequence();

    /**
     * Loads a purchase verifying strict store tenant ownership through its customer.
     *
     * @param idCompra purchase UUID
     * @param storeId store UUID
     * @return matching purchase when owned by the store
     */
    Optional<Compra> findByIdCompraAndClienteStoreId(UUID idCompra, UUID storeId);

    /**
     * Lists customer purchases filtered by settlement status.
     *
     * @param idCliente customer UUID
     * @param estado purchase status
     * @return matching purchases ordered newest first
     */
    List<Compra> findByClienteIdClienteAndEstadoOrderByFechaHoraDesc(UUID idCliente, PurchaseStatus estado);

    /**
     * Finds registered single-payment purchases eligible for billing at a cut-off timestamp.
     *
     * @param idCliente customer UUID
     * @param modalidad purchase modality
     * @param estado active purchase status
     * @param fechaHoraCorte inclusive cycle cut-off timestamp
     * @return qualifying purchases ordered chronologically
     */
    List<Compra> findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
            UUID idCliente,
            PurchaseModality modalidad,
            PurchaseStatus estado,
            LocalDateTime fechaHoraCorte);

    /**
     * Counts all purchases originated in a store for receipt ticket numbering.
     *
     * @param storeId store UUID
     * @return total purchase count across the store
     */
    long countByClienteStoreId(UUID storeId);
}
