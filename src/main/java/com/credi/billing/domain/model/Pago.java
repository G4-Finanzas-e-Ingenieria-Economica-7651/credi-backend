package com.credi.billing.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Full settlement payment recorded against a {@link Corte} or directly against an unbilled purchase
 * following Art. 1221 and Art. 1257 C.C.
 */
@Entity
@Table(name = "pago")
public class Pago {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_pago", nullable = false, updatable = false)
    private UUID idPago;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_corte", unique = true)
    private Corte corte;

    @Column(name = "id_compra")
    private UUID compraId;

    @Column(name = "id_usuario_registro", nullable = false)
    private UUID registeredByUserId;

    @Column(name = "fecha_hora", nullable = false)
    private LocalDateTime fechaHora;

    @Column(name = "monto_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal montoTotal;

    @Column(name = "interes_moratorio", nullable = false, precision = 14, scale = 2)
    private BigDecimal interesMoratorio;

    @Column(name = "interes_compensatorio", nullable = false, precision = 14, scale = 2)
    private BigDecimal interesCompensatorio;

    @Column(name = "interes_comp_adicional", nullable = false, precision = 14, scale = 2)
    private BigDecimal interesCompAdicional = ZERO_MONEY;

    @Column(name = "capital", nullable = false, precision = 14, scale = 2)
    private BigDecimal capital;

    @Enumerated(EnumType.STRING)
    @Column(name = "medio_pago", nullable = false, length = 20)
    private PaymentMethod medioPago;

    @Column(name = "nro_operacion", length = 30)
    private String nroOperacion;

    @Column(name = "codigo_comprobante", nullable = false, unique = true, length = 20)
    private String codigoComprobante;

    /**
     * Default constructor required by JPA.
     */
    protected Pago() {
    }

    /**
     * Creates a full settlement payment record with legally imputed components.
     *
     * @param corte settled cut-off statement
     * @param registeredByUserId store operator recording the collection
     * @param fechaHora Lima collection timestamp
     * @param montoTotal total collected amount
     * @param interesMoratorio first allocation: moratory interest settled
     * @param interesCompensatorio second allocation: compensatory interest settled
     * @param capital third allocation: principal settled
     * @param medioPago payment tender used
     * @param nroOperacion voucher or operation reference required for electronic tenders
     */
    public Pago(
            Corte corte,
            UUID registeredByUserId,
            LocalDateTime fechaHora,
            BigDecimal montoTotal,
            BigDecimal interesMoratorio,
            BigDecimal interesCompensatorio,
            BigDecimal capital,
            PaymentMethod medioPago,
            String nroOperacion) {
        this(
                corte,
                registeredByUserId,
                fechaHora,
                montoTotal,
                interesMoratorio,
                interesCompensatorio,
                capital,
                medioPago,
                nroOperacion,
                null);
    }

    /**
     * Creates a full settlement payment record with an assigned human-readable receipt code.
     *
     * @param corte settled cut-off statement
     * @param registeredByUserId store operator recording the collection
     * @param fechaHora Lima collection timestamp
     * @param montoTotal total collected amount
     * @param interesMoratorio first allocation: moratory interest settled
     * @param interesCompensatorio second allocation: compensatory interest settled
     * @param capital third allocation: principal settled
     * @param medioPago payment tender used
     * @param nroOperacion voucher or operation reference required for electronic tenders
     * @param codigoComprobante sequential human-readable receipt code (e.g. {@code PAG-0001})
     */
    public Pago(
            Corte corte,
            UUID registeredByUserId,
            LocalDateTime fechaHora,
            BigDecimal montoTotal,
            BigDecimal interesMoratorio,
            BigDecimal interesCompensatorio,
            BigDecimal capital,
            PaymentMethod medioPago,
            String nroOperacion,
            String codigoComprobante) {
        this(
                corte,
                null,
                registeredByUserId,
                fechaHora,
                montoTotal,
                interesMoratorio,
                interesCompensatorio,
                ZERO_MONEY,
                capital,
                medioPago,
                nroOperacion,
                codigoComprobante);
    }

    /**
     * Creates a full settlement payment record including additional overdue compensatory interest.
     *
     * @param corte settled cut-off statement
     * @param registeredByUserId store operator recording the collection
     * @param fechaHora Lima collection timestamp
     * @param montoTotal total collected amount
     * @param interesMoratorio first allocation: moratory interest settled
     * @param interesCompensatorio total compensatory interest settled (original + overdue)
     * @param interesCompAdicional additional overdue compensatory interest accrued past due date
     * @param capital third allocation: principal settled
     * @param medioPago payment tender used
     * @param nroOperacion voucher or operation reference required for electronic tenders
     * @param codigoComprobante sequential human-readable receipt code
     */
    public Pago(
            Corte corte,
            UUID registeredByUserId,
            LocalDateTime fechaHora,
            BigDecimal montoTotal,
            BigDecimal interesMoratorio,
            BigDecimal interesCompensatorio,
            BigDecimal interesCompAdicional,
            BigDecimal capital,
            PaymentMethod medioPago,
            String nroOperacion,
            String codigoComprobante) {
        this(
                corte,
                null,
                registeredByUserId,
                fechaHora,
                montoTotal,
                interesMoratorio,
                interesCompensatorio,
                interesCompAdicional,
                capital,
                medioPago,
                nroOperacion,
                codigoComprobante);
    }

    private Pago(
            Corte corte,
            UUID compraId,
            UUID registeredByUserId,
            LocalDateTime fechaHora,
            BigDecimal montoTotal,
            BigDecimal interesMoratorio,
            BigDecimal interesCompensatorio,
            BigDecimal interesCompAdicional,
            BigDecimal capital,
            PaymentMethod medioPago,
            String nroOperacion,
            String codigoComprobante) {
        this.corte = corte;
        this.compraId = compraId;
        this.registeredByUserId = registeredByUserId;
        this.fechaHora = fechaHora;
        this.montoTotal = montoTotal;
        this.interesMoratorio = interesMoratorio;
        this.interesCompensatorio = interesCompensatorio;
        this.interesCompAdicional = interesCompAdicional != null ? interesCompAdicional : ZERO_MONEY;
        this.capital = capital;
        this.medioPago = medioPago;
        this.nroOperacion = nroOperacion;
        this.codigoComprobante = codigoComprobante;
    }

    /**
     * Creates a payment receipt for an early settlement of an unbilled single-payment purchase.
     *
     * @param compraId settled purchase UUID
     * @param registeredByUserId store operator recording the collection
     * @param fechaHora Lima collection timestamp
     * @param montoTotal total collected amount
     * @param interesCompensatorio accrued compensatory interest settled
     * @param capital principal settled
     * @param medioPago payment tender used
     * @param nroOperacion voucher or operation reference required for electronic tenders
     * @param codigoComprobante sequential human-readable receipt code
     * @return direct purchase {@link Pago} entity
     */
    public static Pago forDirectPurchase(
            UUID compraId,
            UUID registeredByUserId,
            LocalDateTime fechaHora,
            BigDecimal montoTotal,
            BigDecimal interesCompensatorio,
            BigDecimal capital,
            PaymentMethod medioPago,
            String nroOperacion,
            String codigoComprobante) {
        return new Pago(
                null,
                compraId,
                registeredByUserId,
                fechaHora,
                montoTotal,
                ZERO_MONEY,
                interesCompensatorio,
                ZERO_MONEY,
                capital,
                medioPago,
                nroOperacion,
                codigoComprobante);
    }

    /**
     * Returns the primary key of this payment receipt.
     *
     * @return payment UUID
     */
    public UUID getIdPago() {
        return idPago;
    }

    /**
     * Returns the settled cut-off statement, or {@code null} for direct purchase early settlements.
     *
     * @return settled {@link Corte} or {@code null}
     */
    public Corte getCorte() {
        return corte;
    }

    /**
     * Returns the settled purchase UUID for direct early settlements, or {@code null} for cut-off payments.
     *
     * @return purchase UUID or {@code null}
     */
    public UUID getCompraId() {
        return compraId;
    }

    /**
     * Returns the operator user UUID that recorded the payment.
     *
     * @return operator user UUID
     */
    public UUID getRegisteredByUserId() {
        return registeredByUserId;
    }

    /**
     * Returns the Lima collection timestamp.
     *
     * @return collection timestamp
     */
    public LocalDateTime getFechaHora() {
        return fechaHora;
    }

    /**
     * Returns the total collected amount.
     *
     * @return total payment amount
     */
    public BigDecimal getMontoTotal() {
        return montoTotal;
    }

    /**
     * Returns the portion allocated first to moratory interest.
     *
     * @return moratory interest paid
     */
    public BigDecimal getInteresMoratorio() {
        return interesMoratorio;
    }

    /**
     * Returns the portion allocated second to compensatory interest.
     *
     * @return compensatory interest paid
     */
    public BigDecimal getInteresCompensatorio() {
        return interesCompensatorio;
    }

    /**
     * Returns the additional overdue compensatory interest included in this payment.
     *
     * @return additional overdue compensatory interest
     */
    public BigDecimal getInteresCompAdicional() {
        return interesCompAdicional != null ? interesCompAdicional : ZERO_MONEY;
    }

    /**
     * Returns the portion allocated third to principal.
     *
     * @return principal paid
     */
    public BigDecimal getCapital() {
        return capital;
    }

    /**
     * Returns the payment tender method.
     *
     * @return payment method
     */
    public PaymentMethod getMedioPago() {
        return medioPago;
    }

    /**
     * Returns the electronic operation reference when paid via Yape/Plin or POS.
     *
     * @return operation reference number or {@code null} for cash
     */
    public String getNroOperacion() {
        return nroOperacion;
    }

    /**
     * Returns the sequential human-readable receipt code assigned to this payment.
     *
     * @return receipt folio code such as {@code PAG-0001}
     */
    public String getCodigoComprobante() {
        return codigoComprobante;
    }
}
