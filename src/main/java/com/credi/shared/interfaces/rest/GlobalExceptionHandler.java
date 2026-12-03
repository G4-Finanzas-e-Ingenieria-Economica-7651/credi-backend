package com.credi.shared.interfaces.rest;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.DomainException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Translates domain, validation, security, and persistence exceptions into uniform HTTP JSON errors.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    /**
     * Constructs the global exception handler using the shared deterministic clock.
     *
     * @param clock application clock used to timestamp error payloads
     */
    public GlobalExceptionHandler(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Maps missing domain resource errors to HTTP 404 Not Found.
     *
     * @param ex thrown resource-not-found exception
     * @param request current HTTP request
     * @return structured 404 error response
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            ResourceNotFoundException ex,
            HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getErrorCode(), ex.getMessage(), request);
    }

    /**
     * Maps missing routes and static resources to HTTP 404 Not Found.
     *
     * @param ex missing handler or static resource exception
     * @param request current HTTP request
     * @return structured 404 error response
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ApiErrorResponse> handleMissingEndpoint(
            Exception ex,
            HttpServletRequest request) {
        return build(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "Resource not found: " + request.getRequestURI(),
                request);
    }

    /**
     * Maps rate-limit exceptions to HTTP 429 Too Many Requests with a {@code Retry-After} header.
     *
     * @param ex thrown rate-limit exception
     * @param request current HTTP request
     * @return structured 429 error response
     */
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiErrorResponse> handleTooManyRequests(
            TooManyRequestsException ex,
            HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.of(
                Instant.now(clock),
                HttpStatus.TOO_MANY_REQUESTS.value(),
                HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(body);
    }

    /**
     * Maps tenant isolation and Spring Security access denials to HTTP 403 Forbidden.
     *
     * @param ex thrown authorization exception
     * @param request current HTTP request
     * @return structured 403 error response
     */
    @ExceptionHandler({UnauthorizedTenantAccessException.class, AccessDeniedException.class})
    public ResponseEntity<ApiErrorResponse> handleForbidden(
            Exception ex,
            HttpServletRequest request) {
        String code = ex instanceof DomainException domainEx ? domainEx.getErrorCode() : "ACCESS_DENIED";
        return build(HttpStatus.FORBIDDEN, code, ex.getMessage(), request);
    }

    /**
     * Maps Spring Security authentication errors to HTTP 401 Unauthorized.
     *
     * @param ex thrown authentication failure
     * @param request current HTTP request
     * @return structured 401 error response
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthorized(
            AuthenticationException ex,
            HttpServletRequest request) {
        String message = ex.getMessage() != null && !ex.getMessage().isBlank()
                ? ex.getMessage()
                : "Credenciales inválidas.";
        return build(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED", message, request);
    }

    /**
     * Maps financial and legal business rule violations to HTTP 422 Unprocessable Entity,
     * or HTTP 409 Conflict when an item is out of stock ({@code PRODUCT_OUT_OF_STOCK}).
     *
     * @param ex thrown business rule violation
     * @param request current HTTP request
     * @return structured 422 or 409 error response
     */
    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleBusinessRule(
            BusinessRuleViolationException ex,
            HttpServletRequest request) {
        HttpStatus status = "PRODUCT_OUT_OF_STOCK".equals(ex.getErrorCode())
                ? HttpStatus.CONFLICT
                : HttpStatus.UNPROCESSABLE_ENTITY;
        return build(status, ex.getErrorCode(), ex.getMessage(), request);
    }

    /**
     * Maps general domain exceptions to HTTP 400 Bad Request.
     *
     * @param ex thrown domain exception
     * @param request current HTTP request
     * @return structured 400 error response
     */
    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ApiErrorResponse> handleDomain(
            DomainException ex,
            HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getErrorCode(), ex.getMessage(), request);
    }

    /**
     * Maps Jakarta bean validation failures to HTTP 400 with field-level details.
     *
     * @param ex thrown argument validation exception
     * @param request current HTTP request
     * @return structured 400 error response listing invalid fields
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        List<ApiErrorResponse.FieldValidationError> fieldErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(err -> new ApiErrorResponse.FieldValidationError(
                        err.getField(),
                        err.getDefaultMessage() != null ? err.getDefaultMessage() : "Invalid value"))
                .toList();
        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(clock),
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "VALIDATION_ERROR",
                "One or more request fields failed validation.",
                request.getRequestURI(),
                fieldErrors);
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * Maps constraint violations, malformed JSON bodies, and illegal arguments to HTTP 400.
     *
     * @param ex thrown input or constraint exception
     * @param request current HTTP request
     * @return structured 400 error response
     */
    @ExceptionHandler({
            ConstraintViolationException.class,
            IllegalArgumentException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadInput(
            Exception ex,
            HttpServletRequest request) {
        String message = ex.getMessage();
        if (ex instanceof HttpMessageNotReadableException notReadable) {
            UnrecognizedPropertyException unrecognized = findCause(notReadable, UnrecognizedPropertyException.class);
            if (unrecognized != null) {
                message = "Unknown property '" + unrecognized.getPropertyName() + "' is not allowed.";
            } else {
                message = "Malformed JSON request payload.";
            }
        }
        return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message, request);
    }

    private <T extends Throwable> T findCause(Throwable root, Class<T> targetType) {
        Throwable current = root;
        while (current != null) {
            if (targetType.isInstance(current)) {
                return targetType.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }

    /**
     * Maps multipart upload limit breaches (over 2 MB) to HTTP 400 Bad Request.
     *
     * @param ex upload size limit exception
     * @param request current HTTP request
     * @return structured 400 error response
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUpload(
            MaxUploadSizeExceededException ex,
            HttpServletRequest request) {
        return build(
                HttpStatus.BAD_REQUEST,
                "FILE_TOO_LARGE",
                "Uploaded file exceeds the maximum allowed size of 2 MB.",
                request);
    }

    /**
     * Maps database uniqueness and foreign-key conflicts to HTTP 409 without exposing SQL internals.
     *
     * @param ex database integrity exception
     * @param request current HTTP request
     * @return structured 409 error response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(
            DataIntegrityViolationException ex,
            HttpServletRequest request) {
        LOGGER.warn("Database integrity violation at {}: {}", request.getRequestURI(), ex.getMessage());
        return build(
                HttpStatus.CONFLICT,
                "DATA_INTEGRITY_CONFLICT",
                "The operation conflicts with an existing record or constraint.",
                request);
    }

    /**
     * Handles any uncaught runtime exception safely without leaking internal stack traces.
     *
     * @param ex unexpected exception
     * @param request current HTTP request
     * @return generic HTTP 500 error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception ex,
            HttpServletRequest request) {
        LOGGER.error("Unhandled exception at {}", request.getRequestURI(), ex);
        return build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "An unexpected internal error occurred.",
                request);
    }

    private ResponseEntity<ApiErrorResponse> build(
            HttpStatus status,
            String code,
            String message,
            HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.of(
                Instant.now(clock),
                status.value(),
                status.getReasonPhrase(),
                code,
                message,
                request.getRequestURI());
        return ResponseEntity.status(status).body(body);
    }
}
