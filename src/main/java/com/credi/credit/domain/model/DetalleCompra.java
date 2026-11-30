package com.credi.credit.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Individual product line item belonging to a {@link Compra}.
 */
@Entity
@Table(name = "detalle_compra")
public class DetalleCompra {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_detalle", nullable = false, updatable = false)
    private UUID idDetalle;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_compra", nullable = false)
    private Compra compra;

    @Column(name = "numero_linea", nullable = false)
    private Short numeroLinea;

    @Column(name = "id_producto", nullable = false)
    private UUID productId;

    @Column(name = "cantidad", nullable = false, precision = 12, scale = 3)
    private BigDecimal cantidad;

    @Column(name = "precio_unitario_credito", nullable = false, precision = 14, scale = 2)
    private BigDecimal precioUnitarioCredito;

    @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal;

    /**
     * Default constructor required by JPA.
     */
    protected DetalleCompra() {
    }

    /**
     * Creates a purchase line item using the product's credit unit price.
     *
     * @param compra parent purchase
     * @param numeroLinea 1-based line sequence within the purchase
     * @param productId catalog product or service UUID
     * @param cantidad purchased quantity
     * @param precioUnitarioCredito unit credit price applied
     * @param subtotal line subtotal equal to quantity times unit credit price
     */
    public DetalleCompra(
            Compra compra,
            Short numeroLinea,
            UUID productId,
            BigDecimal cantidad,
            BigDecimal precioUnitarioCredito,
            BigDecimal subtotal) {
        this.compra = compra;
        this.numeroLinea = numeroLinea;
        this.productId = productId;
        this.cantidad = cantidad;
        this.precioUnitarioCredito = precioUnitarioCredito;
        this.subtotal = subtotal;
    }

    /**
     * Returns the primary key of this line item.
     *
     * @return detail line UUID
     */
    public UUID getIdDetalle() {
        return idDetalle;
    }

    /**
     * Returns the parent credit purchase.
     *
     * @return parent {@link Compra}
     */
    public Compra getCompra() {
        return compra;
    }

    /**
     * Returns the sequential line number within the purchase.
     *
     * @return 1-based line number
     */
    public Short getNumeroLinea() {
        return numeroLinea;
    }

    /**
     * Returns the referenced catalog product or service identifier.
     *
     * @return product UUID
     */
    public UUID getProductId() {
        return productId;
    }

    /**
     * Returns the quantity purchased.
     *
     * @return quantity scaled to 3 decimals
     */
    public BigDecimal getCantidad() {
        return cantidad;
    }

    /**
     * Returns the unit credit price applied on the sale date.
     *
     * @return unit credit price
     */
    public BigDecimal getPrecioUnitarioCredito() {
        return precioUnitarioCredito;
    }

    /**
     * Returns the line subtotal at credit price.
     *
     * @return line subtotal
     */
    public BigDecimal getSubtotal() {
        return subtotal;
    }
}
