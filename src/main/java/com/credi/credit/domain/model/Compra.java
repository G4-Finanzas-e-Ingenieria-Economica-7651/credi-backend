package com.credi.credit.domain.model;

import com.credi.shared.domain.valueobject.CurrencyCode;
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
import java.time.LocalDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Commercial credit purchase originated at point of sale for a customer.
 */
@Entity
@Table(name = "compra")
public class Compra {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_compra", nullable = false, updatable = false)
    private UUID idCompra;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_cliente", nullable = false)
    private Cliente cliente;

    @Column(name = "id_usuario_registro", nullable = false)
    private UUID registeredByUserId;

    @Column(name = "codigo_ticket", nullable = false, length = 20)
    private String codigoTicket;

    @Column(name = "descripcion_resumen", nullable = false, length = 250)
    private String descripcionResumen;

    @Column(name = "fecha_hora", nullable = false)
    private LocalDateTime fechaHora;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "moneda", nullable = false, length = 3, columnDefinition = "char(3)")
    private CurrencyCode moneda;

    @Enumerated(EnumType.STRING)
    @Column(name = "modalidad", nullable = false, length = 12)
    private PurchaseModality modalidad;

    @Column(name = "numero_cuotas", nullable = false)
    private Short numeroCuotas;

    @Column(name = "total_credito", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalCredito;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private PurchaseStatus estado;

    @Column(name = "id_condicion")
    private UUID condicionId;

    /**
     * Default constructor required by JPA.
     */
    protected Compra() {
    }

    /**
     * Creates a credit purchase ledger entry.
     *
     * @param cliente purchasing customer
     * @param registeredByUserId store operator recording the sale
     * @param codigoTicket receipt code such as {@code REC-8921}
     * @param descripcionResumen short summary of purchased items
     * @param fechaHora Lima timestamp of purchase registration
     * @param moneda purchase currency
     * @param modalidad single end-of-cycle payment or installment plan
     * @param numeroCuotas number of installments (1 for single payment)
     * @param totalCredito total principal at credit price
     * @param estado initial purchase lifecycle state
     */
    public Compra(
            Cliente cliente,
            UUID registeredByUserId,
            String codigoTicket,
            String descripcionResumen,
            LocalDateTime fechaHora,
            CurrencyCode moneda,
            PurchaseModality modalidad,
            Short numeroCuotas,
            BigDecimal totalCredito,
            PurchaseStatus estado) {
        this.cliente = cliente;
        this.registeredByUserId = registeredByUserId;
        this.codigoTicket = codigoTicket;
        this.descripcionResumen = descripcionResumen;
        this.fechaHora = fechaHora;
        this.moneda = moneda;
        this.modalidad = modalidad;
        this.numeroCuotas = numeroCuotas;
        this.totalCredito = totalCredito;
        this.estado = estado;
    }

    /**
     * Returns the primary key of this purchase.
     *
     * @return purchase UUID
     */
    public UUID getIdCompra() {
        return idCompra;
    }

    /**
     * Returns the customer who made this credit purchase.
     *
     * @return purchasing {@link Cliente}
     */
    public Cliente getCliente() {
        return cliente;
    }

    /**
     * Returns the user UUID of the store clerk who recorded the sale.
     *
     * @return operator user UUID
     */
    public UUID getRegisteredByUserId() {
        return registeredByUserId;
    }

    /**
     * Returns the receipt ticket code.
     *
     * @return receipt code
     */
    public String getCodigoTicket() {
        return codigoTicket;
    }

    /**
     * Returns the concise item summary shown in statements.
     *
     * @return summary description
     */
    public String getDescripcionResumen() {
        return descripcionResumen;
    }

    /**
     * Returns the Lima timestamp when the purchase was registered.
     *
     * @return purchase timestamp
     */
    public LocalDateTime getFechaHora() {
        return fechaHora;
    }

    /**
     * Returns the currency of the purchase.
     *
     * @return currency code
     */
    public CurrencyCode getMoneda() {
        return moneda;
    }

    /**
     * Returns the credit modality selected for this purchase.
     *
     * @return purchase modality
     */
    public PurchaseModality getModalidad() {
        return modalidad;
    }

    /**
     * Returns the contracted installment count.
     *
     * @return number of installments
     */
    public Short getNumeroCuotas() {
        return numeroCuotas;
    }

    /**
     * Returns the total credit principal of the purchase.
     *
     * @return total credit amount
     */
    public BigDecimal getTotalCredito() {
        return totalCredito;
    }

    /**
     * Returns the settlement status of the purchase.
     *
     * @return purchase status
     */
    public PurchaseStatus getEstado() {
        return estado;
    }

    /**
     * Updates the settlement status of the purchase (for cancellation or payoff).
     *
     * @param estado updated purchase status
     */
    public void setEstado(PurchaseStatus estado) {
        this.estado = estado;
    }

    /**
     * Returns the credit-condition version agreed when the purchase was registered.
     *
     * @return agreed condition identifier, or {@code null} for legacy rows
     */
    public UUID getCondicionId() {
        return condicionId;
    }

    /**
     * Pins the credit-condition version agreed for this purchase.
     *
     * @param condicionId agreed condition identifier
     */
    public void setCondicionId(UUID condicionId) {
        this.condicionId = condicionId;
    }
}
