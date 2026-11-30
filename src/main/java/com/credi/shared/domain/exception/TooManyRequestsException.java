package com.credi.shared.domain.exception;

/**
 * Signals that a caller exceeded the allowed request or failed-attempt rate limit.
 */
public class TooManyRequestsException extends DomainException {

    private static final String DEFAULT_CODE = "TOO_MANY_REQUESTS";

    private final long retryAfterSeconds;

    /**
     * Constructs a rate-limit exception using the default {@code TOO_MANY_REQUESTS} error code.
     *
     * @param message human-readable rate-limit explanation
     * @param retryAfterSeconds remaining lockout duration in seconds
     */
    public TooManyRequestsException(String message, long retryAfterSeconds) {
        this(DEFAULT_CODE, message, retryAfterSeconds);
    }

    /**
     * Constructs a rate-limit exception with an explicit machine-readable error code.
     *
     * @param errorCode stable error identifier
     * @param message human-readable rate-limit explanation
     * @param retryAfterSeconds remaining lockout duration in seconds
     */
    public TooManyRequestsException(String errorCode, String message, long retryAfterSeconds) {
        super(errorCode, message);
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }

    /**
     * Returns the number of seconds the caller should wait before retrying.
     *
     * @return positive retry delay in seconds
     */
    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
