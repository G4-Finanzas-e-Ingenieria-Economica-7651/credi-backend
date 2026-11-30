package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.DetalleCompra;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for {@link DetalleCompra} purchase line items.
 */
public interface DetalleCompraRepository extends JpaRepository<DetalleCompra, UUID> {

    /**
     * Retrieves all product lines of a purchase in ascending sequence order.
     *
     * @param idCompra purchase UUID
     * @return ordered list of line items
     */
    List<DetalleCompra> findByCompraIdCompraOrderByNumeroLineaAsc(UUID idCompra);
}
