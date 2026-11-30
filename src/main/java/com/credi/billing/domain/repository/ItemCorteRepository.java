package com.credi.billing.domain.repository;

import com.credi.billing.domain.model.ItemCorte;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence gateway for {@link ItemCorte} billing statement line items.
 */
public interface ItemCorteRepository extends JpaRepository<ItemCorte, UUID> {

    /**
     * Lists all line items belonging to a cut-off statement.
     *
     * @param idCorte cut-off UUID
     * @return statement line items ordered by item type
     */
    List<ItemCorte> findByCorteIdCorteOrderByTipoItemAsc(UUID idCorte);

    /**
     * Checks whether a single-payment purchase has already been billed into any cut-off.
     *
     * @param compraId purchase UUID
     * @return {@code true} if billed in an existing cut-off
     */
    boolean existsByCompraId(UUID compraId);

    /**
     * Checks whether an installment has already been billed into any cut-off.
     *
     * @param cuotaId installment UUID
     * @return {@code true} if billed in an existing cut-off
     */
    boolean existsByCuotaId(UUID cuotaId);

    /**
     * Retrieves the set of single-payment purchase UUIDs already billed for a customer.
     *
     * @param clienteId customer UUID
     * @return set of billed purchase UUIDs
     */
    @Query("SELECT ic.compraId FROM ItemCorte ic WHERE ic.corte.clienteId = :clienteId AND ic.compraId IS NOT NULL")
    Set<UUID> findBilledCompraIdsByClienteId(@Param("clienteId") UUID clienteId);

    /**
     * Retrieves the set of installment UUIDs already billed for a customer.
     *
     * @param clienteId customer UUID
     * @return set of billed installment UUIDs
     */
    @Query("SELECT ic.cuotaId FROM ItemCorte ic WHERE ic.corte.clienteId = :clienteId AND ic.cuotaId IS NOT NULL")
    Set<UUID> findBilledCuotaIdsByClienteId(@Param("clienteId") UUID clienteId);
}
