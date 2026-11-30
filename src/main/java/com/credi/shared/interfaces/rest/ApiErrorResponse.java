package com.credi.shared.interfaces.rest;

import java.time.Instant;
import java.util.List;

/**
 * Standardized REST error payload returned across all Credi API endpoints.
 *
 * @param timestamp instant when the error response was produced
 * @param status HTTP status numeric code
 * @param error HTTP status reason phrase
 * @param code stable machine-readable application error code
 * @param message human-readable description of the failure
 * @param path request URI path that triggered the error
 * @param fieldErrors optional list of bean-validation field failures
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        List<FieldValidationError> fieldErrors) {

    /**
     * Creates an {@link ApiErrorResponse} without per-field validation details.
     *
     * @param timestamp response generation instant
     * @param status HTTP status code
     * @param error HTTP reason phrase
     * @param code application error code
     * @param message descriptive error message
     * @param path request URI path
     * @return standardized error response with an empty field error list
     */
    public static ApiErrorResponse of(
            Instant timestamp,
            int status,
            String error,
            String code,
            String message,
            String path) {
        return new ApiErrorResponse(timestamp, status, error, code, message, path, List.of());
    }

    /**
     * Single input validation failure tied to a request payload property.
     *
     * @param field invalid property name
     * @param message validation error explanation
     */
    public record FieldValidationError(String field, String message) {
    }
}
