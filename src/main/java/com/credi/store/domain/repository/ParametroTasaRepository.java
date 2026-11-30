package com.credi.store.domain.repository;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.store.domain.model.ParametroTasa;
import com.credi.store.domain.model.RateKind;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for BCRP {@link ParametroTasa} interest rate ceiling versions.
 */
public interface ParametroTasaRepository extends JpaRepository<ParametroTasa, UUID> {

    /**
     * Lists all rate cap versions ordered newest effective start date first.
     *
     * @return ordered list of rate cap parameters
     */
    List<ParametroTasa> findAllByOrderByVigenteDesdeDescMonedaAscTipoTasaAsc();

    /**
     * Finds a rate cap matching currency, rate kind, and effective start date.
     *
     * @param moneda currency code
     * @param tipoTasa compensatory or moratory classification
     * @param vigenteDesde effective start date
     * @return matching rate cap if present
     */
    Optional<ParametroTasa> findByMonedaAndTipoTasaAndVigenteDesde(
            CurrencyCode moneda,
            RateKind tipoTasa,
            LocalDate vigenteDesde);

    /**
     * Lists all rate caps matching currency and rate kind ordered newest first.
     *
     * @param moneda currency code
     * @param tipoTasa compensatory or moratory classification
     * @return ordered list of rate caps
     */
    List<ParametroTasa> findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
            CurrencyCode moneda,
            RateKind tipoTasa);
}
