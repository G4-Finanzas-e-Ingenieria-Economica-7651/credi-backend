package com.credi.shared.domain.exception;

/**
 * Signals that a requested domain aggregate or entity does not exist within scope.
 */
public class ResourceNotFoundException extends DomainException {

    private static final String DEFAULT_CODE = "RESOURCE_NOT_FOUND";

    /**
     * Constructs a not-found exception with a descriptive message.
     *
     * @param message explanation identifying the missing resource
     */
    public ResourceNotFoundException(String message) {
        super(DEFAULT_CODE, message);
    }

    /**
     * Constructs a not-found exception with an explicit error code.
     *
     * @param errorCode specific error code
     * @param message explanation identifying the missing resource
     */
    public ResourceNotFoundException(String errorCode, String message) {
        super(errorCode, message);
    }
}
