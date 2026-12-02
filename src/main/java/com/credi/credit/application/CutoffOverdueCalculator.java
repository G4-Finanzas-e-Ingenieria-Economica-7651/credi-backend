package com.credi.credit.application;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Shared stateless evaluator computing overdue compensatory interest, moratory interest,
 * and itemized obligation breakdowns for a {@link Corte} at a given evaluation date.
 */
@Component
public class CutoffOverdueCalculator {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ItemCorteRepository itemCorteRepository;
    private final CompraRepository compraRepository;
    private final CuotaRepository cuotaRepository;
    private final FinancialEngine financialEngine;
    private final CondicionCrediticiaRepository condicionRepository;

    /**
     * Constructs the calculator without historical condition lookup: every obligation is
     * evaluated with the condition passed by the caller.
     *
     * @param itemCorteRepository statement line-item repository
     * @param compraRepository credit purchase repository
     * @param cuotaRepository installment repository
     * @param financialEngine pure domain financial engine
     */
    public CutoffOverdueCalculator(
            ItemCorteRepository itemCorteRepository,
            CompraRepository compraRepository,
            CuotaRepository cuotaRepository,
            FinancialEngine financialEngine) {
        this(itemCorteRepository, compraRepository, cuotaRepository, financialEngine, null);
    }

