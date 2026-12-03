package com.credi.shared.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.DomainException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Unit tests for {@link GlobalExceptionHandler} verifying every exception-to-HTTP mapping
 * and sanitized JSON error response structure.
 */
class GlobalExceptionHandlerTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-10T15:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private GlobalExceptionHandler handler;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler(FIXED_CLOCK);
        request = new MockHttpServletRequest("POST", "/api/test");
    }

    /**
     * Positive-path tests verifying domain, security, and validation exceptions map to exact HTTP statuses.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies ResourceNotFoundException (404), AccessDenied/Tenant (403), and AuthException (401).
         */
        @Test
        void mapsNotFoundForbiddenAndUnauthorizedCorrectly() {
            // Arrange
            ResourceNotFoundException notFound = new ResourceNotFoundException("No encontrado");
            UnauthorizedTenantAccessException tenantEx =
                    new UnauthorizedTenantAccessException("CROSS_TENANT", "Acceso denegado");
            AccessDeniedException accessEx = new AccessDeniedException("Denied");
            BadCredentialsException authEx = new BadCredentialsException("Credenciales invalidas");

            // Act
            ResponseEntity<ApiErrorResponse> r404 = handler.handleNotFound(notFound, request);
            ResponseEntity<ApiErrorResponse> r403Tenant = handler.handleForbidden(tenantEx, request);
            ResponseEntity<ApiErrorResponse> r403Spring = handler.handleForbidden(accessEx, request);
            ResponseEntity<ApiErrorResponse> r401 = handler.handleUnauthorized(authEx, request);

            // Assert
            assertThat(r404.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(r404.getBody().code()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(r403Tenant.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(r403Tenant.getBody().code()).isEqualTo("CROSS_TENANT");
            assertThat(r403Spring.getBody().code()).isEqualTo("ACCESS_DENIED");
            assertThat(r401.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(r401.getBody().message()).isEqualTo("Credenciales invalidas");
        }

        /**
         * Verifies BusinessRuleViolationException (422), PRODUCT_OUT_OF_STOCK (409),
         * and generic DomainException (400).
         */
        @Test
        void mapsBusinessRuleAndDomainExceptionsCorrectly() {
            // Arrange
            BusinessRuleViolationException bizEx =
                    new BusinessRuleViolationException("INVALID_IMAGE_URL", "URL invalida");
            BusinessRuleViolationException outOfStockEx = new BusinessRuleViolationException(
                    "PRODUCT_OUT_OF_STOCK", "El producto esta agotado y no puede venderse a credito.");
            DomainException domainEx = new DomainException("GENERIC_DOMAIN", "Error de dominio") {
            };

            // Act
            ResponseEntity<ApiErrorResponse> r422 = handler.handleBusinessRule(bizEx, request);
            ResponseEntity<ApiErrorResponse> r409 = handler.handleBusinessRule(outOfStockEx, request);
            ResponseEntity<ApiErrorResponse> r400 = handler.handleDomain(domainEx, request);

            // Assert
            assertThat(r422.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
            assertThat(r422.getBody().code()).isEqualTo("INVALID_IMAGE_URL");
            assertThat(r409.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(r409.getBody().code()).isEqualTo("PRODUCT_OUT_OF_STOCK");
            assertThat(r400.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(r400.getBody().code()).isEqualTo("GENERIC_DOMAIN");
            assertThat(r400.getBody().timestamp()).isEqualTo(FIXED_NOW);
        }

        /**
         * Verifies MethodArgumentNotValidException maps field errors to HTTP 400.
         */
        @Test
        void mapsMethodArgumentNotValidWithFieldErrors() {
            // Arrange
            BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
            binding.addError(new FieldError("req", "code", "El codigo es obligatorio."));
            binding.addError(new FieldError("req", "cashPrice", null, false, null, null, null));
            MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
            when(ex.getBindingResult()).thenReturn(binding);

            // Act
            ResponseEntity<ApiErrorResponse> r400 = handler.handleValidation(ex, request);

            // Assert
            assertThat(r400.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(r400.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(r400.getBody().fieldErrors()).hasSize(2);
            assertThat(r400.getBody().fieldErrors().get(0).field()).isEqualTo("code");
            assertThat(r400.getBody().fieldErrors().get(1).message()).isEqualTo("Invalid value");
        }

        /**
         * Verifies bad input, max upload size, database conflict (409), and unexpected errors (500).
         */
        @Test
        void mapsBadInputMaxUploadConflictAndUnexpectedErrors() {
            // Arrange
            HttpMessageNotReadableException jsonEx =
                    new HttpMessageNotReadableException("bad json", mock(HttpInputMessage.class));
            IllegalArgumentException argEx = new IllegalArgumentException("Bad arg");
            ConstraintViolationException cvEx = new ConstraintViolationException("Constraint", Set.of());
            MaxUploadSizeExceededException uploadEx = new MaxUploadSizeExceededException(2_097_152L);
            DataIntegrityViolationException conflictEx = new DataIntegrityViolationException("duplicate key");
            RuntimeException unexpectedEx = new RuntimeException("Null database connection");

            // Act
            ResponseEntity<ApiErrorResponse> rJson = handler.handleBadInput(jsonEx, request);
            ResponseEntity<ApiErrorResponse> rArg = handler.handleBadInput(argEx, request);
            ResponseEntity<ApiErrorResponse> rCv = handler.handleBadInput(cvEx, request);
            ResponseEntity<ApiErrorResponse> rUpload = handler.handleMaxUpload(uploadEx, request);
            ResponseEntity<ApiErrorResponse> rConflict = handler.handleConflict(conflictEx, request);
            ResponseEntity<ApiErrorResponse> r500 = handler.handleUnexpected(unexpectedEx, request);

            // Assert
            assertThat(rJson.getBody().message()).isEqualTo("Malformed JSON request payload.");
            assertThat(rArg.getBody().message()).isEqualTo("Bad arg");
            assertThat(rCv.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(rUpload.getBody().code()).isEqualTo("FILE_TOO_LARGE");
            assertThat(rConflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(rConflict.getBody().code()).isEqualTo("DATA_INTEGRITY_CONFLICT");
            assertThat(r500.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(r500.getBody().message()).isEqualTo("An unexpected internal error occurred.");
        }

        /**
         * Verifies UnrecognizedPropertyException unwrapping (400), missing endpoint (404),
         * and TooManyRequestsException (429 with Retry-After header).
         *
         * @throws Exception if JSON parser creation fails
         */
        @Test
        void mapsUnrecognizedPropertyMissingEndpointAndTooManyRequests() throws Exception {
            // Arrange
            UnrecognizedPropertyException unrecognized;
            try (JsonParser parser = new ObjectMapper().createParser("{\"bogusField\":1}")) {
                parser.nextToken();
                unrecognized = UnrecognizedPropertyException.from(
                        parser, Object.class, "bogusField", List.of("id"));
            }
            HttpMessageNotReadableException wrapped = new HttpMessageNotReadableException(
                    "JSON parse error", unrecognized, mock(HttpInputMessage.class));
            NoResourceFoundException noResource = new NoResourceFoundException(HttpMethod.GET, "/api/unknown");
            NoHandlerFoundException noHandler = new NoHandlerFoundException("GET", "/api/missing", new HttpHeaders());
            TooManyRequestsException rateLimitEx = new TooManyRequestsException("Locked out", 900L);

            // Act
            ResponseEntity<ApiErrorResponse> rUnknownProp = handler.handleBadInput(wrapped, request);
            ResponseEntity<ApiErrorResponse> rNoResource = handler.handleMissingEndpoint(noResource, request);
            ResponseEntity<ApiErrorResponse> rNoHandler = handler.handleMissingEndpoint(noHandler, request);
            ResponseEntity<ApiErrorResponse> r429 = handler.handleTooManyRequests(rateLimitEx, request);

            // Assert
            assertThat(rUnknownProp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(rUnknownProp.getBody().message()).contains("bogusField");
            assertThat(rNoResource.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(rNoResource.getBody().code()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(rNoHandler.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(rNoHandler.getBody().code()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(r429.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(r429.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("900");
            assertThat(r429.getBody().code()).isEqualTo("TOO_MANY_REQUESTS");
        }
    }

    /**
     * Error-path tests verifying null clock rejection in handler constructor.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies constructor rejects a null clock reference.
         */
        @Test
        void constructorRejectsNullClock() {
            // Arrange
            Clock nullClock = null;

            // Act
            Throwable thrown = catchThrowable(() -> new GlobalExceptionHandler(nullClock));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests verifying blank authentication messages and ApiErrorResponse helpers.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies blank or null AuthenticationException messages fall back to default Spanish copy.
         */
        @Test
        void blankAndNullAuthExceptionMessagesUseDefaultSpanishMessage() {
            // Arrange
            AuthenticationException blankMsgEx = new AuthenticationException("   ") {
            };
            AuthenticationException nullMsgEx = new AuthenticationException(null) {
            };

            // Act
            ResponseEntity<ApiErrorResponse> rBlank = handler.handleUnauthorized(blankMsgEx, request);
            ResponseEntity<ApiErrorResponse> rNull = handler.handleUnauthorized(nullMsgEx, request);
            ApiErrorResponse custom = new ApiErrorResponse(
                    FIXED_NOW, 400, "Bad Request", "ERR", "Msg", "/p", List.of());

            // Assert
            assertThat(rBlank.getBody().message()).isEqualTo("Credenciales inválidas.");
            assertThat(rNull.getBody().message()).isEqualTo("Credenciales inválidas.");
            assertThat(custom.fieldErrors()).isEmpty();
        }
    }
}
