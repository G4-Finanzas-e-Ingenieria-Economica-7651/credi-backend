package com.credi.billing.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.billing.application.CollectionService;
import com.credi.billing.application.dto.CreatePaymentRequest;
import com.credi.billing.application.dto.EarlySettlementRequest;
import com.credi.billing.application.dto.EarlySettlementTargetType;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.billing.application.dto.PaymentReceiptResponse;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link PaymentController}.
 */
@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CollectionService collectionService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new PaymentController(collectionService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying Art. 1221/1257 payment registration returns HTTP 201 receipt.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies POST /api/store/payments returns HTTP 201 receipt with Art. 1257 breakdown.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void registerPaymentReturnsCreatedReceipt() throws Exception {
            // Arrange
            UUID paymentId = UUID.randomUUID();
            UUID cutoffId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            PaymentReceiptResponse receipt = new PaymentReceiptResponse(
                    paymentId, cutoffId, "Bodega Don Jose", clientId, "CLI-001", "Maria Mendoza",
                    "72819043", CurrencyCode.PEN, LocalDateTime.of(2026, 11, 10, 10, 0),
                    PaymentMethod.YAPE_PLIN, "OP-778219",
                    new PaymentAllocationBreakdownDto(
                            new BigDecimal("0.07"), new BigDecimal("4.75"),
                            new BigDecimal("138.03"), new BigDecimal("142.85")),
                    BigDecimal.ZERO, new BigDecimal("218.02"));
            CreatePaymentRequest req = new CreatePaymentRequest(
                    cutoffId, new BigDecimal("142.85"), PaymentMethod.YAPE_PLIN, "OP-778219");
            when(collectionService.registerPayment(any())).thenReturn(receipt);

            // Act
            var res = mockMvc.perform(post("/api/store/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            res.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.allocation.mora").value(0.07))
                    .andExpect(jsonPath("$.availableCreditAfterPayment").value(218.02));
        }

        /**
         * Verifies POST /api/store/payments/early-settle returns HTTP 201 receipt with PAG folio code.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void earlySettleReturnsCreatedReceipt() throws Exception {
            // Arrange
            UUID paymentId = UUID.randomUUID();
            UUID compraId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            PaymentReceiptResponse receipt = new PaymentReceiptResponse(
                    paymentId, null, "Bodega Don Jose", clientId, "CLI-004", "Elena Vargas",
                    "46829105", CurrencyCode.PEN, LocalDateTime.of(2026, 11, 10, 10, 0),
                    PaymentMethod.EFECTIVO, null,
                    new PaymentAllocationBreakdownDto(
                            BigDecimal.ZERO, new BigDecimal("1.44"),
                            new BigDecimal("240.00"), new BigDecimal("241.44")),
                    BigDecimal.ZERO, new BigDecimal("1000.00"), "PAG-0002");
            EarlySettlementRequest req = new EarlySettlementRequest(
                    EarlySettlementTargetType.COMPRA, compraId, new BigDecimal("241.44"),
                    PaymentMethod.EFECTIVO, null, LocalDate.of(2026, 11, 10));
            when(collectionService.earlySettle(any())).thenReturn(receipt);

            // Act
            var res = mockMvc.perform(post("/api/store/payments/early-settle")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            res.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.cutOffId").doesNotExist())
                    .andExpect(jsonPath("$.allocation.total").value(241.44))
                    .andExpect(jsonPath("$.receiptCode").value("PAG-0002"));
        }
    }

    /**
     * Error-path tests verifying missing fields (400) and Art. 1221 partial payment rejection (422).
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies partial payments 10.00/100.00 return HTTP 422 and missing fields return 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsPartialPaymentWith422AndMissingFieldsWith400() throws Exception {
            // Arrange
            CreatePaymentRequest partial = new CreatePaymentRequest(
                    UUID.randomUUID(), new BigDecimal("10.00"), PaymentMethod.EFECTIVO, null);
            when(collectionService.registerPayment(any())).thenThrow(
                    new BusinessRuleViolationException("PARTIAL_PAYMENT_REJECTED", "Art. 1221."));

            // Act
            var emptyRes = mockMvc.perform(post("/api/store/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var partialRes = mockMvc.perform(post("/api/store/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(partial)));

            // Assert
            emptyRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            partialRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PARTIAL_PAYMENT_REJECTED"));
        }

        /**
         * Verifies invalid operation numbers for YAPE_PLIN and POS fail with HTTP 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidOperationNumberForDigitalPaymentsWith400() throws Exception {
            // Arrange
            CreatePaymentRequest shortOp = new CreatePaymentRequest(
                    UUID.randomUUID(), new BigDecimal("142.85"), PaymentMethod.YAPE_PLIN, "12");
            CreatePaymentRequest badCharsOp = new CreatePaymentRequest(
                    UUID.randomUUID(), new BigDecimal("142.85"), PaymentMethod.POS, "OP@123!");
            EarlySettlementRequest blankEarlyOp = new EarlySettlementRequest(
                    EarlySettlementTargetType.COMPRA, UUID.randomUUID(), new BigDecimal("241.44"),
                    PaymentMethod.YAPE_PLIN, "   ");

            // Act & Assert
            mockMvc.perform(post("/api/store/payments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(shortOp)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/payments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badCharsOp)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/payments/early-settle")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(blankEarlyOp)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    /**
     * Neutral-path tests verifying JsonAlias deserialization and null constructor rejection.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies JsonAlias fields (cutoffId/amount) bind cleanly and null service throws.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void supportsJsonAliasesAndRejectsNullService() throws Exception {
            // Arrange
            UUID cutoffId = UUID.randomUUID();
            PaymentReceiptResponse receipt = new PaymentReceiptResponse(
                    UUID.randomUUID(), cutoffId, "Bodega", UUID.randomUUID(), "CLI-001", "Maria",
                    "72819043", CurrencyCode.PEN, LocalDateTime.of(2026, 11, 10, 10, 0),
                    PaymentMethod.EFECTIVO, null,
                    new PaymentAllocationBreakdownDto(
                            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("50.00"), new BigDecimal("50.00")),
                    BigDecimal.ZERO, new BigDecimal("500.00"));
            when(collectionService.registerPayment(any())).thenReturn(receipt);

            // Act
            var res = mockMvc.perform(post("/api/store/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"cutoffId\":\"" + cutoffId
                            + "\",\"amount\":50.00,\"paymentMethod\":\"EFECTIVO\"}"));
            Throwable nullThrown = catchThrowable(() -> new PaymentController(null));

            // Assert
            res.andExpect(status().isCreated()).andExpect(jsonPath("$.cutOffId").value(cutoffId.toString()));
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
