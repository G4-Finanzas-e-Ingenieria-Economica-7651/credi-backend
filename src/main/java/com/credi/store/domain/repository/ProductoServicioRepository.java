package com.credi.store.domain.repository;

import com.credi.store.domain.model.ProductoServicio;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for store-scoped {@link ProductoServicio} catalog items.
 */
public interface ProductoServicioRepository extends JpaRepository<ProductoServicio, UUID> {

    /**
     * Lists all catalog items belonging to a store ordered alphabetically by code.
     *
     * @param storeId owning store UUID
     * @return ordered store catalog items
     */
    List<ProductoServicio> findByStoreIdOrderByCodigoAsc(UUID storeId);

    /**
     * Loads a product verifying strict store tenant ownership.
     *
     * @param idProducto product UUID
     * @param storeId owning store UUID
     * @return matching product when owned by the store
     */
    Optional<ProductoServicio> findByIdProductoAndStoreId(UUID idProducto, UUID storeId);

    /**
     * Checks whether a product code already exists inside a store ignoring case.
     *
     * @param storeId owning store UUID
     * @param codigo product code
     * @return {@code true} if the code is already registered in the store
     */
    boolean existsByStoreIdAndCodigoIgnoreCase(UUID storeId, String codigo);
}
