package com.credi.credit.domain.model;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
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
import java.time.LocalTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Versioned credit line, billing cycle, and agreed rate contract for a customer.
 *
 * <p>Historical conditions remain immutable once closed with {@code vigente_hasta};
 * at most one row per customer carries {@code vigente_hasta IS NULL} as enforced by
 * PostgreSQL partial unique index {@code uq_condicion_vigente}.</p>
 */
@Entity
@Table(name = "condicion_crediticia")
public class CondicionCrediticia {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id_condicion", nullable = false, updatable = false)
    private UUID idCondicion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_cliente", nullable = false)
    private Cliente cliente;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "moneda", nullable = false, length = 3, columnDefinition = "char(3)")
    private CurrencyCode moneda;

    @Column(name = "limite_credito", nullable = false, precision = 14, scale = 2)
    private BigDecimal limiteCredito;

    @Column(name = "plazo_max_meses", nullable = false)
    private Short plazoMaxMeses;

    @Column(name = "dia_corte", nullable = false)
    private Short diaCorte;

    @Column(name = "hora_corte", nullable = false)
    private LocalTime horaCorte;

    @Column(name = "dia_pago", nullable = false)
    private Short diaPago;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_tasa_comp", nullable = false, length = 10)
    private RateType tipoTasaComp;

    @Enumerated(EnumType.STRING)
    @Column(name = "periodo_tasa_comp", nullable = false, length = 10)
    private RatePeriod periodoTasaComp;

    @Column(name = "tasa_comp", nullable = false, precision = 18, scale = 10)
    private BigDecimal tasaComp;

    @Column(name = "capitalizacion_dias_comp")
    private Short capitalizacionDiasComp;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_tasa_mora", nullable = false, length = 10)
    private RateType tipoTasaMora;

    @Enumerated(EnumType.STRING)
    @Column(name = "periodo_tasa_mora", nullable = false, length = 10)
    private RatePeriod periodoTasaMora;

    @Column(name = "tasa_mora", nullable = false, precision = 18, scale = 10)
    private BigDecimal tasaMora;

    @Column(name = "capitalizacion_dias_mora")
    private Short capitalizacionDiasMora;

    @Column(name = "acepta_ley_27291", nullable = false)
    private boolean aceptaLey27291;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDateTime vigenteDesde;

    @Column(name = "vigente_hasta")
    private LocalDateTime vigenteHasta;

    /**
     * Default constructor required by JPA.
     */
    protected CondicionCrediticia() {
    }

    /**
     * Creates a new versioned credit condition contract for a customer.
     *
     * @param cliente target customer
     * @param moneda contracted currency
     * @param limiteCredito approved credit line amount
     * @param plazoMaxMeses maximum allowed installment count
     * @param diaCorte monthly cut-off day between 1 and 28
     * @param horaCorte daily cut-off time
     * @param diaPago monthly payment day between 1 and 28
     * @param tipoTasaComp compensatory rate type
     * @param periodoTasaComp compensatory rate reference period
     * @param tasaComp compensatory rate decimal value
     * @param capitalizacionDiasComp compounding days when compensatory rate is nominal
     * @param tipoTasaMora moratory rate type
     * @param periodoTasaMora moratory rate reference period
     * @param tasaMora moratory rate decimal value
     * @param capitalizacionDiasMora compounding days when moratory rate is nominal
     * @param aceptaLey27291 electronic acceptance under Peruvian Law 27291
     * @param vigenteDesde timestamp when this condition becomes active
     */
    public CondicionCrediticia(
            Cliente cliente,
            CurrencyCode moneda,
            BigDecimal limiteCredito,
            Short plazoMaxMeses,
            Short diaCorte,
            LocalTime horaCorte,
            Short diaPago,
            RateType tipoTasaComp,
            RatePeriod periodoTasaComp,
            BigDecimal tasaComp,
            Short capitalizacionDiasComp,
            RateType tipoTasaMora,
            RatePeriod periodoTasaMora,
            BigDecimal tasaMora,
            Short capitalizacionDiasMora,
            boolean aceptaLey27291,
            LocalDateTime vigenteDesde) {
        this.cliente = cliente;
        this.moneda = moneda;
        this.limiteCredito = limiteCredito;
        this.plazoMaxMeses = plazoMaxMeses;
        this.diaCorte = diaCorte;
        this.horaCorte = horaCorte;
        this.diaPago = diaPago;
        this.tipoTasaComp = tipoTasaComp;
        this.periodoTasaComp = periodoTasaComp;
        this.tasaComp = tasaComp;
        this.capitalizacionDiasComp = capitalizacionDiasComp;
        this.tipoTasaMora = tipoTasaMora;
        this.periodoTasaMora = periodoTasaMora;
        this.tasaMora = tasaMora;
        this.capitalizacionDiasMora = capitalizacionDiasMora;
        this.aceptaLey27291 = aceptaLey27291;
        this.vigenteDesde = vigenteDesde;
    }

    /**
     * Converts the persisted compensatory rate fields into a domain {@link InterestRate}.
     *
     * @return compensatory {@link InterestRate} value object
     */
    public InterestRate toCompensatoryInterestRate() {
        Integer capDays = capitalizacionDiasComp != null ? capitalizacionDiasComp.intValue() : null;
        return new InterestRate(tipoTasaComp, periodoTasaComp, tasaComp, capDays);
    }

    /**
     * Converts the persisted moratory rate fields into a domain {@link InterestRate}.
     *
     * @return moratory {@link InterestRate} value object
     */
    public InterestRate toMoratoryInterestRate() {
        Integer capDays = capitalizacionDiasMora != null ? capitalizacionDiasMora.intValue() : null;
        return new InterestRate(tipoTasaMora, periodoTasaMora, tasaMora, capDays);
    }

    /**
     * Closes this condition version when superseded by an updated agreement.
     *
     * @param closingTimestamp exact Lima timestamp closing validity
     */
    public void closeAt(LocalDateTime closingTimestamp) {
        this.vigenteHasta = closingTimestamp;
    }

    /**
     * Returns the primary key of this credit condition version.
     *
     * @return condition UUID
     */
    public UUID getIdCondicion() {
        return idCondicion;
    }

    /**
     * Returns the customer bound to this credit condition.
     *
     * @return owning {@link Cliente}
     */
    public Cliente getCliente() {
        return cliente;
    }

    /**
     * Returns the currency of the approved credit line.
     *
     * @return currency code
     */
    public CurrencyCode getMoneda() {
        return moneda;
    }

    /**
     * Returns the approved revolving credit line limit.
     *
     * @return credit line limit
     */
    public BigDecimal getLimiteCredito() {
        return limiteCredito;
    }

    /**
     * Returns the maximum number of installments allowed per purchase.
     *
     * @return maximum months
     */
    public Short getPlazoMaxMeses() {
        return plazoMaxMeses;
    }

    /**
     * Returns the monthly cut-off day (1..28).
     *
     * @return cut-off day
     */
    public Short getDiaCorte() {
        return diaCorte;
    }

    /**
     * Returns the daily cut-off time.
     *
     * @return cut-off time
     */
    public LocalTime getHoraCorte() {
        return horaCorte;
    }

    /**
     * Returns the monthly scheduled payment day (1..28).
     *
     * @return payment day
     */
    public Short getDiaPago() {
        return diaPago;
    }

    /**
     * Returns the compensatory rate classification.
     *
     * @return compensatory rate type
     */
    public RateType getTipoTasaComp() {
        return tipoTasaComp;
    }

    /**
     * Returns the compensatory rate reference horizon.
     *
     * @return compensatory rate period
     */
    public RatePeriod getPeriodoTasaComp() {
        return periodoTasaComp;
    }

    /**
     * Returns the raw compensatory rate decimal value.
     *
     * @return compensatory rate
     */
    public BigDecimal getTasaComp() {
        return tasaComp;
    }

    /**
     * Returns the optional compensatory compounding period in days.
     *
     * @return compounding days or {@code null}
     */
    public Short getCapitalizacionDiasComp() {
        return capitalizacionDiasComp;
    }

    /**
     * Returns the moratory rate classification.
     *
     * @return moratory rate type
     */
    public RateType getTipoTasaMora() {
        return tipoTasaMora;
    }

    /**
     * Returns the moratory rate reference horizon.
     *
     * @return moratory rate period
     */
    public RatePeriod getPeriodoTasaMora() {
        return periodoTasaMora;
    }

    /**
     * Returns the raw moratory rate decimal value.
     *
     * @return moratory rate
     */
    public BigDecimal getTasaMora() {
        return tasaMora;
    }

    /**
     * Returns the optional moratory compounding period in days.
     *
     * @return compounding days or {@code null}
     */
    public Short getCapitalizacionDiasMora() {
        return capitalizacionDiasMora;
    }

    /**
     * Indicates whether the customer electronically accepted terms under Law 27291.
     *
     * @return {@code true} if electronically accepted
     */
    public boolean isAceptaLey27291() {
        return aceptaLey27291;
    }

    /**
     * Returns the timestamp when this credit condition became effective.
     *
     * @return start timestamp
     */
    public LocalDateTime getVigenteDesde() {
        return vigenteDesde;
    }

    /**
     * Returns the timestamp when this credit condition was superseded, or {@code null} if active.
     *
     * @return closing timestamp or {@code null}
     */
    public LocalDateTime getVigenteHasta() {
        return vigenteHasta;
    }
}
