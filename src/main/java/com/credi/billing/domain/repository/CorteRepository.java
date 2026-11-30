package com.credi.billing.domain.repository;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for periodic customer {@link Corte} billing statements.
 */
public interface CorteRepository extends JpaRepository<Corte, UUID> {

    /**
     * Lists all cut-off statements for a customer ordered newest first.
     *
     * @param clienteId customer UUID
     * @return cut-off statements descending by cut-off timestamp
     */
    List<Corte> findByClienteIdOrderByFechaHoraCorteDesc(UUID clienteId);

    /**
     * Lists all cut-off statements across a set of store customers ordered newest first.
     *
     * @param clienteIds collection of customer UUIDs belonging to a store
     * @return store-scoped cut-off statements descending by cut-off timestamp
     */
    List<Corte> findByClienteIdInOrderByFechaHoraCorteDesc(Collection<UUID> clienteIds);

    /**
     * Finds all cut-off statements for a customer and cycle timestamp ordered by sequence ascending.
     *
     * @param clienteId customer UUID
     * @param fechaHoraCorte exact cut-off closing timestamp
     * @return cut-off statements in sequence order (primary followed by complementary)
     */
    List<Corte> findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(
            UUID clienteId,
            LocalDateTime fechaHoraCorte);

    /**
     * Finds a specific cut-off statement by customer and cut-off timestamp.
     *
     * @param clienteId customer UUID
     * @param fechaHoraCorte exact cut-off closing timestamp
     * @return matching cut-off statement if already generated
     */
    Optional<Corte> findByClienteIdAndFechaHoraCorte(UUID clienteId, LocalDateTime fechaHoraCorte);

    /**
     * Lists unpaid cut-off statements for a customer sorted oldest due date first.
     *
     * @param clienteId customer UUID
     * @param estados open cut-off statuses (typically {@code GENERADO} and {@code VENCIDO})
     * @return unpaid cut-offs ordered ascending by due date
     */
    List<Corte> findByClienteIdAndEstadoInOrderByFechaPagoAsc(
            UUID clienteId,
            Collection<CutoffStatus> estados);

    /**
     * Finds generated statements whose scheduled payment date has already passed.
     *
     * @param estado expected status ({@code GENERADO})
     * @param referenceDate evaluation date in Lima time
     * @return overdue statements eligible to transition to {@code VENCIDO}
     */
    List<Corte> findByEstadoAndFechaPagoBefore(CutoffStatus estado, LocalDate referenceDate);
}
