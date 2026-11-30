package com.credi.shared.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DomainException} and its specialized domain subclasses.
 */
class DomainExceptionTest {

    /**
     * Positive-path tests verifying custom error codes, messages, and cause propagation.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies constructors with explicit error codes across all concrete domain exceptions.
         */
        @Test
        void concreteExceptionsExposeCustomErrorCodeAndMessage() {
            // Arrange
            String ruleCode = "BCRP_CAP_EXCEEDED";
            String notFoundCode = "CLIENT_NOT_FOUND";
            String tenantCode = "CROSS_TENANT_ACCESS";

            // Act
            BusinessRuleViolationException ruleEx = new BusinessRuleViolationException(ruleCode, "Cap exceeded");
            ResourceNotFoundException notFoundEx = new ResourceNotFoundException(notFoundCode, "Client missing");
            UnauthorizedTenantAccessException tenantEx = new UnauthorizedTenantAccessException(
                    tenantCode, "Access denied");

            // Assert
            assertThat(ruleEx.getErrorCode()).isEqualTo(ruleCode);
            assertThat(ruleEx.getMessage()).isEqualTo("Cap exceeded");
            assertThat(notFoundEx.getErrorCode()).isEqualTo(notFoundCode);
            assertThat(notFoundEx.getMessage()).isEqualTo("Client missing");
            assertThat(tenantEx.getErrorCode()).isEqualTo(tenantCode);
            assertThat(tenantEx.getMessage()).isEqualTo("Access denied");
        }
    }

    /**
     * Negative-path tests verifying default error codes and exception throw behavior.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies single-argument constructors assign default error codes when thrown.
         */
        @Test
        void singleArgumentConstructorsAssignDefaultErrorCodes() {
            // Arrange
            String msg = "Rule violated";

            // Act
            Throwable ruleThrown = catchThrowable(() -> {
                throw new BusinessRuleViolationException(msg);
            });
            Throwable notFoundThrown = catchThrowable(() -> {
                throw new ResourceNotFoundException(msg);
            });
            Throwable tenantThrown = catchThrowable(() -> {
                throw new UnauthorizedTenantAccessException(msg);
            });

            // Assert
            assertThat(((DomainException) ruleThrown).getErrorCode()).isEqualTo("BUSINESS_RULE_VIOLATION");
            assertThat(((DomainException) notFoundThrown).getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(((DomainException) tenantThrown).getErrorCode()).isEqualTo("UNAUTHORIZED_TENANT_ACCESS");
        }
    }

    /**
     * Neutral-path tests verifying cause-wrapping constructor on {@link DomainException}.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that a subclass invoking the cause constructor preserves code, message, and root cause.
         */
        @Test
        void causeConstructorPreservesUnderlyingCause() {
            // Arrange
            IllegalStateException rootCause = new IllegalStateException("root");

            // Act
            DomainException ex = new DomainException("WRAPPED", "Wrapped failure", rootCause) {
            };

            // Assert
            assertThat(ex.getErrorCode()).isEqualTo("WRAPPED");
            assertThat(ex.getMessage()).isEqualTo("Wrapped failure");
            assertThat(ex.getCause()).isSameAs(rootCause);
        }
    }
}
