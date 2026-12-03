package com.credi.demo.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.CutOffService;
import com.credi.billing.application.dto.CutoffClientEntryResponse;
import com.credi.billing.application.dto.CutoffOverviewResponse;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.ClientExposureCache;
import com.credi.credit.application.CutoffOverdueCalculator;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.repository.FinanciamientoRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.demo.application.TableOrdering.ForeignKeyEdge;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.repository.TiendaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Verifies {@link ExpoBaselineRebaser} dynamic real-clock shifting across edge dates,
 * {@code parametro_tasa} preservation, catalog/client richness, and live {@link CutOffService}
 * execution for Luis ({@code CLI-005}).
 */
class ExpoBaselineRebaserTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final UUID STORE_ID = UUID.fromString("11111111-1111-4111-8111-000000000001");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-4222-8222-000000000002");

    private static String loadRawExpoBaseline() throws IOException {
        try (InputStream in = ExpoBaselineRebaserTest.class.getClassLoader()
                .getResourceAsStream(DemoCheckpointService.EXPO_BASELINE_RESOURCE)) {
            assertThat(in).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, JsonNode> byKey(JsonNode rows, String key) {
        Map<String, JsonNode> map = new HashMap<>();
        rows.forEach(row -> map.put(row.get(key).asText(), row));
        return map;
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Positive-path tests for dynamic rebasing and live cut-off generation.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies rebasing on 2026-12-02, 2026-12-03, 2027-01-15, and 2027-03-02 preserves
         * BCRP rate caps, BEB-003=AGOTADO, 7 clients, and Luis's valid closed cycle.
         */
        @Test
        void rebasesAcrossReferenceAndEdgeDatesKeepingBcrpRatesAndLuisCycleValid() throws IOException {
            // Arrange
            String raw = loadRawExpoBaseline();
            JsonNode rawTables = MAPPER.readTree(raw).get("tables");
            List<LocalDate> dates = List.of(
                    LocalDate.of(2026, 12, 2),
                    LocalDate.of(2026, 12, 3),
                    LocalDate.of(2027, 1, 15),
                    LocalDate.of(2027, 3, 2),
                    LocalDate.of(2027, 1, 22),
                    LocalDate.of(2027, 1, 31),
                    LocalDate.of(2028, 3, 2));

            // Act & Assert
            for (LocalDate today : dates) {
                JsonNode rebased = MAPPER.readTree(ExpoBaselineRebaser.rebase(raw, today)).get("tables");
                assertThat(rebased.get("parametro_tasa")).isEqualTo(rawTables.get("parametro_tasa"));

                Map<String, JsonNode> products = byKey(rebased.get("producto_servicio"), "codigo");
                assertThat(products.get("BEB-003").get("estado").asText()).isEqualTo("AGOTADO");
                assertThat(rebased.get("cliente")).hasSize(7);

                JsonNode luis = byKey(rebased.get("cliente"), "codigo_cliente").get("CLI-005");
                String luisId = luis.get("id_cliente").asText();
                JsonNode luisCond = byKey(rebased.get("condicion_crediticia"), "id_cliente").get(luisId);
                int diaCorte = luisCond.get("dia_corte").asInt();
                int diaPago = luisCond.get("dia_pago").asInt();
                assertThat(diaCorte).isBetween(1, 28);
                assertThat(diaPago).isBetween(1, 28);

                LocalDate expectedCutoff = ExpoBaselineRebaser.resolveLuisCutoffDate(today);
                assertThat(expectedCutoff).isBefore(today);
                assertThat(diaCorte).isEqualTo(expectedCutoff.getDayOfMonth());
                assertThat(diaPago).isEqualTo(expectedCutoff.plusDays(10).getDayOfMonth());

                List<LocalDate> luisPurchaseDates = new ArrayList<>();
                rebased.get("compra").forEach(c -> {
                    if (luisId.equals(c.get("id_cliente").asText())) {
                        luisPurchaseDates.add(LocalDateTime.parse(c.get("fecha_hora").asText()).toLocalDate());
                    }
                });
                assertThat(luisPurchaseDates).containsExactlyInAnyOrder(
                        expectedCutoff.minusDays(12),
                        expectedCutoff.minusDays(1));
            }
        }

        /**
         * Verifies CutOffService generates Luis's S/ 128.14 cut-off across 2026-12-02, 2026-12-03,
         * 2027-01-15, and 2027-03-02 with zero errors and zero duplicates on repeat runs.
         */
        @Test
        void cutOffServiceGeneratesLuisCutoffWithoutErrorsOrDuplicates() throws IOException {
            // Arrange
            String raw = loadRawExpoBaseline();
            List<LocalDate> dates = List.of(
                    LocalDate.of(2026, 12, 2),
                    LocalDate.of(2026, 12, 3),
                    LocalDate.of(2027, 1, 15),
                    LocalDate.of(2027, 3, 2));

            for (LocalDate today : dates) {
                String rebasedJson = ExpoBaselineRebaser.rebase(raw, today);
                CutoffHarness harness = new CutoffHarness(rebasedJson, today);
                TenantContext.setCurrentPrincipal(
                        new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_ID, null, "admin@donjose.pe"));

                // Act
                CutoffOverviewResponse first = harness.cutOffService.generateCutoffs(null);
                CutoffOverviewResponse second = harness.cutOffService.generateCutoffs(null);

                // Assert
                LocalDate expectedCutoff = ExpoBaselineRebaser.resolveLuisCutoffDate(today);
                LocalDate expectedPayment = expectedCutoff.plusDays(10);
                assertThat(first.cycleDateTime()).isEqualTo(expectedCutoff.atTime(23, 59));
                assertThat(first.paymentDueDate()).isEqualTo(expectedPayment);
                assertThat(first.clients()).hasSize(1);
                CutoffClientEntryResponse luisEntry = first.clients().get(0);
                assertThat(luisEntry.clientCode()).isEqualTo("CLI-005");
                assertThat(luisEntry.totalDue()).isEqualByComparingTo("128.14");
                assertThat(luisEntry.dueDate()).isEqualTo(expectedPayment);
                assertThat(luisEntry.status()).isEqualTo("GENERADO");

                assertThat(second.clients()).hasSize(1);
                assertThat(harness.cortesById.values().stream()
                        .filter(c -> c.getClienteId().equals(harness.luisId))
                        .count()).isEqualTo(1L);
            }
        }

        /**
         * Verifies DemoCheckpointService applies ExpoBaselineRebaser dynamically when baseline=expo.
         */
        @Test
        void demoCheckpointServiceRebasesExpoOnReset() throws IOException {
            // Arrange
            JdbcTemplate jdbc = mock(JdbcTemplate.class);
            ClientExposureCache cache = mock(ClientExposureCache.class);
            LoginRateLimiter limiter = mock(LoginRateLimiter.class);
            Clock clock = Clock.fixed(Instant.parse("2027-01-15T15:00:00Z"), ClockConfig.LIMA_ZONE);
            DemoCheckpointService service = new DemoCheckpointService(
                    jdbc, mock(PlatformTransactionManager.class), cache, limiter, clock, "expo");
            doReturn(List.of("cliente", "compra", "pago", "tienda", "usuario"))
                    .when(jdbc).queryForList(contains("relkind = 'r'"), eq(String.class));
            doReturn(List.of("compra_ticket_seq"))
                    .when(jdbc).queryForList(contains("relkind = 'S'"), eq(String.class));
            doReturn(List.of(new ForeignKeyEdge("cliente", "tienda")))
                    .when(jdbc).query(startsWith("SELECT child.relname"), any(RowMapper.class));
            doReturn(Arrays.asList((Integer) null))
                    .when(jdbc).query(startsWith("SELECT paso"), any(RowMapper.class), eq("semilla"));
            doReturn(List.of()).when(jdbc).queryForList(
                    startsWith("DELETE FROM demo_punto_control WHERE paso IS NOT NULL"), eq(String.class));
            doReturn(List.of()).when(jdbc).queryForList(startsWith("SELECT s.key"), eq("semilla"));

            // Act
            service.resetToSeed();

            // Assert
            org.mockito.ArgumentCaptor<String> payloadCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
            org.mockito.Mockito.verify(jdbc).update(
                    startsWith("INSERT INTO demo_punto_control (nombre, paso, creado_en, datos) VALUES"),
                    eq("semilla"),
                    payloadCaptor.capture());
            JsonNode stored = MAPPER.readTree(payloadCaptor.getValue()).get("tables");
            JsonNode luis = byKey(stored.get("cliente"), "codigo_cliente").get("CLI-005");
            JsonNode luisCond = byKey(stored.get("condicion_crediticia"), "id_cliente")
                    .get(luis.get("id_cliente").asText());
            assertThat(luisCond.get("dia_corte").asInt()).isEqualTo(13);
            assertThat(luisCond.get("dia_pago").asInt()).isEqualTo(23);
        }
    }

    /**
     * Error-path tests for invalid inputs passed to {@link ExpoBaselineRebaser}.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies malformed JSON or missing tables object fails fast.
         */
        @Test
        void rejectsMalformedOrMissingTablesJson() {
            // Act
            Throwable badJson = catchThrowable(
                    () -> ExpoBaselineRebaser.rebase("{not-json", LocalDate.of(2026, 12, 3)));
            Throwable noTables = catchThrowable(
                    () -> ExpoBaselineRebaser.rebase("{\"version\":1}", LocalDate.of(2026, 12, 3)));

            // Assert
            assertThat(badJson).isInstanceOf(java.io.UncheckedIOException.class);
            assertThat(noTables).isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static final class CutoffHarness {
        private final Map<UUID, Cliente> clientesById = new LinkedHashMap<>();
        private final Map<UUID, CondicionCrediticia> conditionsByClientId = new HashMap<>();
        private final Map<UUID, CondicionCrediticia> conditionsById = new HashMap<>();
        private final Map<UUID, Compra> comprasById = new LinkedHashMap<>();
        private final Map<UUID, Cuota> cuotasById = new LinkedHashMap<>();
        private final Map<UUID, Corte> cortesById = new LinkedHashMap<>();
        private final List<ItemCorte> itemCortes = new ArrayList<>();
        private final UUID luisId;
        private final CutOffService cutOffService;

        private CutoffHarness(String rebasedJson, LocalDate today) throws IOException {
            JsonNode tables = MAPPER.readTree(rebasedJson).get("tables");
            loadEntities(tables);
            this.luisId = clientesById.values().stream()
                    .filter(c -> "CLI-005".equals(c.getCodigoCliente()))
                    .map(Cliente::getIdCliente)
                    .findFirst()
                    .orElseThrow();

            ClienteRepository clienteRepo = mock(ClienteRepository.class);
            CondicionCrediticiaRepository condRepo = mock(CondicionCrediticiaRepository.class);
            CompraRepository compraRepo = mock(CompraRepository.class);
            FinanciamientoRepository finRepo = mock(FinanciamientoRepository.class);
            CuotaRepository cuotaRepo = mock(CuotaRepository.class);
            CorteRepository corteRepo = mock(CorteRepository.class);
            ItemCorteRepository itemRepo = mock(ItemCorteRepository.class);
            PagoRepository pagoRepo = mock(PagoRepository.class);
            TiendaRepository tiendaRepo = mock(TiendaRepository.class);
            AuditLogService auditLogService = mock(AuditLogService.class);

            when(clienteRepo.findByStoreIdOrderByCodigoClienteAsc(STORE_ID)).thenAnswer(inv ->
                    clientesById.values().stream()
                            .sorted(Comparator.comparing(Cliente::getCodigoCliente))
                            .toList());
            when(clienteRepo.findById(any(UUID.class))).thenAnswer(inv ->
                    Optional.ofNullable(clientesById.get(inv.getArgument(0))));
            when(condRepo.findByClienteIdClienteAndVigenteHastaIsNull(any(UUID.class))).thenAnswer(inv ->
                    Optional.ofNullable(conditionsByClientId.get(inv.getArgument(0))));
            when(condRepo.findById(any(UUID.class))).thenAnswer(inv ->
                    Optional.ofNullable(conditionsById.get(inv.getArgument(0))));

            when(compraRepo.findByClienteIdClienteOrderByFechaHoraDesc(any(UUID.class))).thenAnswer(inv -> {
                UUID cid = inv.getArgument(0);
                return comprasById.values().stream()
                        .filter(c -> c.getCliente().getIdCliente().equals(cid))
                        .sorted(Comparator.comparing(Compra::getFechaHora).reversed())
                        .toList();
            });
            when(compraRepo.findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                    any(UUID.class), any(), any(), any())).thenAnswer(inv -> {
                        UUID cid = inv.getArgument(0);
                        PurchaseModality mod = inv.getArgument(1);
                        PurchaseStatus st = inv.getArgument(2);
                        LocalDateTime maxTs = inv.getArgument(3);
                        return comprasById.values().stream()
                                .filter(c -> c.getCliente().getIdCliente().equals(cid))
                                .filter(c -> c.getModalidad() == mod && c.getEstado() == st)
                                .filter(c -> !c.getFechaHora().isAfter(maxTs))
                                .sorted(Comparator.comparing(Compra::getFechaHora))
                                .toList();
                    });
            when(compraRepo.findUnbilledPurchases(any(UUID.class), any(), any())).thenAnswer(inv -> {
                UUID cid = inv.getArgument(0);
                PurchaseModality mod = inv.getArgument(1);
                PurchaseStatus st = inv.getArgument(2);
                Set<UUID> billed = billedCompras(cid);
                return comprasById.values().stream()
                        .filter(c -> c.getCliente().getIdCliente().equals(cid))
                        .filter(c -> c.getModalidad() == mod && c.getEstado() == st)
                        .filter(c -> !billed.contains(c.getIdCompra()))
                        .sorted(Comparator.comparing(Compra::getFechaHora).reversed())
                        .toList();
            });
            when(compraRepo.findById(any(UUID.class))).thenAnswer(inv ->
                    Optional.ofNullable(comprasById.get(inv.getArgument(0))));

            when(cuotaRepo.findEligibleForCutoff(any(UUID.class), any(), any())).thenAnswer(inv -> {
                UUID cid = inv.getArgument(0);
                InstallmentStatus st = inv.getArgument(1);
                LocalDate maxDate = inv.getArgument(2);
                return cuotasById.values().stream()
                        .filter(q -> q.getFinanciamiento().getCompra().getCliente().getIdCliente().equals(cid))
                        .filter(q -> q.getEstado() == st && !q.getFechaVencimiento().isAfter(maxDate))
                        .sorted(Comparator.comparing(Cuota::getFechaVencimiento))
                        .toList();
            });
            when(cuotaRepo.findByFinanciamientoCompraClienteIdClienteAndEstadoInOrderByFechaVencimientoAsc(
                    any(UUID.class), anyCollection())).thenAnswer(inv -> {
                        UUID cid = inv.getArgument(0);
                        @SuppressWarnings("unchecked")
                        List<InstallmentStatus> sts = new ArrayList<>((java.util.Collection<InstallmentStatus>) inv
                                .getArgument(1));
                        return cuotasById.values().stream()
                                .filter(q -> q.getFinanciamiento().getCompra().getCliente().getIdCliente().equals(cid))
                                .filter(q -> sts.contains(q.getEstado()))
                                .sorted(Comparator.comparing(Cuota::getFechaVencimiento))
                                .toList();
                    });
            when(cuotaRepo.findUnbilledInstallments(any(UUID.class), anyCollection(), any())).thenReturn(List.of());
            when(cuotaRepo.findById(any(UUID.class))).thenAnswer(inv ->
                    Optional.ofNullable(cuotasById.get(inv.getArgument(0))));

            when(corteRepo.findByClienteIdInOrderByFechaHoraCorteDesc(anyCollection())).thenAnswer(inv -> {
                @SuppressWarnings("unchecked")
                Set<UUID> cids = new HashSet<>((java.util.Collection<UUID>) inv.getArgument(0));
                return cortesById.values().stream()
                        .filter(c -> cids.contains(c.getClienteId()))
                        .sorted(Comparator.comparing(Corte::getFechaHoraCorte).reversed())
                        .toList();
            });
            when(corteRepo.findByClienteIdOrderByFechaHoraCorteDesc(any(UUID.class))).thenAnswer(inv -> {
                UUID cid = inv.getArgument(0);
                return cortesById.values().stream()
                        .filter(c -> c.getClienteId().equals(cid))
                        .sorted(Comparator.comparing(Corte::getFechaHoraCorte).reversed())
                        .toList();
            });
            when(corteRepo.findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(any(UUID.class), any())).thenAnswer(
                    inv -> {
                        UUID cid = inv.getArgument(0);
                        LocalDateTime ts = inv.getArgument(1);
                        return cortesById.values().stream()
                                .filter(c -> c.getClienteId().equals(cid) && c.getFechaHoraCorte().equals(ts))
                                .sorted(Comparator.comparing(Corte::getSecuencia))
                                .toList();
                    });
            when(corteRepo.save(any(Corte.class))).thenAnswer(inv -> {
                Corte corte = inv.getArgument(0);
                if (corte.getIdCorte() == null) {
                    ReflectionTestUtils.setField(corte, "idCorte", UUID.randomUUID());
                }
                cortesById.put(corte.getIdCorte(), corte);
                return corte;
            });

            when(itemRepo.findBilledCompraIdsByClienteId(any(UUID.class))).thenAnswer(
                    inv -> billedCompras(inv.getArgument(0)));
            when(itemRepo.findBilledCuotaIdsByClienteId(any(UUID.class))).thenAnswer(inv -> {
                UUID cid = inv.getArgument(0);
                Set<UUID> ids = new HashSet<>();
                for (ItemCorte ic : itemCortes) {
                    if (ic.getCuotaId() != null && ic.getCorte().getClienteId().equals(cid)) {
                        ids.add(ic.getCuotaId());
                    }
                }
                return ids;
            });
            when(itemRepo.findByCorteIdCorteOrderByTipoItemAsc(any(UUID.class))).thenAnswer(inv -> {
                UUID corteId = inv.getArgument(0);
                return itemCortes.stream()
                        .filter(ic -> ic.getCorte().getIdCorte().equals(corteId))
                        .toList();
            });
            when(itemRepo.save(any(ItemCorte.class))).thenAnswer(inv -> {
                ItemCorte ic = inv.getArgument(0);
                if (ic.getIdItemCorte() == null) {
                    ReflectionTestUtils.setField(ic, "idItemCorte", UUID.randomUUID());
                }
                itemCortes.add(ic);
                return ic;
            });
            when(pagoRepo.findByCorteIdCorte(any(UUID.class))).thenReturn(Optional.empty());

            Clock clock = Clock.fixed(today.atTime(15, 0).atZone(ClockConfig.LIMA_ZONE).toInstant(),
                    ClockConfig.LIMA_ZONE);
            FinancialEngine engine = new FinancialEngine();
            CutoffOverdueCalculator overdueCalc = new CutoffOverdueCalculator(
                    itemRepo, compraRepo, cuotaRepo, engine, condRepo);
            ClientBalanceService balanceService = new ClientBalanceService(
                    condRepo, compraRepo, finRepo, cuotaRepo, corteRepo, itemRepo, pagoRepo,
                    engine, overdueCalc, new ClientExposureCache(), clock);
            this.cutOffService = new CutOffService(
                    clienteRepo, compraRepo, cuotaRepo, corteRepo, itemRepo, pagoRepo, tiendaRepo,
                    balanceService, engine, overdueCalc, auditLogService, clock);
        }

        private Set<UUID> billedCompras(UUID cid) {
            Set<UUID> ids = new HashSet<>();
            for (ItemCorte ic : itemCortes) {
                if (ic.getCompraId() != null && ic.getCorte().getClienteId().equals(cid)) {
                    ids.add(ic.getCompraId());
                }
            }
            return ids;
        }

        private void loadEntities(JsonNode tables) {
            for (JsonNode row : tables.get("cliente")) {
                UUID id = UUID.fromString(row.get("id_cliente").asText());
                Cliente c = new Cliente(
                        UUID.fromString(row.get("id_tienda").asText()),
                        row.get("id_usuario").isNull() ? null : UUID.fromString(row.get("id_usuario").asText()),
                        row.get("codigo_cliente").asText(),
                        DocumentType.valueOf(row.get("tipo_documento").asText()),
                        row.get("numero_documento").asText(),
                        row.get("nombres").asText(),
                        row.get("apellidos").asText(),
                        row.get("telefono").asText(),
                        row.get("direccion").asText(),
                        ClientStatus.valueOf(row.get("estado").asText()),
                        LocalDateTime.parse(row.get("created_at").asText()));
                ReflectionTestUtils.setField(c, "idCliente", id);
                clientesById.put(id, c);
            }
            for (JsonNode row : tables.get("condicion_crediticia")) {
                UUID cid = UUID.fromString(row.get("id_cliente").asText());
                UUID condId = UUID.fromString(row.get("id_condicion").asText());
                CondicionCrediticia cond = new CondicionCrediticia(
                        clientesById.get(cid),
                        CurrencyCode.valueOf(row.get("moneda").asText()),
                        new BigDecimal(row.get("limite_credito").asText()),
                        (short) row.get("plazo_max_meses").asInt(),
                        (short) row.get("dia_corte").asInt(),
                        LocalTime.parse(row.get("hora_corte").asText()),
                        (short) row.get("dia_pago").asInt(),
                        RateType.valueOf(row.get("tipo_tasa_comp").asText()),
                        RatePeriod.valueOf(row.get("periodo_tasa_comp").asText()),
                        new BigDecimal(row.get("tasa_comp").asText()),
                        row.get("capitalizacion_dias_comp").isNull()
                                ? null : (short) row.get("capitalizacion_dias_comp").asInt(),
                        RateType.valueOf(row.get("tipo_tasa_mora").asText()),
                        RatePeriod.valueOf(row.get("periodo_tasa_mora").asText()),
                        new BigDecimal(row.get("tasa_mora").asText()),
                        row.get("capitalizacion_dias_mora").isNull()
                                ? null : (short) row.get("capitalizacion_dias_mora").asInt(),
                        row.get("acepta_ley_27291").asBoolean(),
                        LocalDateTime.parse(row.get("vigente_desde").asText()));
                ReflectionTestUtils.setField(cond, "idCondicion", condId);
                conditionsByClientId.put(cid, cond);
                conditionsById.put(condId, cond);
            }
            Map<UUID, Financiamiento> finsById = new HashMap<>();
            for (JsonNode row : tables.get("compra")) {
                UUID id = UUID.fromString(row.get("id_compra").asText());
                Cliente cliente = clientesById.get(UUID.fromString(row.get("id_cliente").asText()));
                Compra compra = new Compra(
                        cliente,
                        UUID.fromString(row.get("id_usuario_registro").asText()),
                        row.get("codigo_ticket").asText(),
                        row.get("descripcion_resumen").asText(),
                        LocalDateTime.parse(row.get("fecha_hora").asText()),
                        CurrencyCode.valueOf(row.get("moneda").asText()),
                        PurchaseModality.valueOf(row.get("modalidad").asText()),
                        (short) row.get("numero_cuotas").asInt(),
                        new BigDecimal(row.get("total_credito").asText()),
                        PurchaseStatus.valueOf(row.get("estado").asText()));
                ReflectionTestUtils.setField(compra, "idCompra", id);
                compra.setCondicionId(UUID.fromString(row.get("id_condicion").asText()));
                comprasById.put(id, compra);
            }
            for (JsonNode row : tables.get("financiamiento")) {
                UUID fid = UUID.fromString(row.get("id_financiamiento").asText());
                Financiamiento fin = new Financiamiento(
                        comprasById.get(UUID.fromString(row.get("id_compra").asText())),
                        new BigDecimal(row.get("capital_inicial").asText()),
                        (short) row.get("dias_gracia").asInt(),
                        new BigDecimal(row.get("capital_capitalizado").asText()),
                        new BigDecimal(row.get("tasa_mensual").asText()),
                        LocalDate.parse(row.get("fecha_primer_pago").asText()),
                        (short) row.get("numero_cuotas").asInt(),
                        new BigDecimal(row.get("cuota_constante").asText()));
                ReflectionTestUtils.setField(fin, "idFinanciamiento", fid);
                finsById.put(fid, fin);
            }
            for (JsonNode row : tables.get("cuota")) {
                UUID qid = UUID.fromString(row.get("id_cuota").asText());
                Cuota cuota = new Cuota(
                        finsById.get(UUID.fromString(row.get("id_financiamiento").asText())),
                        (short) row.get("numero_cuota").asInt(),
                        LocalDate.parse(row.get("fecha_vencimiento").asText()),
                        new BigDecimal(row.get("capital").asText()),
                        new BigDecimal(row.get("interes").asText()),
                        new BigDecimal(row.get("importe").asText()),
                        new BigDecimal(row.get("saldo_insoluto").asText()),
                        InstallmentStatus.valueOf(row.get("estado").asText()));
                ReflectionTestUtils.setField(cuota, "idCuota", qid);
                cuotasById.put(qid, cuota);
            }
            for (JsonNode row : tables.get("corte")) {
                UUID id = UUID.fromString(row.get("id_corte").asText());
                Corte corte = new Corte(
                        UUID.fromString(row.get("id_cliente").asText()),
                        LocalDateTime.parse(row.get("fecha_hora_corte").asText()),
                        LocalDate.parse(row.get("fecha_pago").asText()),
                        new BigDecimal(row.get("capital_exigible").asText()),
                        new BigDecimal(row.get("interes_compensatorio").asText()),
                        new BigDecimal(row.get("total_corte").asText()),
                        CutoffStatus.valueOf(row.get("estado").asText()),
                        (short) row.get("secuencia").asInt());
                ReflectionTestUtils.setField(corte, "idCorte", id);
                corte.setCondicionId(UUID.fromString(row.get("id_condicion").asText()));
                cortesById.put(id, corte);
            }
            for (JsonNode row : tables.get("item_corte")) {
                UUID id = UUID.fromString(row.get("id_item_corte").asText());
                ItemCorte ic = new ItemCorte(
                        cortesById.get(UUID.fromString(row.get("id_corte").asText())),
                        row.get("id_compra").isNull() ? null : UUID.fromString(row.get("id_compra").asText()),
                        row.get("id_cuota").isNull() ? null : UUID.fromString(row.get("id_cuota").asText()),
                        CutoffItemType.valueOf(row.get("tipo_item").asText()),
                        new BigDecimal(row.get("capital").asText()),
                        new BigDecimal(row.get("interes").asText()),
                        new BigDecimal(row.get("total").asText()));
                ReflectionTestUtils.setField(ic, "idItemCorte", id);
                itemCortes.add(ic);
            }
        }
    }
}
