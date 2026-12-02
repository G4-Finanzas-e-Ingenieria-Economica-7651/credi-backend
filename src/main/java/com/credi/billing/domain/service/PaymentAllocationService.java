package com.credi.billing.domain.service;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.validation.InputValidation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Pure domain service enforcing Peruvian Civil Code payment rules and legal imputation order.
 *
 * <p>Implements Art. 1221 (rejecting partial payments below total collectible debt including mora),
 * Art. 1257 (imputing sequentially: 1. moratory interest, 2. compensatory interest, 3. capital),
 * and tender traceability requiring an operation reference for {@code YAPE_PLIN} and {@code POS}.</p>
 */
@Service
public class PaymentAllocationService {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /**
     * Constructs a stateless payment allocation domain service.
     */
    public PaymentAllocationService() {
    }

    /**
     * Validates tender rules and allocates a settlement payment against an unpaid cut-off statement
     * assuming zero additional overdue compensatory interest.
     *
     * @param corte target unpaid cut-off statement
     * @param moratoryInterest accrued overdue moratory interest as of the collection date
     * @param amountPaid monetary amount tendered by the customer
     * @param method payment tender method
     * @param operationNumber operation voucher reference required for Yape/Plin and POS
     * @return exact Art. 1257 allocation breakdown
     * @throws BusinessRuleViolationException if the statement is already paid, operation reference is missing,
     *                                        or tendered amount violates Art. 1221 full-payment rule
     */
    public PaymentAllocationResult allocatePayment(
            Corte corte,
            BigDecimal moratoryInterest,
            BigDecimal amountPaid,
            PaymentMethod method,
            String operationNumber) {
        return allocatePayment(corte, moratoryInterest, ZERO_MONEY, amountPaid, method, operationNumber);
    }

    /**
     * Validates tender rules and allocates a settlement payment against an unpaid cut-off statement
     * including both moratory interest and additional overdue compensatory interest.
     *
     * @param corte target unpaid cut-off statement
     * @param moratoryInterest accrued overdue moratory interest as of the collection date
     * @param overdueCompensatoryInterest additional compensatory interest accrued past due date
     * @param amountPaid monetary amount tendered by the customer
     * @param method payment tender method
     * @param operationNumber operation voucher reference required for Yape/Plin and POS
     * @return exact Art. 1257 allocation breakdown
     * @throws BusinessRuleViolationException if the statement is already paid, operation reference is missing,
     *                                        or tendered amount violates Art. 1221 full-payment rule
     */
    public PaymentAllocationResult allocatePayment(
            Corte corte,
            BigDecimal moratoryInterest,
            BigDecimal overdueCompensatoryInterest,
            BigDecimal amountPaid,
            PaymentMethod method,
            String operationNumber) {
        Objects.requireNonNull(corte, "Cut-off statement must not be null.");
        Objects.requireNonNull(method, "Payment method must not be null.");
        if (corte.getEstado() == CutoffStatus.PAGADO) {
            throw new BusinessRuleViolationException(
                    "CUTOFF_ALREADY_PAID", "Cut-off statement has already been settled.");
        }
        BigDecimal mora = nonNegativeMoney(moratoryInterest, "moratoryInterest");
        BigDecimal overdueComp = nonNegativeMoney(overdueCompensatoryInterest, "overdueCompensatoryInterest");
        BigDecimal originalComp = nonNegativeMoney(corte.getInteresCompensatorio(), "interesCompensatorio");
        BigDecimal compensatory = originalComp.add(overdueComp).setScale(2, RoundingMode.HALF_UP);
        BigDecimal capital = nonNegativeMoney(corte.getCapitalExigible(), "capitalExigible");
        return allocateComponents(mora, compensatory, capital, amountPaid, method, operationNumber);
    }

