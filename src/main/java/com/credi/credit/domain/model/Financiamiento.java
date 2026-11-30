package com.credi.credit.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * French-method installment financing parameters recorded for a {@link Compra}.
 *
 * <p>Captures the total grace days until the cycle payment date, the resulting capitalized
 * principal {@code P'}, the 30-day effective monthly rate ({@code TEM}), and the constant
 * periodic installment {@code R}.</p>
 */
@Entity
@Table(name = "financiamiento")
public class Financiamiento {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_financiamiento", nullable = false, updatable = false)
    private UUID idFinanciamiento;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_compra", nullable = false, unique = true)
    private Compra compra;

    @Column(name = "capital_inicial", nullable = false, precision = 14, scale = 2)
    private BigDecimal capitalInicial;

    @Column(name = "dias_gracia", nullable = false)
    private Short diasGracia;

    @Column(name = "capital_capitalizado", nullable = false, precision = 14, scale = 2)
    private BigDecimal capitalCapitalizado;

    @Column(name = "tasa_mensual", nullable = false, precision = 18, scale = 10)
    private BigDecimal tasaMensual;

    @Column(name = "fecha_primer_pago", nullable = false)
    private LocalDate fechaPrimerPago;

    @Column(name = "numero_cuotas", nullable = false)
    private Short numeroCuotas;

    @Column(name = "cuota_constante", nullable = false, precision = 14, scale = 2)
    private BigDecimal cuotaConstante;

    /**
     * Default constructor required by JPA.
     */
    protected Financiamiento() {
    }

    /**
     * Creates a financing header for an installment purchase.
     *
     * @param compra financed credit purchase
     * @param capitalInicial original purchase principal
     * @param diasGracia total grace days between purchase date and cycle payment date
     * @param capitalCapitalizado capitalized principal after total grace
     * @param tasaMensual effective monthly rate ({@code TEM}) rounded to 10 decimals
     * @param fechaPrimerPago due date of installment 1
     * @param numeroCuotas contracted installment count
     * @param cuotaConstante constant French-method installment amount
     */
    public Financiamiento(
            Compra compra,
            BigDecimal capitalInicial,
            Short diasGracia,
            BigDecimal capitalCapitalizado,
            BigDecimal tasaMensual,
            LocalDate fechaPrimerPago,
            Short numeroCuotas,
            BigDecimal cuotaConstante) {
        this.compra = compra;
        this.capitalInicial = capitalInicial;
        this.diasGracia = diasGracia;
        this.capitalCapitalizado = capitalCapitalizado;
        this.tasaMensual = tasaMensual;
        this.fechaPrimerPago = fechaPrimerPago;
        this.numeroCuotas = numeroCuotas;
        this.cuotaConstante = cuotaConstante;
    }

    /**
     * Returns the primary key of this financing record.
     *
     * @return financing UUID
     */
    public UUID getIdFinanciamiento() {
        return idFinanciamiento;
    }

    /**
     * Returns the financed credit purchase.
     *
     * @return parent {@link Compra}
     */
    public Compra getCompra() {
        return compra;
    }

    /**
     * Returns the initial purchase principal prior to grace capitalization.
     *
     * @return initial principal
     */
    public BigDecimal getCapitalInicial() {
        return capitalInicial;
    }

    /**
     * Returns the count of total grace days applied before amortization begins.
     *
     * @return grace day count
     */
    public Short getDiasGracia() {
        return diasGracia;
    }

    /**
     * Returns the capitalized principal {@code P'} at the start of the installment schedule.
     *
     * @return capitalized principal
     */
    public BigDecimal getCapitalCapitalizado() {
        return capitalCapitalizado;
    }

    /**
     * Returns the 30-day effective monthly rate used to amortize the balance.
     *
     * @return effective monthly rate
     */
    public BigDecimal getTasaMensual() {
        return tasaMensual;
    }

    /**
     * Returns the due date of the first monthly installment.
     *
     * @return first installment due date
     */
    public LocalDate getFechaPrimerPago() {
        return fechaPrimerPago;
    }

    /**
     * Returns the total number of installments.
     *
     * @return installment count
     */
    public Short getNumeroCuotas() {
        return numeroCuotas;
    }

    /**
     * Returns the constant monthly French-method installment amount.
     *
     * @return constant installment amount
     */
    public BigDecimal getCuotaConstante() {
        return cuotaConstante;
    }
}
