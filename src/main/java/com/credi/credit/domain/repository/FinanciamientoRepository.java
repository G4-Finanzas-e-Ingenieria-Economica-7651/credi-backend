package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.Financiamiento;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for French-method {@link Financiamiento} installment plans.
 */
public interface FinanciamientoRepository extends JpaRepository<Financiamiento, UUID> {

    /**
     * Retrieves the financing plan linked to a specific installment purchase.
     *
     * @param idCompra purchase UUID
     * @return financing plan if the purchase was financed in installments
     */
    Optional<Financiamiento> findByCompraIdCompra(UUID idCompra);

    /**
     * Batch-loads financing plans for a collection of purchase UUIDs.
     *
     * @param compraIds purchase UUID collection
     * @return matching financing plans
     */
    List<Financiamiento> findByCompraIdCompraIn(Collection<UUID> compraIds);

    /**
     * Retrieves all financing plans belonging to a customer across purchases.
     *
     * @param idCliente customer UUID
     * @return customer financing plans
     */
    List<Financiamiento> findByCompraClienteIdCliente(UUID idCliente);
}