    /**
     * Constructs the shared cut-off overdue calculator.
     *
     * @param itemCorteRepository statement line-item repository
     * @param compraRepository credit purchase repository
     * @param cuotaRepository installment repository
     * @param financialEngine pure domain financial engine
     * @param condicionRepository credit condition repository used to load the version agreed
     *     for each statement and purchase; {@code null} disables the lookup
     */
    @Autowired
    public CutoffOverdueCalculator(
            ItemCorteRepository itemCorteRepository,
            CompraRepository compraRepository,
            CuotaRepository cuotaRepository,
            FinancialEngine financialEngine,
            CondicionCrediticiaRepository condicionRepository) {
        this.itemCorteRepository = Objects.requireNonNull(
                itemCorteRepository, "ItemCorteRepository must not be null.");
        this.compraRepository = Objects.requireNonNull(compraRepository, "CompraRepository must not be null.");
        this.cuotaRepository = Objects.requireNonNull(cuotaRepository, "CuotaRepository must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.condicionRepository = condicionRepository;
    }

    /**
     * Returns the credit condition in force when the statement was issued, so later edits of the
     * client's rates never change an obligation already billed.
     *
     * @param corte cut-off statement
     * @param fallback condition to use for legacy statements without a pinned version
     * @return agreed condition for the statement
     */
    public CondicionCrediticia resolveForCutoff(Corte corte, CondicionCrediticia fallback) {
        return resolveById(corte == null ? null : corte.getCondicionId(), fallback);
    }

    /**
     * Returns the credit condition agreed when the purchase was registered.
     *
     * @param compra credit purchase
     * @param fallback condition to use for legacy purchases without a pinned version
     * @return agreed condition for the purchase
     */
    public CondicionCrediticia resolveForPurchase(Compra compra, CondicionCrediticia fallback) {
        return resolveById(compra == null ? null : compra.getCondicionId(), fallback);
    }

    private CondicionCrediticia resolveById(UUID condicionId, CondicionCrediticia fallback) {
        if (condicionId == null || condicionRepository == null) {
            return fallback;
        }
        if (fallback != null && condicionId.equals(fallback.getIdCondicion())) {
            return fallback;
        }
        return condicionRepository.findById(condicionId).orElse(fallback);
    }

    /**
     * Evaluates capital, original compensatory interest, overdue compensatory interest,
     * moratory interest, and itemized line details for a cut-off statement as of {@code evaluationDate}.
     * Rates come from the condition pinned to the statement (moratory) and to each purchase
     * (compensatory); {@code cond} is only used for legacy rows without a pinned version.
     *
     * @param corte target cut-off statement
     * @param cond active customer credit condition, used as fallback
     * @param evaluationDate effective date of evaluation or collection
     * @return full overdue evaluation breakdown
     */
    public CutoffOverdueEvaluation evaluate(Corte corte, CondicionCrediticia cond, LocalDate evaluationDate) {
        Objects.requireNonNull(corte, "Corte must not be null.");
        Objects.requireNonNull(cond, "CondicionCrediticia must not be null.");
        Objects.requireNonNull(evaluationDate, "Evaluation date must not be null.");

        CondicionCrediticia agreed = resolveForCutoff(corte, cond);
        InterestRate compRate = agreed.toCompensatoryInterestRate();
        InterestRate moraRate = agreed.toMoratoryInterestRate();
        LocalDate dueDate = corte.getFechaPago();
        int overdueDays = evaluationDate.isAfter(dueDate)
                ? CommercialCalendar.daysBetween(dueDate, evaluationDate)
                : 0;

        BigDecimal capital = safeMoney(corte.getCapitalExigible());
        BigDecimal origComp = safeMoney(corte.getInteresCompensatorio());
        BigDecimal mora = financialEngine.calculateMoratoryInterest(
                safeMoney(corte.getTotalCorte()), moraRate, dueDate, evaluationDate);

        List<ItemCorte> rawItems = corte.getIdCorte() == null
                ? List.of()
                : itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corte.getIdCorte());

        if (rawItems == null || rawItems.isEmpty()) {
            BigDecimal overdueComp = evaluationDate.isAfter(dueDate)
                    ? financialEngine.calculateOverdueCompensatoryInterest(
                            safeMoney(corte.getTotalCorte()), compRate, dueDate, evaluationDate)
                    : ZERO_MONEY;
            BigDecimal totalComp = origComp.add(overdueComp).setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalDue = capital.add(totalComp).add(mora).setScale(2, RoundingMode.HALF_UP);
            return new CutoffOverdueEvaluation(
                    capital, origComp, overdueComp, totalComp, mora, totalDue, overdueDays, null, List.of());
        }

        List<EvaluatedCutoffItem> evaluatedItems = new ArrayList<>(rawItems.size());
        BigDecimal overdueCompSum = ZERO_MONEY;
        LocalDate earliestPurchaseDate = null;

        for (ItemCorte item : rawItems) {
            EvaluatedCutoffItem evaluated = evaluateItem(
                    item, corte, agreed, dueDate, evaluationDate, overdueDays);
            evaluatedItems.add(evaluated);
            overdueCompSum = overdueCompSum.add(evaluated.overdueCompensatory()).setScale(2, RoundingMode.HALF_UP);
            if (evaluated.purchaseDate() != null
                    && (earliestPurchaseDate == null || evaluated.purchaseDate().isBefore(earliestPurchaseDate))) {
                earliestPurchaseDate = evaluated.purchaseDate();
            }
        }

        evaluatedItems.sort(Comparator.comparing(
                EvaluatedCutoffItem::purchaseDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(EvaluatedCutoffItem::ticketCode));

        BigDecimal totalComp = origComp.add(overdueCompSum).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalDue = capital.add(totalComp).add(mora).setScale(2, RoundingMode.HALF_UP);

        return new CutoffOverdueEvaluation(
                capital,
                origComp,
                overdueCompSum,
                totalComp,
                mora,
                totalDue,
                overdueDays,
                earliestPurchaseDate,
                evaluatedItems);
    }

    /**
     * Formats an {@link InterestRate} into a human-readable Spanish rate badge label.
     *
     * @param rate agreed compensatory or moratory rate
     * @return formatted label such as {@code TEA 18.50%} or {@code TNA 24.00% cap. diaria (TEA 27.11%)}
     */
    public static String formatRateLabel(InterestRate rate) {
        Objects.requireNonNull(rate, "Rate must not be null.");
        String pct = rate.getRate().multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP).toPlainString();
        String teaPct = rate.toAnnualEffective().multiply(HUNDRED).setScale(2, RoundingMode.HALF_UP).toPlainString();

        if (rate.getType() == RateType.EFECTIVA) {
            String prefix = effectivePrefix(rate.getPeriod());
            if (rate.getPeriod() == RatePeriod.ANUAL) {
                return prefix + " " + pct + "%";
            }
            return prefix + " " + pct + "% (TEA " + teaPct + "%)";
        }

        String prefix = nominalPrefix(rate.getPeriod());
        String capLabel = formatCapDays(rate.getCompoundingDays());
        return String.format(Locale.ROOT, "%s %s%% %s (TEA %s%%)", prefix, pct, capLabel, teaPct);
    }

