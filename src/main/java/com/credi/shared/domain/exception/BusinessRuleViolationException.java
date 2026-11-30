package com.credi.shared.domain.exception;

/**
 * Signals a breach of financial, legal, or operational business rules.
 *
 * <p>Used for BCRP rate cap violations, insufficient credit availability, blocked clients,
 * invalid catalog modalities, and Peruvian Civil Code payment rejections (Art. 1221).</p>
 */
public class BusinessRuleViolationException extends DomainException {

    private static final String DEFAULT_CODE = "BUSINESS_RULE_VIOLATION";

    /**
     * Constructs a business rule violation using the default error code.
     *
     * @param message clear explanation of the violated business rule
     */
    public BusinessRuleViolationException(String message) {
        super(DEFAULT_CODE, message);
    }

    /**
     * Constructs a business rule violation with an explicit domain error code.
     *
     * @param errorCode specific error code such as {@code BCRP_CAP_EXCEEDED}
     * @param message clear explanation of the violated business rule
     */
    public BusinessRuleViolationException(String errorCode, String message) {
        super(errorCode, message);
    }
}
