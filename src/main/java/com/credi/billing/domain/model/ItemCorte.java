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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Line item inside a {@link Corte} statement referencing either a single-payment purchase
 * or an individual installment.
 */
@Entity
@Table(name = "item_corte")
public class ItemCorte {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_item_corte", nullable = false, updatable = false)
    private UUID idItemCorte;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_corte", nullable = false)
    private Corte corte;

    @Column(name = "id_compra")
    private UUID compraId;

    @Column(name = "id_cuota")
    private UUID cuotaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_item", nullable = false, length = 15)
    private CutoffItemType tipoItem;

    @Column(name = "capital", nullable = false, precision = 14, scale = 2)
    private BigDecimal capital;

    @Column(name = "interes", nullable = false, precision = 14, scale = 2)
    private BigDecimal interes;

    @Column(name = "total", nullable = false, precision = 14, scale = 2)
    private BigDecimal total;

    /**
     * Default constructor required by JPA.
     */
    protected ItemCorte() {
    }

    /**
     * Creates a billed statement line for a single-payment purchase or an installment.
     *
     * @param corte parent cut-off statement
     * @param compraId purchase UUID when {@code tipoItem == COMPRA}, otherwise {@code null}
     * @param cuotaId installment UUID when {@code tipoItem == CUOTA}, otherwise {@code null}
     * @param tipoItem line item discriminator
     * @param capital collectible principal portion
     * @param interes collectible compensatory interest portion
     * @param total sum of principal and interest for this item
     */
    public ItemCorte(
            Corte corte,
            UUID compraId,
            UUID cuotaId,
            CutoffItemType tipoItem,
            BigDecimal capital,
            BigDecimal interes,
            BigDecimal total) {
        this.corte = corte;
        this.compraId = compraId;
        this.cuotaId = cuotaId;
        this.tipoItem = tipoItem;
        this.capital = capital;
        this.interes = interes;
        this.total = total;
    }

    /**
     * Returns the primary key of this statement item.
     *
     * @return item UUID
     */
    public UUID getIdItemCorte() {
        return idItemCorte;
    }

    /**
     * Returns the parent cut-off statement.
     *
     * @return parent {@link Corte}
     */
    public Corte getCorte() {
        return corte;
    }

    /**
     * Returns the billed single-payment purchase UUID when applicable.
     *
     * @return purchase UUID or {@code null}
     */
    public UUID getCompraId() {
        return compraId;
    }

    /**
     * Returns the billed installment UUID when applicable.
     *
     * @return installment UUID or {@code null}
     */
    public UUID getCuotaId() {
        return cuotaId;
    }

    /**
     * Returns the discriminator classifying this line item.
     *
     * @return item type
     */
    public CutoffItemType getTipoItem() {
        return tipoItem;
    }

    /**
     * Returns the principal amount included in this line item.
     *
     * @return principal amount
     */
    public BigDecimal getCapital() {
        return capital;
    }

    /**
     * Returns the compensatory interest amount included in this line item.
     *
     * @return compensatory interest amount
     */
    public BigDecimal getInteres() {
        return interes;
    }

    /**
     * Returns the total collectible amount for this line item.
     *
     * @return item total
     */
    public BigDecimal getTotal() {
        return total;
    }
}
