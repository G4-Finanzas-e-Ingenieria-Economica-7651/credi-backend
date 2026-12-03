package com.credi.credit.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.credit.application.PurchaseService;
import com.credi.credit.application.dto.CreatePurchaseRequest;
import com.credi.credit.application.dto.PurchaseCartItemRequest;
import com.credi.credit.application.dto.PurchaseDetailLineResponse;
import com.credi.credit.application.dto.PurchaseRecordResponse;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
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
import java.util.List;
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
 * REST controller tests for {@link PurchaseController}.
 */
@ExtendWith(MockitoExtension.class)
class PurchaseControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private PurchaseService purchaseService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new PurchaseController(purchaseService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for listing purchases and creating fractional-quantity credit purchases.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies GET and POST /api/store/purchases succeed with 200 and 201 status codes.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listAndCreatePurchaseReturnExpectedPayloads() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            UUID purchaseId = UUID.randomUUID();
            PurchaseDetailLineResponse line = new PurchaseDetailLineResponse(
                    1, productId, "ABA-030", "Lentejas bebe x Kg",
                    new BigDecimal("0.500"), new BigDecimal("9.50"), new BigDecimal("4.75"));
            PurchaseRecordResponse receipt = new PurchaseRecordResponse(
                    purchaseId, "REC-9011", "Lentejas bebe x Kg",
                    LocalDateTime.of(2026, 11, 10, 10, 0), CurrencyCode.PEN,
                    PurchaseModality.PAGO_UNICO, 1, new BigDecimal("4.75"), PurchaseStatus.REGISTRADA,
                    LocalDate.of(2026, 12, 5), null, null, new BigDecimal("795.25"),
                    List.of(line), List.of());
            CreatePurchaseRequest req = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(productId, new BigDecimal("0.500"))));

            when(purchaseService.listPurchases(clientId)).thenReturn(List.of(receipt));
            when(purchaseService.createPurchase(any())).thenReturn(receipt);

            // Act
            var listRes = mockMvc.perform(get("/api/store/purchases")
                    .param("clientId", clientId.toString()));
            var createRes = mockMvc.perform(post("/api/store/purchases")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].ticketCode").value("REC-9011"));
            createRes.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.totalCredit").value(4.75))
                    .andExpect(jsonPath("$.details[0].quantity").value(0.5));
        }
    }

    /**
     * Error-path tests for empty cart validation and insufficient credit line responses.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies empty cart returns 400 VALIDATION_ERROR and insufficient credit returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsEmptyCartAndInsufficientCreditLine() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            CreatePurchaseRequest req = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(UUID.randomUUID(), BigDecimal.ONE)));
            CreatePurchaseRequest badScaleReq = new CreatePurchaseRequest(
                    clientId, PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(UUID.randomUUID(), new BigDecimal("1.0005"))));
            when(purchaseService.createPurchase(any())).thenThrow(
                    new BusinessRuleViolationException("INSUFFICIENT_CREDIT_LINE", "Excedente de 20.00."));

            // Act
            var emptyRes = mockMvc.perform(post("/api/store/purchases")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var badScaleRes = mockMvc.perform(post("/api/store/purchases")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badScaleReq)));
            var creditRes = mockMvc.perform(post("/api/store/purchases")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            emptyRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            badScaleRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            creditRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INSUFFICIENT_CREDIT_LINE"));
        }

        /**
         * Verifies out-of-stock (AGOTADO) purchase rejection returns HTTP 409 Conflict.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsOutOfStockProductWithConflict409() throws Exception {
            // Arrange
            CreatePurchaseRequest req = new CreatePurchaseRequest(
                    UUID.randomUUID(), PurchaseModality.PAGO_UNICO, 1, null,
                    List.of(new PurchaseCartItemRequest(UUID.randomUUID(), BigDecimal.ONE)));
            when(purchaseService.createPurchase(any())).thenThrow(
                    new BusinessRuleViolationException(
                            "PRODUCT_OUT_OF_STOCK",
                            "El producto esta agotado y no puede venderse a credito."));

            // Act & Assert
            mockMvc.perform(post("/api/store/purchases")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PRODUCT_OUT_OF_STOCK"))
                    .andExpect(jsonPath("$.message")
                            .value("El producto esta agotado y no puede venderse a credito."));
        }
    }

    /**
     * Neutral-path tests verifying unfiltered store purchase listing and null service guard.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies listing without clientId queries all store purchases and null service fails.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void listsAllStorePurchasesWhenClientIdOmittedAndRejectsNullService() throws Exception {
            // Arrange
            when(purchaseService.listPurchases(null)).thenReturn(List.of());

            // Act
            var res = mockMvc.perform(get("/api/store/purchases"));
            Throwable nullThrown = catchThrowable(() -> new PurchaseController(null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            assertThat(nullThrown).isInstanceOf(NullPointerException.class);
        }
    }
}
