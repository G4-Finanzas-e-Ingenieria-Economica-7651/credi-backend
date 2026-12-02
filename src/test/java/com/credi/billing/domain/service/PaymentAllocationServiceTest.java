package com.credi.billing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link PaymentAllocationService} verifying Art. 1221 and Art. 1257 C.C. rules.
 */
@DisplayName("PaymentAllocationService Unit Tests")
class PaymentAllocationServiceTest {

    private PaymentAllocationService service;
    private UUID clientId;

    @BeforeEach
    void setUp() {
        service = new PaymentAllocationService();
        clientId = UUID.randomUUID();
    }

    private Corte buildCorte(BigDecimal capital, BigDecimal interest, CutoffStatus status) {
        BigDecimal total = capital.add(interest);
        return new Corte(
                clientId,
                LocalDateTime.of(2026, 10, 25, 23, 59),
                LocalDate.of(2026, 11, 5),
                capital,
                interest,
                total,
                status);
    }

    /**
     * Happy-path tests for valid full-payment allocations.
     */
    @Nested
    @DisplayName("Good Path Tests")
    class GoodPathTests {

        /**
         * Verifies CLI-001 overdue payment (142.78 + 0.07 mora = 142.85) allocates 0.07 mora,
         * 4.75 compensatory interest, and 138.03 capital.
         */
        @Test
        @DisplayName("Should allocate CLI-001 overdue payment 142.85 in Art. 1257 order")
        void shouldAllocateCli001OverduePaymentInArt1257Order() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.VENCIDO);
            BigDecimal mora = new BigDecimal("0.07");
            BigDecimal amountPaid = new BigDecimal("142.85");

            // Act
            PaymentAllocationResult result = service.allocatePayment(
                    corte, mora, amountPaid, PaymentMethod.EFECTIVO, null);