    /**
     * Validates tender rules and allocates an early settlement payment for an unbilled purchase or upcoming cut-off.
     *
     * @param principal collectible principal amount
     * @param accruedComp accrued compensatory interest up to the settlement date
     * @param amountPaid monetary amount tendered by the customer
     * @param method payment tender method
     * @param operationNumber operation voucher reference required for Yape/Plin and POS
     * @return exact Art. 1257 allocation breakdown with zero moratory interest
     * @throws BusinessRuleViolationException if operation reference is missing or amount violates Art. 1221
     */
    public PaymentAllocationResult allocateEarlySettlement(
            BigDecimal principal,
            BigDecimal accruedComp,
            BigDecimal amountPaid,
            PaymentMethod method,
            String operationNumber) {
        Objects.requireNonNull(method, "Payment method must not be null.");
        BigDecimal capital = nonNegativeMoney(principal, "principal");
        BigDecimal compensatory = nonNegativeMoney(accruedComp, "accruedComp");
        return allocateComponents(ZERO_MONEY, compensatory, capital, amountPaid, method, operationNumber);
    }

    private PaymentAllocationResult allocateComponents(
            BigDecimal mora,
            BigDecimal compensatory,
            BigDecimal capital,
            BigDecimal amountPaid,
            PaymentMethod method,
            String operationNumber) {
        String normalizedOp = normalizeAndValidateOperationNumber(method, operationNumber);
        if (amountPaid == null) {
            throw new BusinessRuleViolationException(
                    "PAYMENT_AMOUNT_REQUIRED", "Payment amount must be provided.");
        }

        BigDecimal totalDue = mora.add(compensatory).add(capital).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tendered = amountPaid.setScale(2, RoundingMode.HALF_UP);

        if (tendered.compareTo(totalDue) < 0) {
            throw new BusinessRuleViolationException(
                    "PARTIAL_PAYMENT_REJECTED",
                    "Partial payments are not accepted under Art. 1221 C.C.: tendered "
                            + tendered + " is below total due " + totalDue + ".");
        }
        if (tendered.compareTo(totalDue) > 0) {
            throw new BusinessRuleViolationException(
                    "PAYMENT_EXCEEDS_TOTAL_DUE",
                    "Payment amount " + tendered + " exceeds exact balance " + totalDue + ".");
        }

        BigDecimal remaining = tendered;
        BigDecimal allocatedMora = remaining.min(mora);
        remaining = remaining.subtract(allocatedMora);

        BigDecimal allocatedCompensatory = remaining.min(compensatory);
        remaining = remaining.subtract(allocatedCompensatory);

        BigDecimal allocatedCapital = remaining.min(capital);

        return new PaymentAllocationResult(
                tendered,
                allocatedMora,
                allocatedCompensatory,
                allocatedCapital,
                method,
                normalizedOp);
    }

    private String normalizeAndValidateOperationNumber(PaymentMethod method, String operationNumber) {
        String trimmed = operationNumber == null ? null : operationNumber.trim();
        if (method == PaymentMethod.YAPE_PLIN || method == PaymentMethod.POS) {
            if (trimmed == null || trimmed.isEmpty()) {
                throw new BusinessRuleViolationException(
                        "OPERATION_NUMBER_REQUIRED",
                        "Operation reference number is mandatory for " + method + " payments.");
            }
            if (trimmed.length() > 30) {
                throw new BusinessRuleViolationException(
                        "OPERATION_NUMBER_TOO_LONG",
                        "Operation reference number must not exceed 30 characters.");
            }
            if (!InputValidation.isValidOperationNumber(trimmed)) {
                throw new BusinessRuleViolationException(
                        "INVALID_OPERATION_NUMBER",
                        InputValidation.OPERATION_NUMBER_MESSAGE);
            }
            return trimmed;
        }
        return (trimmed == null || trimmed.isEmpty()) ? null : trimmed;
    }

    private BigDecimal nonNegativeMoney(BigDecimal value, String fieldName) {
        if (value == null) {
            throw new IllegalArgumentException(fieldName + " must not be null.");
        }
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(fieldName + " must not be negative.");
        }
        return scaled;
    }
}
