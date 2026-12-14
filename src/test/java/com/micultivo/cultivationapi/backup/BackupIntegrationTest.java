package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BackupIntegrationTest {
    private static final String URL = "/api/v2/backups";
    private static final String RESTORE = URL + "/restore/";
    private static final String ZONE = "America/Argentina/Buenos_Aires";
    @TempDir static Path directory;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("cultivation.backup.trust-directory", () -> directory.resolve("trust").toString());
    }

    private final MockMvc mvc;
    private final ObjectMapper mapper;
    private final BackupService service;
    private final BackupEvidence evidence;
    private final CatalogService catalog;
    private final PracticeCalendar calendar;
    private final RecordIdentities ids;
    private final TransactionTemplate transactions;
    private final JdbcTemplate jdbc;

    @Autowired
    BackupIntegrationTest(MockMvc mvc, ObjectMapper mapper, BackupService service, BackupEvidence evidence,
                          CatalogService catalog, PracticeCalendar calendar, RecordIdentities ids,
                          TransactionTemplate transactions, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.mapper = mapper;
        this.service = service;
        this.evidence = evidence;
        this.catalog = catalog;
        this.calendar = calendar;
        this.ids = ids;
        this.transactions = transactions;
        this.jdbc = jdbc;
    }

    private byte[] exportFromTemporarySource() {
        return transactions.execute(tx -> {
            calendar.configure(new PracticeCalendar.Settings(ZONE, null));
            catalog.create(Cultivation.Profile.named("Cultivo sin sesiones"));
            ids.retire(ids.register("session"));
            byte[] result = service.export().content();
            tx.setRollbackOnly();
            return result;
        });
    }

    @Test
    void verifiesPreviewAndRechecksEvidenceAndDestinationOnConfirm() throws Exception {
        byte[] bytes = exportFromTemporarySource();
        assertThat(catalog.list(null)).isEmpty();
        byte[] changed = java.util.Arrays.copyOf(bytes, bytes.length + 1);
        changed[bytes.length] = ' ';
        mvc.perform(post(RESTORE + "preview").contentType(APPLICATION_JSON).content(changed))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("UNVERIFIED_BACKUP"));
        var preview = service.preview(bytes);
        assertThatThrownBy(() -> service.confirm(bytes, UUID.randomUUID())).isInstanceOf(DomainException.class);
        Files.delete(directory.resolve("trust").resolve(preview.sha256() + ".sha256"));
        assertThatThrownBy(() -> service.confirm(bytes, preview.token())).isInstanceOf(DomainException.class);
        evidence.register(bytes);
        catalog.create(Cultivation.Profile.named("Later"));
        mvc.perform(post(RESTORE + "confirm").header("X-Restore-Token", preview.token())
                        .contentType(APPLICATION_JSON).content(bytes))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTORE_TARGET_NOT_EMPTY"));
        assertThat(catalog.list(null)).singleElement().satisfies(c -> assertThat(c.profile().name()).isEqualTo("Later"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cultivation_calendar", Long.class)).isZero();
    }

    @Test
    void rejectsRetiredIdentityAlone() {
        byte[] bytes = exportFromTemporarySource();
        transactions.executeWithoutResult(tx -> ids.retire(ids.register("session")));
        assertThatThrownBy(() -> service.preview(bytes)).isInstanceOf(DomainException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void calendarIsPersonalDataEvenIfNoSessionsExist() {
        byte[] bytes = exportFromTemporarySource();
        calendar.configure(new PracticeCalendar.Settings(ZONE, null));
        assertThatThrownBy(() -> service.preview(bytes)).isInstanceOf(DomainException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void twoConfirmationsCannotBothCommit() throws Exception {
        byte[] bytes = exportFromTemporarySource();
        var preview = service.preview(bytes);
        var gate = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<String> attempt = () -> {
            gate.await();
            try {
                service.confirm(bytes, preview.token());
                return "OK";
            } catch (DomainException error) {
                return error.code();
            }
        };
        try (var workers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(attempt);
            var second = workers.submit(attempt);
            assertThat(java.util.List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder("OK", "RESTORE_TARGET_NOT_EMPTY");
        }
        assertSameContents(bytes, service.export().content());
    }

    @Test
    void independentCollectionsCanBeReordered() throws Exception {
        var doc = (ObjectNode) mapper.readTree(fixture());
        var plans = doc.withArray("plannedRests");
        plans.add(plans.remove(0));
        byte[] bytes = mapper.writeValueAsBytes(doc);
        evidence.register(bytes);
        var preview = service.preview(bytes);
        service.confirm(bytes, preview.token());
        assertSameContents(fixture(), service.export().content());
    }

    @Test
    void failedLastInsertRollsBackAllCollections() {
        byte[] bytes = fixture();
        evidence.register(bytes);
        var preview = service.preview(bytes);
        jdbc.execute("ALTER TABLE journal_item ADD CONSTRAINT fail_last CHECK (item_kind <> 'reference')");
        assertThatThrownBy(() -> service.confirm(bytes, preview.token()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM record_identity", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cultivation_calendar", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_item", Long.class)).isZero();
    }

    @Test
    void emptyCatalogEntryAndRetiredIdentitySurviveARealExport() throws Exception {
        byte[] bytes = exportFromTemporarySource();
        var preview = service.preview(bytes);
        assertThat(preview.counts().retiredIds()).isOne();
        assertThat(preview.counts().sessions()).isZero();
        service.confirm(bytes, preview.token());
        assertSameContents(bytes, service.export().content());
        assertThat(calendar.settings().catalogKnownFrom()).isNull();
    }

    @Test
    void restoresAllCollectionsPreservingUnicodeUnknownsCancellationAndOrder() throws Exception {
        byte[] sample = fixture();
        evidence.register(sample);
        var response = mvc.perform(post(RESTORE + "preview").contentType(APPLICATION_JSON).content(sample))
                .andExpect(status().isOk()).andExpect(jsonPath("$.counts.plannedRests").value(2))
                .andReturn().getResponse();
        var token = mapper.readTree(response.getContentAsByteArray()).get("token").asText();
        assertThat(catalog.list(null)).isEmpty();
        mvc.perform(post(RESTORE + "confirm").header("X-Restore-Token", token)
                        .contentType(APPLICATION_JSON).content(sample))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sessions").value(1));
        byte[] exported = mvc.perform(post(URL)).andExpect(status().isOk())
                .andExpect(header().exists("X-Backup-SHA256")).andExpect(header().string("Cache-Control","no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        assertSameContents(sample, exported);
        assertThat(evidence.verify(exported)).hasSize(64);
        var index = mvc.perform(get(URL + "/index")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions[0].activityNames[1]").value("Leer"))
                .andExpect(jsonPath("$.days[0].number").value(2))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(mapper.readTree(index).toString()).doesNotContain("privado", "notes", "journal", "meta", "retiredIds");
        mvc.perform(post(RESTORE + "preview").contentType(APPLICATION_JSON).content(sample))
                .andExpect(status().isConflict());
    }

    @Test
    void reproducesContractExample54WithIndependentTestEvidence() throws Exception {
        var sample = new org.springframework.core.io.ClassPathResource("contract/example-5-4.json");
        var doc = (ObjectNode) mapper.readTree(sample.getContentAsByteArray());
        // Render the synthetic example as the application would export it, including the derived start date.
        doc.put("producer", "mi-cultivo");
        ((ObjectNode) doc.at("/sessions/1")).put("date", "2001-03-04");
        for (var rest : doc.get("plannedRests")) {
            for (String field : java.util.List.of("plannedAt", "cancelledAt")) {
                if (rest.has(field)) ((ObjectNode) rest).put(field, java.time.Instant.parse(rest.get(field).asText()).toString());
            }
        }
        byte[] bytes = mapper.writeValueAsBytes(doc);
        evidence.register(bytes);
        service.confirm(bytes, service.preview(bytes).token());
        String path = "/api/v2/statistics/consistency?from=2001-03-01&through=2001-03-04";
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.streak").value(2))
                .andExpect(jsonPath("$.activeDays").value(2)).andExpect(jsonPath("$.days[1].cause").value("GLOBAL_PLAN"))
                .andExpect(jsonPath("$.days[2].cause").value("ALL_PLANNED"))
                .andExpect(jsonPath("$.days[2].planIds.length()").value(2));
        for (int i = 0; i < 2; i++) {
            mvc.perform(get(path).param("scope", "cultivation").param("cultivationId", doc.at("/cultivations/" + i + "/id").asText()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.streak").value(i == 0 ? 2 : 0))
                    .andExpect(jsonPath("$.days[3].planIds.length()").value(1))
                    .andExpect(jsonPath("$.days[3].state").value(i == 0 ? "active" : "plannedRest"));
        }
        assertThat(mapper.readTree(service.export().content()).get("plannedRests").size()).isEqualTo(6);
    }

    @Test
    void queriesRestoredEvidenceAndExportsOnlyTheSelectedSessionWithParents() throws Exception {
        byte[] sample = fixture();
        evidence.register(sample);
        service.confirm(sample, service.preview(sample).token());
        catalog.create(Cultivation.Profile.named("Excluded"));
        mvc.perform(get("/api/v2/statistics/consistency").param("from", "2001-01-02").param("through", "2001-01-03"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeDays").value(1))
                .andExpect(jsonPath("$.days[0].state").value("active"))
                .andExpect(jsonPath("$.days[0].planIds.length()").value(1))
                .andExpect(jsonPath("$.days[1].streak").value(0))
                .andExpect(jsonPath("$.completeCoverage").value(false));
        var result = mvc.perform(get("/api/exports").param("sessionId", "00000000-0000-4000-8000-000000000003"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(1))
                .andExpect(jsonPath("$.cultivations.length()").value(1)).andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.plannedRests.length()").value(0)).andExpect(jsonPath("$.calendar").doesNotExist())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(mapper.readTree(result).toString()).doesNotContain("Excluded", "retiredIds");
        mvc.perform(post("/api/imports/preview").contentType(APPLICATION_JSON).content(result))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.skipped").value(3));
        mvc.perform(get("/api/exports").param("from", "2001-01-02").param("through", "2001-01-02"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.plannedRests.length()").value(2))
                .andExpect(jsonPath("$.days.length()").value(1));
        mvc.perform(get("/api/exports")).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void malformedTrustedBackupCannotPassPreview() throws Exception {
        var root = (ObjectNode) mapper.readTree(fixture());
        for (String key : new String[]{"kind", "producer", "schemaVersion"}) {
            byte[] changed = mapper.writeValueAsBytes(root.deepCopy().put(key, "other"));
            reject(changed);
        }
        var overlap = root.deepCopy();
        ((ObjectNode) overlap.get("plannedRests").get(0)).remove("cancelledAt");
        reject(mapper.writeValueAsBytes(overlap));
        var collision = root.deepCopy();
        collision.withArray("retiredIds").add(root.get("sessions").get(0).get("id"));
        reject(mapper.writeValueAsBytes(collision));
        var retroactive = root.deepCopy();
        ((ObjectNode) retroactive.get("plannedRests").get(0)).put("targetDate", "2000-12-30");
        reject(mapper.writeValueAsBytes(retroactive));
        var badLink = root.deepCopy();
        ((ObjectNode) badLink.get("sessions").get(0)).put("dayId", UUID.randomUUID().toString());
        reject(mapper.writeValueAsBytes(badLink));
        assertThat(catalog.list(null)).isEmpty();
    }

    private void reject(byte[] content) {
        evidence.register(content);
        assertThatThrownBy(() -> service.preview(content)).isInstanceOf(DomainException.class);
    }

    private void assertSameContents(byte[] source, byte[] restored) throws Exception {
        ObjectNode before = (ObjectNode) mapper.readTree(source);
        ObjectNode after = (ObjectNode) mapper.readTree(restored);
        before.remove("generatedAt");
        after.remove("generatedAt");
        assertThat(after).isEqualTo(before);
    }

    private byte[] fixture() {
        return """
                {"schemaVersion":"1.0","producer":"mi-cultivo","kind":"backup","generatedAt":"2001-01-10T12:00:00Z",
                 "calendar":{"timeZone":"America/Argentina/Buenos_Aires","catalogKnownFrom":"2001-01-01"},
                 "cultivations":[{"id":"00000000-0000-4000-8000-000000000001","name":"Práctica","meta":{"source":"test"},
                 "activePeriods":[{"from":"2001-01-01","until":"2001-01-03"},{"from":"2001-01-08"}]}],
                 "days":[{"id":"00000000-0000-4000-8000-000000000002","meta":{"source":"test"},"number":2,
                 "cultivationId":"00000000-0000-4000-8000-000000000001","notes":""}],
                 "sessions":[{"id":"00000000-0000-4000-8000-000000000003","meta":{"source":"test","quality":{"/totalMinutes":"estimated"}},
                 "cultivationId":"00000000-0000-4000-8000-000000000001","dayId":"00000000-0000-4000-8000-000000000002",
                 "date":"2001-01-02","totalMinutes":12,"journal":{"reflection":"privado"},"status":"completed",
                 "activities":[{"name":"Escribir","attributes":{"nivel":1}},{"name":"Leer"}]}],
                 "entries":[{"id":"00000000-0000-4000-8000-000000000004","meta":{"source":"test"},"topic":"Idea","text":"privado"}],
                 "references":[{"id":"00000000-0000-4000-8000-000000000005","meta":{"source":"test"},"metric":"sessionCount","value":1}],
                 "plannedRests":[
                 {"id":"00000000-0000-4000-8000-000000000006","meta":{"source":"manual"},"scope":"global",
                 "timeZone":"America/Argentina/Buenos_Aires","targetDate":"2001-01-02","plannedAt":"2001-01-01T14:00:00Z",
                 "cancelledAt":"2001-01-01T14:30:00Z"},
                 {"id":"00000000-0000-4000-8000-000000000007","meta":{"source":"manual"},"scope":"global",
                 "timeZone":"America/Argentina/Buenos_Aires","targetDate":"2001-01-02","plannedAt":"2001-01-01T14:30:00Z"}],
                 "retiredIds":["00000000-0000-4000-8000-000000000008"]}
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
