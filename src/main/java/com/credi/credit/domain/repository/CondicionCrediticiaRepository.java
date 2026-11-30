package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.CondicionCrediticia;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for versioned {@link CondicionCrediticia} credit contracts.
 */
public interface CondicionCrediticiaRepository extends JpaRepository<CondicionCrediticia, UUID> {

    /**
     * Retrieves the currently active credit condition for a customer ({@code vigente_hasta IS NULL}).
     *
     * @param idCliente customer UUID
     * @return active credit condition if configured
     */
    Optional<CondicionCrediticia> findByClienteIdClienteAndVigenteHastaIsNull(UUID idCliente);

    /**
     * Lists all historical and current credit condition versions for a customer.
     *
     * @param idCliente customer UUID
     * @return descending list by validity start timestamp
     */
    List<CondicionCrediticia> findByClienteIdClienteOrderByVigenteDesdeDesc(UUID idCliente);
}
