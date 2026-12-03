package com.credi.store.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.credi.store.application.ProductCatalogService;
import com.credi.store.application.StockImageSearchService;
import com.credi.store.application.dto.ProductItemResponse;
import com.credi.store.application.dto.SaveProductRequest;
import com.credi.store.application.dto.StockImageSuggestionResponse;
import com.credi.store.application.dto.UpdateProductStatusRequest;
import com.credi.store.domain.model.ProductStatus;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link ProductCatalogController} covering CRUD, status toggles,
 * image uploads, and offline-safe stock image search.
 */
@ExtendWith(MockitoExtension.class)
class ProductCatalogControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ProductCatalogService productCatalogService;

    @Mock
    private StockImageSearchService stockImageSearchService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(
                new ProductCatalogController(productCatalogService, stockImageSearchService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests for listing, stock image suggestions, CRUD, status toggles, and image uploads.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies stock image search, listProducts, createProduct, updateProduct, status, and upload.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void catalogEndpointsExecuteFullCrudAndStockImageSearch() throws Exception {
            // Arrange
            UUID storeId = UUID.randomUUID();
            UUID prodId = UUID.randomUUID();
            ProductItemResponse item = new ProductItemResponse(
                    prodId, storeId, "ABA-001", "Arroz superior 5 kg", "Costeno", "Norte",
                    "Abarrotes", "Bolsa", "/assets/products/arroz-superior.jpg",
                    new BigDecimal("23.50"), new BigDecimal("24.50"), true, true, ProductStatus.ACTIVO);
            SaveProductRequest saveReq = new SaveProductRequest(
                    "ABA-001", "Arroz superior 5 kg", "Costeno", "Norte",
                    "Abarrotes", "Bolsa", new BigDecimal("23.50"), new BigDecimal("24.50"),
                    true, true, "/assets/products/arroz-superior.jpg");
            MockMultipartFile jpgFile = new MockMultipartFile(
                    "file", "arroz.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

            when(stockImageSearchService.search("arroz", 8)).thenReturn(List.of(
                    new StockImageSuggestionResponse(
                            "arroz-superior", "Arroz superior 5 kg", "Abarrotes",
                            "/assets/products/arroz-superior.jpg", "https://commons.wikimedia.org")));
            when(productCatalogService.listProducts("arroz", "Abarrotes", true)).thenReturn(List.of(item));
            when(productCatalogService.listProducts(null, null, false, ProductStatus.AGOTADO))
                    .thenReturn(List.of(item));
            when(productCatalogService.createProduct(any())).thenReturn(item);
            when(productCatalogService.updateProduct(eq(prodId), any())).thenReturn(item);
            when(productCatalogService.updateProductStatus(prodId, ProductStatus.AGOTADO)).thenReturn(item);
            when(productCatalogService.updateProductStatus(prodId, ProductStatus.BAJA)).thenReturn(item);
            when(productCatalogService.uploadProductImage(eq(prodId), any())).thenReturn(item);

            // Act
            var stockRes = mockMvc.perform(get("/api/store/products/stock-images").param("q", "arroz"));
            var listRes = mockMvc.perform(get("/api/store/products")
                    .param("search", "arroz")
                    .param("category", "Abarrotes")
                    .param("includeInactive", "true"));
            var agotadoListRes = mockMvc.perform(get("/api/store/products")
                    .param("status", "AGOTADO"));
            var createRes = mockMvc.perform(post("/api/store/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(saveReq)));
            var updateRes = mockMvc.perform(put("/api/store/products/" + prodId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(saveReq)));
            var agotadoStatusRes = mockMvc.perform(patch("/api/store/products/" + prodId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new UpdateProductStatusRequest(ProductStatus.AGOTADO))));
            var statusRes = mockMvc.perform(patch("/api/store/products/" + prodId + "/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new UpdateProductStatusRequest(ProductStatus.BAJA))));
            var uploadRes = mockMvc.perform(multipart("/api/store/products/" + prodId + "/image").file(jpgFile));

            // Assert
            stockRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("arroz-superior"));
            listRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("ABA-001"));
            agotadoListRes.andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("ABA-001"));
            createRes.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.imageUrl").value("/assets/products/arroz-superior.jpg"));
            updateRes.andExpect(status().isOk()).andExpect(jsonPath("$.code").value("ABA-001"));
            agotadoStatusRes.andExpect(status().isOk());
            statusRes.andExpect(status().isOk());
            uploadRes.andExpect(status().isOk());
        }
    }

    /**
     * Error-path tests for validation failures and unsafe image URL rejection.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies blank DTO fields return 400 and unsafe imageUrl returns 422 INVALID_IMAGE_URL.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidRequestAndUnsafeImageUrl() throws Exception {
            // Arrange
            SaveProductRequest badUrlReq = new SaveProductRequest(
                    "ABA-099", "Test", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.00"), new BigDecimal("5.50"), true, false, "javascript:alert(1)");
            when(productCatalogService.createProduct(any())).thenThrow(
                    new BusinessRuleViolationException("INVALID_IMAGE_URL", "URL no segura."));

            // Act
            var invalidRes = mockMvc.perform(post("/api/store/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"));
            var unsafeRes = mockMvc.perform(post("/api/store/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badUrlReq)));

            // Assert
            invalidRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            unsafeRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        }

        /**
         * Verifies >2 decimal places fail @Digits validation (400) and unknown properties return 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsExcessDecimalsAndUnknownJsonProperty() throws Exception {
            // Arrange
            SaveProductRequest threeDecimalReq = new SaveProductRequest(
                    "ABA-099", "Test", null, null, "Abarrotes", "Unidad",
                    new BigDecimal("5.123"), new BigDecimal("5.50"), true, false, null);

            // Act
            var decimalRes = mockMvc.perform(post("/api/store/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(threeDecimalReq)));
            var unknownFieldRes = mockMvc.perform(post("/api/store/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"code\":\"A1\",\"description\":\"Test\",\"category\":\"Cat\","
                            + "\"unitOfMeasure\":\"Unidad\",\"cashPrice\":5.00,\"creditPrice\":5.50,"
                            + "\"unexpected\":\"x\"}"));

            // Assert
            decimalRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            unknownFieldRes.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                    .andExpect(jsonPath("$.message").value("Unknown property 'unexpected' is not allowed."));
        }

        /**
         * Verifies invalid product codes and creditPrice below cashPrice return HTTP 400.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidProductCodeAndCreditPriceBelowCashPriceWith400() throws Exception {
            // Arrange
            SaveProductRequest badCode = new SaveProductRequest(
                    "A", "Arroz", null, null, "Abarrotes", "Kg",
                    new BigDecimal("5.00"), new BigDecimal("5.50"), true, false, null);
            SaveProductRequest badSymbolCode = new SaveProductRequest(
                    "ELE 001!", "Licuadora", null, null, "Otros", "Unidad",
                    new BigDecimal("200.00"), new BigDecimal("220.00"), true, true, null);
            SaveProductRequest creditBelowCash = new SaveProductRequest(
                    "ELE-099", "Licuadora", null, null, "Otros", "Unidad",
                    new BigDecimal("220.00"), new BigDecimal("200.00"), true, true, null);

            // Act & Assert
            mockMvc.perform(post("/api/store/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badCode)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badSymbolCode)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mockMvc.perform(post("/api/store/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(creditBelowCash)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    /**
     * Neutral-path tests verifying query alias 'q' and null constructor arguments.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies alias param q works on listProducts and constructor guards null dependencies.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void usesQueryAliasQAndRejectsNullDependencies() throws Exception {
            // Arrange
            when(productCatalogService.listProducts("leche", null, false)).thenReturn(List.of());

            // Act
            var res = mockMvc.perform(get("/api/store/products").param("q", "leche"));
            Throwable nullCatalog = catchThrowable(() -> new ProductCatalogController(null, stockImageSearchService));
            Throwable nullStock = catchThrowable(() -> new ProductCatalogController(productCatalogService, null));

            // Assert
            res.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            assertThat(nullCatalog).isInstanceOf(NullPointerException.class);
            assertThat(nullStock).isInstanceOf(NullPointerException.class);
        }
    }
}