    private EvaluatedCutoffItem evaluateItem(
            ItemCorte item,
            Corte corte,
            CondicionCrediticia cutoffCondition,
            LocalDate dueDate,
            LocalDate evaluationDate,
            int overdueDays) {
        if (item.getTipoItem() == CutoffItemType.COMPRA && item.getCompraId() != null) {
            Compra compra = compraRepository.findById(item.getCompraId()).orElse(null);
            InterestRate compRate = resolveForPurchase(compra, cutoffCondition).toCompensatoryInterestRate();
            LocalDate purchaseDate = compra != null && compra.getFechaHora() != null
                    ? compra.getFechaHora().toLocalDate()
                    : corte.getFechaHoraCorte().toLocalDate();
            String ticketCode = compra != null && compra.getCodigoTicket() != null
                    ? compra.getCodigoTicket()
                    : "-";
            String description = compra != null && compra.getDescripcionResumen() != null
                    ? compra.getDescripcionResumen()
                    : "Compra al corte";
            int originalDays = purchaseDate.isAfter(dueDate)
                    ? 0
                    : CommercialCalendar.daysBetween(purchaseDate, dueDate);
            BigDecimal overdueComp = evaluationDate.isAfter(dueDate) && !evaluationDate.isBefore(purchaseDate)
                    ? financialEngine.calculateSinglePurchaseOverdueCompensatory(
                            safeMoney(item.getCapital()),
                            safeMoney(item.getInteres()),
                            compRate,
                            purchaseDate,
                            dueDate,
                            evaluationDate)
                    : ZERO_MONEY;
            BigDecimal itemTotalDue = safeMoney(item.getTotal()).add(overdueComp)
                    .setScale(2, RoundingMode.HALF_UP);
            return new EvaluatedCutoffItem(
                    item,
                    ticketCode,
                    description,
                    CutoffItemType.COMPRA.name(),
                    purchaseDate,
                    dueDate,
                    originalDays,
                    overdueDays,
                    safeMoney(item.getCapital()),
                    safeMoney(item.getInteres()),
                    overdueComp,
                    itemTotalDue);
        }

        Cuota cuota = item.getCuotaId() != null
                ? cuotaRepository.findById(item.getCuotaId()).orElse(null)
                : null;
        Financiamiento fin = cuota != null ? cuota.getFinanciamiento() : null;
        Compra parentCompra = fin != null ? fin.getCompra() : null;
        InterestRate compRate = resolveForPurchase(parentCompra, cutoffCondition).toCompensatoryInterestRate();
        LocalDate purchaseDate = parentCompra != null && parentCompra.getFechaHora() != null
                ? parentCompra.getFechaHora().toLocalDate()
                : corte.getFechaHoraCorte().toLocalDate();
        String ticketCode = parentCompra != null && parentCompra.getCodigoTicket() != null
                ? parentCompra.getCodigoTicket()
                : "-";
        String description = buildInstallmentDescription(parentCompra, cuota, fin);
        int originalDays = purchaseDate.isAfter(dueDate)
                ? 0
                : CommercialCalendar.daysBetween(purchaseDate, dueDate);
        BigDecimal overdueComp = evaluationDate.isAfter(dueDate)
                ? financialEngine.calculateOverdueCompensatoryInterest(
                        safeMoney(item.getTotal()), compRate, dueDate, evaluationDate)
                : ZERO_MONEY;
        BigDecimal itemTotalDue = safeMoney(item.getTotal()).add(overdueComp)
                .setScale(2, RoundingMode.HALF_UP);
        return new EvaluatedCutoffItem(
                item,
                ticketCode,
                description,
                CutoffItemType.CUOTA.name(),
                purchaseDate,
                dueDate,
                originalDays,
                overdueDays,
                safeMoney(item.getCapital()),
                safeMoney(item.getInteres()),
                overdueComp,
                itemTotalDue);
    }

