package com.credi.credit.domain.repository;

import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.DocumentType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence gateway for store-scoped {@link Cliente} aggregates.
 */
public interface ClienteRepository extends JpaRepository<Cliente, UUID> {

    /**
     * Lists all customers registered under a given store ordered by customer code.
     *
     * @param storeId owning store UUID
     * @return ordered list of store customers
     */
    List<Cliente> findByStoreIdOrderByCodigoClienteAsc(UUID storeId);

    /**
     * Loads a customer verifying strict store tenant ownership.
     *
     * @param idCliente customer UUID
     * @param storeId owning store UUID
     * @return matching customer if owned by the store
     */
    Optional<Cliente> findByIdClienteAndStoreId(UUID idCliente, UUID storeId);

    /**
     * Finds the customer profile linked to a portal user account.
     *
     * @param userId portal user UUID
     * @return matching customer profile if present
     */
    Optional<Cliente> findByUserId(UUID userId);

    /**
     * Checks whether a document number already exists within the store.
     *
     * @param storeId store UUID
     * @param tipoDocumento document type
     * @param numeroDocumento document number
     * @return {@code true} if already registered in the store
     */
    boolean existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
            UUID storeId,
            DocumentType tipoDocumento,
            String numeroDocumento);

    /**
     * Checks whether a customer code is already assigned in the store.
     *
     * @param storeId store UUID
     * @param codigoCliente customer code such as {@code CLI-001}
     * @return {@code true} if the code is already taken in the store
     */
    boolean existsByStoreIdAndCodigoCliente(UUID storeId, String codigoCliente);

    /**
     * Loads a customer row with a pessimistic write lock to serialize concurrent credit originations.
     *
     * @param id customer UUID
     * @return locked customer entity if present
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Cliente c WHERE c.idCliente = :id")
    Optional<Cliente> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Counts customers registered in a store for sequence code generation.
     *
     * @param storeId store UUID
     * @return total registered customer count
     */
    long countByStoreId(UUID storeId);
}
