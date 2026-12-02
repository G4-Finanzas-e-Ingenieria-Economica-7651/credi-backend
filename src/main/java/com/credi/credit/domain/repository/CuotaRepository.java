package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence gateway for scheduled {@link Cuota} installment rows.
 */
public interface CuotaRepository extends JpaRepository<Cuota, UUID> {

    /**
     * Lists all installments of a financing schedule ordered by installment number.
     *
     * @param idFinanciamiento financing UUID
     * @return ordered amortization schedule
     */
    List<Cuota> findByFinanciamientoIdFinanciamientoOrderByNumeroCuotaAsc(UUID idFinanciamiento);

    /**
     * Batch-loads all installments for a collection of financing plans ordered by installment number.
     *
     * @param financiamientoIds financing UUID collection
     * @return ordered installment rows
     */
    List<Cuota> findByFinanciamientoIdFinanciamientoInOrderByNumeroCuotaAsc(Collection<UUID> financiamientoIds);

    /**
     * Sums unbilled active installments for a customer directly in the database.
     *
     * @param idCliente customer UUID
     * @param estados active installment statuses
     * @param compraEstado parent purchase status (typically {@code REGISTRADA})
     * @return aggregate unbilled installment amount
     */
    @Query("SELECT COALESCE(SUM(c.importe), 0) FROM Cuota c "
            + "WHERE c.financiamiento.compra.cliente.idCliente = :idCliente "
            + "AND c.estado IN :estados "
            + "AND c.financiamiento.compra.estado = :compraEstado "
            + "AND NOT EXISTS (SELECT 1 FROM ItemCorte ic WHERE ic.cuotaId = c.idCuota)")
    BigDecimal sumUnbilledInstallmentsAmount(
            @Param("idCliente") UUID idCliente,
            @Param("estados") Collection<InstallmentStatus> estados,
            @Param("compraEstado") PurchaseStatus compraEstado);

    /**
     * Lists installments of a customer not yet billed into any cut-off statement, earliest first.
     *
     * @param idCliente customer UUID
     * @param estados installment statuses to include
     * @param compraEstado parent purchase status (typically {@code REGISTRADA})
     * @return unbilled installments ordered by due date
     */
    @Query("SELECT c FROM Cuota c "
            + "WHERE c.financiamiento.compra.cliente.idCliente = :idCliente "
            + "AND c.estado IN :estados "
            + "AND c.financiamiento.compra.estado = :compraEstado "
            + "AND NOT EXISTS (SELECT 1 FROM ItemCorte ic WHERE ic.cuotaId = c.idCuota) "
            + "ORDER BY c.fechaVencimiento ASC")
    List<Cuota> findUnbilledInstallments(
            @Param("idCliente") UUID idCliente,
            @Param("estados") Collection<InstallmentStatus> estados,
            @Param("compraEstado") PurchaseStatus compraEstado);

    /**
     * Lists installments for a customer matching any of the supplied statuses.
     *
     * @param idCliente customer UUID
     * @param estados target installment statuses
     * @return matching installments sorted by due date
     */
    List<Cuota> findByFinanciamientoCompraClienteIdClienteAndEstadoInOrderByFechaVencimientoAsc(
            UUID idCliente,
            Collection<InstallmentStatus> estados);

    /**
     * Finds pending installments due on or before a cut-off billing payment date.
     *
     * @param idCliente customer UUID
     * @param estado expected status (typically {@link InstallmentStatus#PENDIENTE})
     * @param fechaVencimiento inclusive due date threshold
     * @return qualifying installments sorted chronologically
     */
    @Query("SELECT c FROM Cuota c "
            + "WHERE c.financiamiento.compra.cliente.idCliente = :idCliente "
            + "AND c.estado = :estado "
            + "AND c.fechaVencimiento <= :fechaVencimiento "
            + "ORDER BY c.fechaVencimiento ASC")
    List<Cuota> findEligibleForCutoff(
            @Param("idCliente") UUID idCliente,
            @Param("estado") InstallmentStatus estado,
            @Param("fechaVencimiento") LocalDate fechaVencimiento);
}
