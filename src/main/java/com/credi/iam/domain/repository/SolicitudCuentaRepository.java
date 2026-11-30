package com.credi.iam.domain.repository;

import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.SolicitudCuenta;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for {@link SolicitudCuenta} password recovery and closure requests.
 */
public interface SolicitudCuentaRepository extends JpaRepository<SolicitudCuenta, UUID> {

    /**
     * Finds a request by its unique public tracking code ignoring case.
     *
     * @param codigoSeguimiento tracking code such as {@code SOL-2026-XXXX}
     * @return matching account request if present
     */
    Optional<SolicitudCuenta> findByCodigoSeguimientoIgnoreCase(String codigoSeguimiento);

    /**
     * Checks whether a tracking code is already assigned ignoring case.
     *
     * @param codigoSeguimiento candidate tracking code
     * @return {@code true} if already assigned
     */
    boolean existsByCodigoSeguimientoIgnoreCase(String codigoSeguimiento);

    /**
     * Lists all account requests ordered newest first.
     *
     * @return descending list by creation timestamp
     */
    List<SolicitudCuenta> findAllByOrderByCreatedAtDesc();

    /**
     * Finds requests for a specific user filtered by type and status.
     *
     * @param userId target user UUID
     * @param tipo request type
     * @param estado request status
     * @return matching account requests
     */
    List<SolicitudCuenta> findByUserIdAndTipoAndEstado(
            UUID userId,
            AccountRequestType tipo,
            AccountRequestStatus estado);

    /**
     * Finds the newest request for a user matching type and status.
     *
     * @param userId target user UUID
     * @param tipo request type
     * @param estado request status
     * @return newest matching request if present
     */
    Optional<SolicitudCuenta> findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
            UUID userId,
            AccountRequestType tipo,
            AccountRequestStatus estado);
}
