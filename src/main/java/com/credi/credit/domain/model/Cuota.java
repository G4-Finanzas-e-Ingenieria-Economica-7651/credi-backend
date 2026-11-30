package com.credi.credit.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Single scheduled monthly installment belonging to a {@link Financiamiento} schedule.
 */
@Entity
@Table(name = "cuota")
public class Cuota {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_cuota", nullable = false, updatable = false)
    private UUID idCuota;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_financiamiento", nullable = false)
    private Financiamiento financiamiento;

    @Column(name = "numero_cuota", nullable = false)
    private Short numeroCuota;

    @Column(name = "fecha_vencimiento", nullable = false)
    private LocalDate fechaVencimiento;

    @Column(name = "capital", nullable = false, precision = 14, scale = 2)
    private BigDecimal capital;

    @Column(name = "interes", nullable = false, precision = 14, scale = 2)
    private BigDecimal interes;

    @Column(name = "importe", nullable = false, precision = 14, scale = 2)
    private BigDecimal importe;

    @Column(name = "saldo_insoluto", nullable = false, precision = 14, scale = 2)
    private BigDecimal saldoInsoluto;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private InstallmentStatus estado;

    /**
     * Default constructor required by JPA.
     */
    protected Cuota() {
    }

    /**
     * Creates an installment row within a financing amortization table.
     *
     * @param financiamiento parent financing plan
     * @param numeroCuota 1-based installment index
     * @param fechaVencimiento scheduled payment due date
     * @param capital principal amortization portion
     * @param interes compensatory interest portion
     * @param importe total installment amount ({@code capital + interes})
     * @param saldoInsoluto remaining principal balance after paying this installment
     * @param estado initial installment state
     */
    public Cuota(
            Financiamiento financiamiento,
            Short numeroCuota,
            LocalDate fechaVencimiento,
            BigDecimal capital,
            BigDecimal interes,
            BigDecimal importe,
            BigDecimal saldoInsoluto,
            InstallmentStatus estado) {
        this.financiamiento = financiamiento;
        this.numeroCuota = numeroCuota;
        this.fechaVencimiento = fechaVencimiento;
        this.capital = capital;
        this.interes = interes;
        this.importe = importe;
        this.saldoInsoluto = saldoInsoluto;
        this.estado = estado;
    }

    /**
     * Returns the primary key of this installment.
     *
     * @return installment UUID
     */
    public UUID getIdCuota() {
        return idCuota;
    }

    /**
     * Returns the parent financing plan.
     *
     * @return parent {@link Financiamiento}
     */
    public Financiamiento getFinanciamiento() {
        return financiamiento;
    }

    /**
     * Returns the 1-based installment index.
     *
     * @return installment sequence number
     */
    public Short getNumeroCuota() {
        return numeroCuota;
    }

    /**
     * Returns the scheduled due date of this installment.
     *
     * @return due date
     */
    public LocalDate getFechaVencimiento() {
        return fechaVencimiento;
    }

    /**
     * Returns the principal amortization component of this installment.
     *
     * @return amortized principal
     */
    public BigDecimal getCapital() {
        return capital;
    }

    /**
     * Returns the compensatory interest component of this installment.
     *
     * @return compensatory interest
     */
    public BigDecimal getInteres() {
        return interes;
    }

    /**
     * Returns the total installment payment due.
     *
     * @return installment total
     */
    public BigDecimal getImporte() {
        return importe;
    }

    /**
     * Returns the remaining principal balance after this installment.
     *
     * @return remaining principal balance ({@code 0.00} on final installment)
     */
    public BigDecimal getSaldoInsoluto() {
        return saldoInsoluto;
    }

    /**
     * Returns the current billing state of this installment.
     *
     * @return installment status
     */
    public InstallmentStatus getEstado() {
        return estado;
    }

    /**
     * Updates the billing state of this installment (for cut-off billing or settlement).
     *
     * @param estado updated installment status
     */
    public void setEstado(InstallmentStatus estado) {
        this.estado = estado;
    }
}
