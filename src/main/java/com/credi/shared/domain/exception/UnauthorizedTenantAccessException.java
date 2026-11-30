package com.credi.shared.domain.exception;

/**
 * Signals a multi-tenant isolation breach or unauthorized role/resource access attempt.
 *
 * <p>Raised whenever an authenticated user attempts to read or mutate records belonging
 * to another store or client outside their security context.</p>
 */
public class UnauthorizedTenantAccessException extends DomainException {

    private static final String DEFAULT_CODE = "UNAUTHORIZED_TENANT_ACCESS";

    /**
     * Constructs an unauthorized tenant access exception.
     *
     * @param message explanation of the access boundary violation
     */
    public UnauthorizedTenantAccessException(String message) {
        super(DEFAULT_CODE, message);
    }

    /**
     * Constructs an unauthorized tenant access exception with a custom code.
     *
     * @param errorCode specific authorization error code
     * @param message explanation of the access boundary violation
     */
    public UnauthorizedTenantAccessException(String errorCode, String message) {
        super(errorCode, message);
    }
}
