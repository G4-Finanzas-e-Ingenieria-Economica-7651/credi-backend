package com.credi.store.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Store-scoped catalog product or service mapped to {@code producto_servicio}.
 *
 * <p>Maintains cash vs. credit list prices and allowed credit modalities without stock or tax
 * fields (explicitly out of domain scope).</p>
 */
@Entity
@Table(name = "producto_servicio")
public class ProductoServicio {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_producto", nullable = false, updatable = false)
    private UUID idProducto;

    @Column(name = "id_tienda", nullable = false)
    private UUID storeId;

    @Column(name = "codigo", nullable = false, length = 30)
    private String codigo;

    @Column(name = "descripcion", nullable = false, length = 200)
    private String descripcion;

    @Column(name = "marca", length = 100)
    private String marca;

    @Column(name = "proveedor", length = 150)
    private String proveedor;

    @Column(name = "categoria", nullable = false, length = 60)
    private String categoria;

    @Column(name = "unidad_medida", nullable = false, length = 30)
    private String unidadMedida;

    @Column(name = "imagen_url", columnDefinition = "text")
    private String imagenUrl;

    @Column(name = "precio_contado", nullable = false, precision = 14, scale = 2)
    private BigDecimal precioContado;

    @Column(name = "precio_credito", nullable = false, precision = 14, scale = 2)
    private BigDecimal precioCredito;

    @Column(name = "permite_pago_unico", nullable = false)
    private boolean permitePagoUnico;

    @Column(name = "permite_cuotas", nullable = false)
    private boolean permiteCuotas;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private ProductStatus estado;

    /**
     * Default constructor required by JPA.
     */
    protected ProductoServicio() {
    }

    /**
     * Creates a new catalog product or service belonging to a store tenant.
     *
     * @param storeId owning store UUID
     * @param codigo store-unique SKU or barcode
     * @param descripcion descriptive product name
     * @param marca optional commercial brand
     * @param proveedor optional supplier name
     * @param categoria catalog category
     * @param unidadMedida unit of sale
     * @param imagenUrl optional image asset path or data URI
     * @param precioContado cash unit price strictly greater than zero
     * @param precioCredito credit unit price greater than or equal to cash price
     * @param permitePagoUnico whether single end-of-cycle payment is permitted
     * @param permiteCuotas whether multi-month installment financing is permitted
     * @param estado initial catalog visibility status
     */
    public ProductoServicio(
            UUID storeId,
            String codigo,
            String descripcion,
            String marca,
            String proveedor,
            String categoria,
            String unidadMedida,
            String imagenUrl,
            BigDecimal precioContado,
            BigDecimal precioCredito,
            boolean permitePagoUnico,
            boolean permiteCuotas,
            ProductStatus estado) {
        this.storeId = storeId;
        this.codigo = codigo;
        this.descripcion = descripcion;
        this.marca = marca;
        this.proveedor = proveedor;
        this.categoria = categoria;
        this.unidadMedida = unidadMedida;
        this.imagenUrl = imagenUrl;
        this.precioContado = precioContado;
        this.precioCredito = precioCredito;
        this.permitePagoUnico = permitePagoUnico;
        this.permiteCuotas = permiteCuotas;
        this.estado = estado;
    }

    /**
     * Returns the primary key of this catalog product.
     *
     * @return product UUID
     */
    public UUID getIdProducto() {
        return idProducto;
    }

    /**
     * Returns the owning store tenant UUID.
     *
     * @return store UUID
     */
    public UUID getStoreId() {
        return storeId;
    }

    /**
     * Returns the store-unique catalog code.
     *
     * @return product code
     */
    public String getCodigo() {
        return codigo;
    }

    /**
     * Updates the store-unique catalog code.
     *
     * @param codigo updated product code
     */
    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    /**
     * Returns the product description.
     *
     * @return product description
     */
    public String getDescripcion() {
        return descripcion;
    }

    /**
     * Updates the product description.
     *
     * @param descripcion updated description
     */
    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }

    /**
     * Returns the optional brand name.
     *
     * @return brand or {@code null}
     */
    public String getMarca() {
        return marca;
    }

    /**
     * Updates the optional brand name.
     *
     * @param marca updated brand
     */
    public void setMarca(String marca) {
        this.marca = marca;
    }

    /**
     * Returns the optional supplier name.
     *
     * @return supplier or {@code null}
     */
    public String getProveedor() {
        return proveedor;
    }

    /**
     * Updates the optional supplier name.
     *
     * @param proveedor updated supplier
     */
    public void setProveedor(String proveedor) {
        this.proveedor = proveedor;
    }

    /**
     * Returns the product category.
     *
     * @return category name
     */
    public String getCategoria() {
        return categoria;
    }

    /**
     * Updates the product category.
     *
     * @param categoria updated category
     */
    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    /**
     * Returns the selling unit of measure.
     *
     * @return unit of measure
     */
    public String getUnidadMedida() {
        return unidadMedida;
    }

    /**
     * Updates the selling unit of measure.
     *
     * @param unidadMedida updated unit of measure
     */
    public void setUnidadMedida(String unidadMedida) {
        this.unidadMedida = unidadMedida;
    }

    /**
     * Returns the stored product thumbnail URL or base64 data URI.
     *
     * @return image URL or {@code null}
     */
    public String getImagenUrl() {
        return imagenUrl;
    }

    /**
     * Sets the stored product thumbnail URL or base64 data URI.
     *
     * @param imagenUrl stored image URI
     */
    public void setImagenUrl(String imagenUrl) {
        this.imagenUrl = imagenUrl;
    }

    /**
     * Returns the cash list price.
     *
     * @return cash price
     */
    public BigDecimal getPrecioContado() {
        return precioContado;
    }

    /**
     * Updates the cash list price.
     *
     * @param precioContado updated cash price
     */
    public void setPrecioContado(BigDecimal precioContado) {
        this.precioContado = precioContado;
    }

    /**
     * Returns the credit list price applied at point of sale.
     *
     * @return credit price
     */
    public BigDecimal getPrecioCredito() {
        return precioCredito;
    }

    /**
     * Updates the credit list price.
     *
     * @param precioCredito updated credit price
     */
    public void setPrecioCredito(BigDecimal precioCredito) {
        this.precioCredito = precioCredito;
    }

    /**
     * Indicates whether the item may be purchased under single end-of-cycle payment.
     *
     * @return {@code true} if single payment is allowed
     */
    public boolean isPermitePagoUnico() {
        return permitePagoUnico;
    }

    /**
     * Updates single-payment eligibility.
     *
     * @param permitePagoUnico single-payment eligibility flag
     */
    public void setPermitePagoUnico(boolean permitePagoUnico) {
        this.permitePagoUnico = permitePagoUnico;
    }

    /**
     * Indicates whether the item may be financed in monthly installments.
     *
     * @return {@code true} if installment financing is allowed
     */
    public boolean isPermiteCuotas() {
        return permiteCuotas;
    }

    /**
     * Updates installment financing eligibility.
     *
     * @param permiteCuotas installment eligibility flag
     */
    public void setPermiteCuotas(boolean permiteCuotas) {
        this.permiteCuotas = permiteCuotas;
    }

    /**
     * Returns the logical catalog status of this item.
     *
     * @return product status
     */
    public ProductStatus getEstado() {
        return estado;
    }

    /**
     * Updates the logical catalog status of this item.
     *
     * @param estado updated product status
     */
    public void setEstado(ProductStatus estado) {
        this.estado = estado;
    }
}