            // Assert
            assertThat(result.totalPaid()).isEqualByComparingTo("142.85");
            assertThat(result.moratoryInterestAllocated()).isEqualByComparingTo("0.07");
            assertThat(result.compensatoryInterestAllocated()).isEqualByComparingTo("4.75");
            assertThat(result.capitalAllocated()).isEqualByComparingTo("138.03");
            assertThat(result.paymentMethod()).isEqualTo(PaymentMethod.EFECTIVO);
            assertThat(result.operationNumber()).isNull();
        }

        /**
         * Verifies exact due date payment with zero moratory interest (mora = 0.00).
         */
        @Test
        @DisplayName("Should allocate exact due date payment with zero mora")
        void shouldAllocateExactDueDatePaymentWithZeroMora() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);
            BigDecimal mora = new BigDecimal("0.00");
            BigDecimal amountPaid = new BigDecimal("142.78");

            // Act
            PaymentAllocationResult result = service.allocatePayment(
                    corte, mora, amountPaid, PaymentMethod.EFECTIVO, null);

            // Assert
            assertThat(result.totalPaid()).isEqualByComparingTo("142.78");
            assertThat(result.moratoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(result.compensatoryInterestAllocated()).isEqualByComparingTo("4.75");
            assertThat(result.capitalAllocated()).isEqualByComparingTo("138.03");
        }

        /**
         * Verifies YAPE_PLIN and POS payments succeed when a valid operation number is provided and trimmed.
         */
        @Test
        @DisplayName("Should accept YAPE_PLIN and POS with valid trimmed operation number")
        void shouldAcceptYapePlinAndPosWithValidOperationNumber() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);

            // Act
            PaymentAllocationResult yapeResult = service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.YAPE_PLIN, "  YP-998877  ");
            PaymentAllocationResult posResult = service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.POS, "POS-12345");

            // Assert
            assertThat(yapeResult.operationNumber()).isEqualTo("YP-998877");
            assertThat(posResult.operationNumber()).isEqualTo("POS-12345");
        }

        /**
         * Verifies 6-arg allocatePayment includes overdue compensatory interest (143.19)
         * and allocateEarlySettlement settles Elena (241.44) and same-day 0-interest (180.00).
         */
        @Test
        @DisplayName("Should allocate overdue compensatory interest and early settlements in Art. 1257 order")
        void shouldAllocateOverdueCompensatoryAndEarlySettlement() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.VENCIDO);

            // Act
            PaymentAllocationResult overdueResult = service.allocatePayment(
                    corte,
                    new BigDecimal("0.07"),
                    new BigDecimal("0.34"),
                    new BigDecimal("143.19"),
                    PaymentMethod.EFECTIVO,
                    null);
            PaymentAllocationResult elenaEarly = service.allocateEarlySettlement(
                    new BigDecimal("240.00"),
                    new BigDecimal("1.44"),
                    new BigDecimal("241.44"),
                    PaymentMethod.EFECTIVO,
                    null);
            PaymentAllocationResult sameDayEarly = service.allocateEarlySettlement(
                    new BigDecimal("180.00"),
                    BigDecimal.ZERO,
                    new BigDecimal("180.00"),
                    PaymentMethod.POS,
                    "POS-001");

            // Assert
            assertThat(overdueResult.moratoryInterestAllocated()).isEqualByComparingTo("0.07");
            assertThat(overdueResult.compensatoryInterestAllocated()).isEqualByComparingTo("5.09");
            assertThat(overdueResult.capitalAllocated()).isEqualByComparingTo("138.03");
            assertThat(elenaEarly.moratoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(elenaEarly.compensatoryInterestAllocated()).isEqualByComparingTo("1.44");
            assertThat(elenaEarly.capitalAllocated()).isEqualByComparingTo("240.00");
            assertThat(sameDayEarly.compensatoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(sameDayEarly.capitalAllocated()).isEqualByComparingTo("180.00");
        }
    }

    /**
     * Error-path tests for Art. 1221 partial payment rejections, overpayments, and missing tender references.
     */
    @Nested
    @DisplayName("Bad Path Tests")
    class BadPathTests {

        /**
         * Verifies partial payments 10.00 and 100.00 are rejected under Art. 1221 C.C.
         */
        @Test
        @DisplayName("Should reject partial payments 10.00 and 100.00 under Art. 1221")
        void shouldRejectPartialPayments() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.VENCIDO);
            BigDecimal mora = new BigDecimal("0.07");

            // Act
            Throwable tenThrown = catchThrowable(() -> service.allocatePayment(
                    corte, mora, new BigDecimal("10.00"), PaymentMethod.EFECTIVO, null));
            Throwable hundredThrown = catchThrowable(() -> service.allocatePayment(
                    corte, mora, new BigDecimal("100.00"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(tenThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_REJECTED");
            assertThat(hundredThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_REJECTED");
        }

        /**
         * Verifies YAPE_PLIN and POS without operation number are rejected.
         */
        @Test
        @DisplayName("Should reject YAPE_PLIN and POS without operation number")
        void shouldRejectDigitalMethodsWithoutOperationNumber() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);

            // Act
            Throwable yapeThrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.YAPE_PLIN, null));
            Throwable posThrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.POS, "   "));

            // Assert
            assertThat(yapeThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "OPERATION_NUMBER_REQUIRED");
            assertThat(posThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "OPERATION_NUMBER_REQUIRED");
        }

        /**
         * Verifies overpayments exceeding total due are rejected.
         */
        @Test
        @DisplayName("Should reject payment exceeding exact total due")
        void shouldRejectOverpayment() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);

            // Act
            Throwable thrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("150.00"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PAYMENT_EXCEEDS_TOTAL_DUE");
        }

        /**
         * Verifies already paid cut-off statements cannot be paid again.
         */
        @Test
        @DisplayName("Should reject payment on already paid cut-off")
        void shouldRejectAlreadyPaidCutoff() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.PAGADO);

            // Act
            Throwable thrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "CUTOFF_ALREADY_PAID");
        }

        /**
         * Verifies operation numbers longer than 30 characters are rejected.
         */
        @Test
        @DisplayName("Should reject operation number exceeding 30 characters")
        void shouldRejectTooLongOperationNumber() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);
            String longOp = "1234567890123456789012345678901";

            // Act
            Throwable thrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.POS, longOp));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "OPERATION_NUMBER_TOO_LONG");
        }

        /**
         * Verifies operation numbers shorter than 4 chars or with invalid characters are rejected.
         */
        @Test
        @DisplayName("Should reject malformed or short operation number for YAPE_PLIN and POS")
        void shouldRejectMalformedOperationNumber() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);

            // Act
            Throwable shortThrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.YAPE_PLIN, "123"));
            Throwable badCharsThrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.POS, "OP@778!"));

            // Assert
            assertThat(shortThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_OPERATION_NUMBER");
            assertThat(badCharsThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_OPERATION_NUMBER");
        }

        /**
         * Verifies null payment amount and negative moratory interest are rejected.
         */
        @Test
        @DisplayName("Should reject null payment amount and negative moratory interest")
        void shouldRejectNullPaymentAmountAndNegativeMora() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);

            // Act
            Throwable nullAmountThrown = catchThrowable(() -> service.allocatePayment(
                    corte, BigDecimal.ZERO, null, PaymentMethod.EFECTIVO, null));
            Throwable negMoraThrown = catchThrowable(() -> service.allocatePayment(
                    corte, new BigDecimal("-0.01"), new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null));
            Throwable nullMoraThrown = catchThrowable(() -> service.allocatePayment(
                    corte, null, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(nullAmountThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PAYMENT_AMOUNT_REQUIRED");
            assertThat(negMoraThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(nullMoraThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral and boundary tests for optional fields, 30-char operation numbers, and zero-value edge cases.
     */
    @Nested
    @DisplayName("Neutral Path Tests")
    class NeutralPathTests {

        /**
         * Verifies EFECTIVO normalizes blank operation numbers to null and accepts 30-char POS references.
         */
        @Test
        @DisplayName("Should normalize blank operation number to null for EFECTIVO and accept 30-char POS ref")
        void shouldNormalizeBlankOperationNumberAndAcceptThirtyCharRef() {
            // Arrange
            Corte corte = buildCorte(new BigDecimal("138.03"), new BigDecimal("4.75"), CutoffStatus.GENERADO);
            String maxOp = "123456789012345678901234567890";

            // Act
            PaymentAllocationResult blankOp = service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, "   ");
            PaymentAllocationResult presentOp = service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, " REC-01 ");
            PaymentAllocationResult maxLenPos = service.allocatePayment(
                    corte, BigDecimal.ZERO, new BigDecimal("142.78"), PaymentMethod.POS, maxOp);

            // Assert
            assertThat(blankOp.operationNumber()).isNull();
            assertThat(presentOp.operationNumber()).isEqualTo("REC-01");
            assertThat(maxLenPos.operationNumber()).hasSize(30);
        }

        /**
         * Verifies zero-amount cut-off statement allocates zeros cleanly.
         */
        @Test
        @DisplayName("Should handle zero-amount cut-off statement")
        void shouldHandleZeroAmountCutoff() {
            // Arrange
            Corte corte = buildCorte(BigDecimal.ZERO, BigDecimal.ZERO, CutoffStatus.GENERADO);

            // Act
            PaymentAllocationResult result = service.allocatePayment(
                    corte, BigDecimal.ZERO, BigDecimal.ZERO, PaymentMethod.EFECTIVO, null);

            // Assert
            assertThat(result.totalPaid()).isEqualByComparingTo("0.00");
            assertThat(result.moratoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(result.compensatoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(result.capitalAllocated()).isEqualByComparingTo("0.00");
        }
    }
}
