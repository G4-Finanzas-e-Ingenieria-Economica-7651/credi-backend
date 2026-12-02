package com.credi.billing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Periodic billing cut-off statement aggregating collectible capital and compensatory interest.
 */
@Entity
@Table(name = "corte")
public class Corte {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_corte", nullable = false, updatable = false)
    private UUID idCorte;

    @Column(name = "id_cliente", nullable = false)
    private UUID clienteId;

    @Column(name = "fecha_hora_corte", nullable = false)
    private LocalDateTime fechaHoraCorte;

    @Column(name = "fecha_pago", nullable = false)
    private LocalDate fechaPago;

    @Column(name = "capital_exigible", nullable = false, precision = 14, scale = 2)
    private BigDecimal capitalExigible;

    @Column(name = "interes_compensatorio", nullable = false, precision = 14, scale = 2)
    private BigDecimal interesCompensatorio;

    @Column(name = "total_corte", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalCorte;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private CutoffStatus estado;

    @Column(name = "secuencia", nullable = false)
    private Short secuencia = 1;

    @Column(name = "id_condicion")
    private UUID condicionId;

    /**
     * Default constructor required by JPA.
     */
    protected Corte() {
    }

    /**
     * Creates a primary cut-off statement (sequence 1) for a customer billing period.
     *
     * @param clienteId customer UUID
     * @param fechaHoraCorte exact closing timestamp of the billing cycle
     * @param fechaPago scheduled payment due date
     * @param capitalExigible total collectible principal across included items
     * @param interesCompensatorio total compensatory interest across included items
     * @param totalCorte aggregate statement total excluding moratory interest
     * @param estado initial statement state
     */
    public Corte(
            UUID clienteId,
            LocalDateTime fechaHoraCorte,
            LocalDate fechaPago,
            BigDecimal capitalExigible,
            BigDecimal interesCompensatorio,
            BigDecimal totalCorte,
            CutoffStatus estado) {
        this(
                clienteId,
                fechaHoraCorte,
                fechaPago,
                capitalExigible,
                interesCompensatorio,
                totalCorte,
                estado,
                (short) 1);
    }

    /**
     * Creates a cut-off statement with an explicit sequence number for complementary cycles.
     *
     * @param clienteId customer UUID
     * @param fechaHoraCorte exact closing timestamp of the billing cycle
     * @param fechaPago scheduled payment due date
     * @param capitalExigible total collectible principal across included items
     * @param interesCompensatorio total compensatory interest across included items
     * @param totalCorte aggregate statement total excluding moratory interest
     * @param estado initial statement state
     * @param secuencia cycle sequence number (1 for primary, 2+ for complementary)
     */
    public Corte(
            UUID clienteId,
            LocalDateTime fechaHoraCorte,
            LocalDate fechaPago,
            BigDecimal capitalExigible,
            BigDecimal interesCompensatorio,
            BigDecimal totalCorte,
            CutoffStatus estado,
            Short secuencia) {
        this.clienteId = clienteId;
        this.fechaHoraCorte = fechaHoraCorte;
        this.fechaPago = fechaPago;
        this.capitalExigible = capitalExigible;
        this.interesCompensatorio = interesCompensatorio;
        this.totalCorte = totalCorte;
        this.estado = estado;
        this.secuencia = secuencia != null ? secuencia : (short) 1;
    }

    /**
     * Returns the primary key of this cut-off statement.
     *
     * @return cut-off UUID
     */
    public UUID getIdCorte() {
        return idCorte;
    }

    /**
     * Returns the customer UUID owning this statement.
     *
     * @return customer UUID
     */
    public UUID getClienteId() {
        return clienteId;
    }

    /**
     * Returns the exact closing timestamp of the billing cut-off.
     *
     * @return cut-off timestamp
     */
    public LocalDateTime getFechaHoraCorte() {
        return fechaHoraCorte;
    }

    /**
     * Returns the scheduled payment due date before mora begins accruing.
     *
     * @return payment due date
     */
    public LocalDate getFechaPago() {
        return fechaPago;
    }

    /**
     * Returns the collectible principal included in this cut-off statement.
     *
     * @return collectible principal
     */
    public BigDecimal getCapitalExigible() {
        return capitalExigible;
    }

    /**
     * Returns the compensatory interest included in this cut-off statement.
     *
     * @return compensatory interest
     */
    public BigDecimal getInteresCompensatorio() {
        return interesCompensatorio;
    }

    /**
     * Returns the total statement amount prior to any late moratory interest.
     *
     * @return cut-off total
     */
    public BigDecimal getTotalCorte() {
        return totalCorte;
    }

    /**
     * Returns the settlement status of this cut-off statement.
     *
     * @return cut-off status
     */
    public CutoffStatus getEstado() {
        return estado;
    }

    /**
     * Updates the settlement status of this cut-off statement.
     *
     * @param estado updated cut-off status
     */
    public void setEstado(CutoffStatus estado) {
        this.estado = estado;
    }

    /**
     * Returns the sequence number of this cut-off statement within its billing cycle.
     *
     * @return sequence number starting at 1
     */
    public Short getSecuencia() {
        return secuencia;
    }

    /**
     * Accumulates newly billed principal and compensatory interest into an unpaid cut-off statement.
     *
     * @param addCapital additional collectible principal to append
     * @param addCompInterest additional compensatory interest to append
     * @throws IllegalStateException if the statement is already {@code PAGADO}
     */
    public void addUnbilledItems(BigDecimal addCapital, BigDecimal addCompInterest) {
        if (this.estado == CutoffStatus.PAGADO) {
            throw new IllegalStateException("Cannot append unbilled items to a settled cut-off.");
        }
        BigDecimal baseCapital = this.capitalExigible == null ? BigDecimal.ZERO : this.capitalExigible;
        BigDecimal baseInterest = this.interesCompensatorio == null ? BigDecimal.ZERO : this.interesCompensatorio;
        BigDecimal extraCapital = addCapital == null ? BigDecimal.ZERO : addCapital;
        BigDecimal extraInterest = addCompInterest == null ? BigDecimal.ZERO : addCompInterest;
        this.capitalExigible = baseCapital.add(extraCapital).setScale(2, RoundingMode.HALF_UP);
        this.interesCompensatorio = baseInterest.add(extraInterest).setScale(2, RoundingMode.HALF_UP);
        this.totalCorte = this.capitalExigible.add(this.interesCompensatorio).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Returns the credit-condition version in force when the statement was issued.
     *
     * @return agreed condition identifier, or {@code null} for legacy rows
     */
    public UUID getCondicionId() {
        return condicionId;
    }

    /**
     * Pins the credit-condition version that governs overdue charges of this statement.
     *
     * @param condicionId agreed condition identifier
     */
    public void setCondicionId(UUID condicionId) {
        this.condicionId = condicionId;
    }
}
