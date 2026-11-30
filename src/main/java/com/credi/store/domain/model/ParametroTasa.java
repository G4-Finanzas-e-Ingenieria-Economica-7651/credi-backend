package com.credi.store.domain.model;

import com.credi.shared.domain.valueobject.CurrencyCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Regulatory BCRP Circular 0008-2021-BCRP annual effective interest rate cap record.
 *
 * <p>Persisted in {@code parametro_tasa} with explicit effective start and optional end dates
 * per currency and rate classification.</p>
 */
@Entity
@Table(name = "parametro_tasa")
public class ParametroTasa {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_parametro", nullable = false, updatable = false)
    private UUID idParametro;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "moneda", nullable = false, length = 3, columnDefinition = "char(3)")
    private CurrencyCode moneda;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_tasa", nullable = false, length = 20)
    private RateKind tipoTasa;

    @Column(name = "valor_maximo", nullable = false, precision = 18, scale = 10)
    private BigDecimal valorMaximo;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDesde;

    @Column(name = "vigente_hasta")
    private LocalDate vigenteHasta;

    @Column(name = "fuente", nullable = false, columnDefinition = "text")
    private String fuente;

    /**
     * Default constructor required by JPA.
     */
    protected ParametroTasa() {
    }

    /**
     * Creates a new regulatory BCRP interest rate ceiling entry.
     *
     * @param moneda target currency code
     * @param tipoTasa compensatory or moratory rate cap classification
     * @param valorMaximo maximum allowed annual effective rate as a decimal fraction
     * @param vigenteDesde effective start date
     * @param vigenteHasta optional inclusive effective end date
     * @param fuente regulatory circular reference text
     */
    public ParametroTasa(
            CurrencyCode moneda,
            RateKind tipoTasa,
            BigDecimal valorMaximo,
            LocalDate vigenteDesde,
            LocalDate vigenteHasta,
            String fuente) {
        this.moneda = moneda;
        this.tipoTasa = tipoTasa;
        this.valorMaximo = valorMaximo;
        this.vigenteDesde = vigenteDesde;
        this.vigenteHasta = vigenteHasta;
        this.fuente = fuente;
    }

    /**
     * Returns the primary key of this rate cap parameter.
     *
     * @return parameter UUID
     */
    public UUID getIdParametro() {
        return idParametro;
    }

    /**
     * Returns the currency governed by this cap.
     *
     * @return currency code
     */
    public CurrencyCode getMoneda() {
        return moneda;
    }

    /**
     * Returns whether this cap applies to compensatory or moratory rates.
     *
     * @return rate kind
     */
    public RateKind getTipoTasa() {
        return tipoTasa;
    }

    /**
     * Returns the maximum allowed annual effective rate (TEA) as a decimal fraction.
     *
     * @return maximum TEA decimal
     */
    public BigDecimal getValorMaximo() {
        return valorMaximo;
    }

    /**
     * Returns the start date from which this regulatory cap applies.
     *
     * @return effective start date
     */
    public LocalDate getVigenteDesde() {
        return vigenteDesde;
    }

    /**
     * Returns the optional end date until which this regulatory cap applies.
     *
     * @return inclusive end date or {@code null} when open-ended
     */
    public LocalDate getVigenteHasta() {
        return vigenteHasta;
    }

    /**
     * Closes an open-ended cap version when superseded by a newer regulatory release.
     *
     * @param endDate inclusive closing date
     */
    public void setVigenteHasta(LocalDate endDate) {
        this.vigenteHasta = endDate;
    }

    /**
     * Returns the cited BCRP regulatory source string.
     *
     * @return normative reference text
     */
    public String getFuente() {
        return fuente;
    }
}
