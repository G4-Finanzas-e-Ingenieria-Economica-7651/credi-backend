package com.credi.shared.domain.exception;

/**
 * Base runtime exception for domain and business invariant violations in Credi.
 *
 * <p>Carries a stable machine-readable {@code errorCode} suitable for REST error payloads
 * and audit diagnostics without exposing internal infrastructure details.</p>
 */
public abstract class DomainException extends RuntimeException {

    private final String errorCode;

    /**
     * Constructs a domain exception with a machine-readable code and message.
     *
     * @param errorCode stable error identifier
     * @param message human-readable explanation of the domain failure
     */
    protected DomainException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    /**
     * Constructs a domain exception wrapping an underlying cause.
     *
     * @param errorCode stable error identifier
     * @param message human-readable explanation of the domain failure
     * @param cause underlying exception
     */
    protected DomainException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    /**
     * Returns the stable machine-readable error code for API responses.
     *
     * @return non-blank error code string
     */
    public String getErrorCode() {
        return errorCode;
    }
}