    private String buildInstallmentDescription(Compra parentCompra, Cuota cuota, Financiamiento fin) {
        String base = parentCompra != null && parentCompra.getDescripcionResumen() != null
                ? parentCompra.getDescripcionResumen()
                : "Compra en cuotas";
        if (cuota != null && fin != null) {
            return base + " (Cuota " + cuota.getNumeroCuota() + "/" + fin.getNumeroCuotas() + ")";
        }
        return base;
    }

    private static String effectivePrefix(RatePeriod period) {
        return switch (period) {
            case ANUAL -> "TEA";
            case SEMESTRAL -> "TES";
            case TRIMESTRAL -> "TET";
            case MENSUAL -> "TEM";
            case QUINCENAL -> "TEQ";
            case DIARIA -> "TED";
        };
    }

    private static String nominalPrefix(RatePeriod period) {
        return switch (period) {
            case ANUAL -> "TNA";
            case SEMESTRAL -> "TNS";
            case TRIMESTRAL -> "TNT";
            case MENSUAL -> "TNM";
            case QUINCENAL -> "TNQ";
            case DIARIA -> "TND";
        };
    }

    private static String formatCapDays(Integer capDays) {
        if (capDays == null || capDays == 1) {
            return "cap. diaria";
        }
        if (capDays == 15) {
            return "cap. quincenal";
        }
        if (capDays == 30) {
            return "cap. mensual";
        }
        return "cap. " + capDays + "d";
    }

    private BigDecimal safeMoney(BigDecimal value) {
        return value == null ? ZERO_MONEY : value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Itemized evaluation details for a single {@link ItemCorte} obligation.
     *
     * @param itemCorte underlying statement line item
     * @param ticketCode purchase receipt code
     * @param description purchase or installment description
     * @param itemType line discriminator ({@code COMPRA} or {@code CUOTA})
     * @param purchaseDate purchase origination date
     * @param dueDate scheduled payment due date
     * @param originalDays days from purchase to scheduled due date
     * @param overdueDays days overdue from scheduled due date to evaluation date
     * @param capital collectible principal
     * @param originalCompensatory compensatory interest billed at cut-off
     * @param overdueCompensatory additional compensatory interest accrued after due date
     * @param totalDue item total collectible on evaluation date
     */
    public record EvaluatedCutoffItem(
            ItemCorte itemCorte,
            String ticketCode,
            String description,
            String itemType,
            LocalDate purchaseDate,
            LocalDate dueDate,
            int originalDays,
            int overdueDays,
            BigDecimal capital,
            BigDecimal originalCompensatory,
            BigDecimal overdueCompensatory,
            BigDecimal totalDue) {
    }

    /**
     * Aggregate overdue evaluation for a cut-off statement as of an evaluation date.
     *
     * @param capital collectible principal
     * @param originalCompensatory compensatory interest billed at cut-off
     * @param overdueCompensatory additional compensatory interest accrued after due date
     * @param totalCompensatory sum of original and overdue compensatory interest
     * @param moratoryInterest accrued moratory interest
     * @param totalDue total collectible amount ({@code capital + totalCompensatory + moratoryInterest})
     * @param overdueDays calendar days elapsed past {@code fechaPago}
     * @param earliestPurchaseDate earliest purchase date among included items, or {@code null}
     * @param items itemized line evaluations sorted by purchase date and ticket code
     */
    public record CutoffOverdueEvaluation(
            BigDecimal capital,
            BigDecimal originalCompensatory,
            BigDecimal overdueCompensatory,
            BigDecimal totalCompensatory,
            BigDecimal moratoryInterest,
            BigDecimal totalDue,
            int overdueDays,
            LocalDate earliestPurchaseDate,
            List<EvaluatedCutoffItem> items) {
    }
}
