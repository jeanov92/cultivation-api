package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import com.micultivo.cultivationapi.calendar.RestService;
import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.session.service.StructuredSessionService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest(properties = "cultivation.legacy-compatibility=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ImportIntegrationTest {
    private final MockMvc mvc;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final CatalogService catalog;
    private final PracticeCalendar calendar;
    private final RestService rests;
    private final StructuredSessionService sessions;

    @Autowired
    ImportIntegrationTest(MockMvc mvc, ObjectMapper json, JdbcTemplate jdbc, CatalogService catalog,
                          PracticeCalendar calendar, RestService rests, StructuredSessionService sessions) {
        this.mvc = mvc;
        this.json = json;
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.calendar = calendar;
        this.rests = rests;
        this.sessions = sessions;
    }

    private ObjectNode example(int number) throws Exception {
        try (var stream = new ClassPathResource("contract/example-5-" + number + ".json").getInputStream()) {
            return (ObjectNode) json.readTree(stream);
        }
    }

    private JsonNode send(String action, JsonNode body, int expected) throws Exception {
        var response = mvc.perform(post("/api/imports/" + action).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(body)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private ObjectNode review(ObjectNode document) throws Exception {
        var preview = send("preview", document, 200);
        var request = json.createObjectNode().put("previewHash", preview.required("previewHash").asText())
                .put("acceptWarnings", true);
        request.set("document", document);
        return request;
    }

    private int identities() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM record_identity", Integer.class);
    }

    @Test
    void importsContractExamplesInSequenceAndReplaysWithoutWrites() throws Exception {
        calendar.configure(new PracticeCalendar.Settings("America/Argentina/Buenos_Aires", null));
        var full = example(1);
        var preview = send("preview", full, 200);
        assertThat(preview.at("/totals/conflicts").asInt()).isEqualTo(2);
        assertThat(preview.at("/items/4/candidates/0")).isEqualTo(full.at("/sessions/1/id"));
        assertThat(preview.required("canConfirm").asBoolean()).isFalse();
        var request = review(full);
        var blocked = send("confirm", request, 422);
        assertThat(blocked.at("/totals/imported").asInt()).isZero();
        assertThat(blocked.at("/totals/notApplied").asInt()).isEqualTo(7);
        var choices = request.putObject("decisions");
        for (int index : List.of(0, 1)) choices.put(full.at("/sessions/" + index + "/id").asText(), "create");
        request.put("acceptWarnings", false);
        assertThat(send("confirm", request, 422).required("committed").asBoolean()).isFalse();
        var resolved = send("preview", request.put("acceptWarnings", true), 200);
        assertThat(resolved.required("canConfirm").asBoolean()).isTrue();
        assertThat(resolved.at("/impact/after/global/activeDays").asInt()).isOne();
        assertThat(identities()).isZero();
        assertThat(send("confirm", request, 200).at("/totals/imported").asInt()).isEqualTo(9);
        assertThat(send("confirm", review(example(2)), 200).at("/totals/imported").asInt()).isOne();
        var last = send("confirm", review(example(3)), 200);
        assertThat(last.at("/impact/after/global/sessions").asInt()).isEqualTo(6);
        assertThat(last.at("/impact/after/global/totalMinutes").asInt()).isEqualTo(120);
        assertThat(last.at("/impact/after/global/effectiveMinutes").asInt()).isEqualTo(82);
        assertThat(last.at("/impact/after/global/activeDays").asInt()).isEqualTo(2);
        assertThat(sessions.list().getFirst().details().activities()).hasSize(2);
        for (int i = 1; i <= 3; i++) {
            var replay = review(example(i));
            var doc = (ObjectNode) replay.get("document");
            doc.set("producer", doc.remove("producer"));
            var counts = send("confirm", replay, 200).path("totals");
            assertThat(counts.path("skipped").asInt()).isEqualTo(List.of(9, 1, 2).get(i - 1));
            assertThat(counts.path("updated").asInt()).isZero();
        }
        assertThat(identities()).isEqualTo(12);
    }

    @Test
    void protectsManualEditsDetectsStaleReviewsAndNeverResurrectsDeletedIds() throws Exception {
        var owner = catalog.create(Cultivation.Profile.named("Manual"));
        var doc = example(2);
        var row = (ObjectNode) doc.at("/sessions/0");
        String id = row.get("id").asText();
        row.put("cultivationId", owner.id().toString()).put("notes", "Primera nota");
        var first = review(doc);
        row.put("effectiveMinutes", 14);
        send("confirm", first, 409);
        row.put("effectiveMinutes", 12);
        send("confirm", first, 200);
        var outdated = review(doc);
        var session = sessions.get(UUID.fromString(id));
        var data = (ObjectNode) json.valueToTree(session.details());
        data.put("notes", "Nota manual");
        sessions.replace(session.id(), session.version(), json.treeToValue(data, session.details().getClass()));
        send("confirm", outdated, 409);
        var conflict = send("preview", doc, 200);
        assertThat(conflict.at("/items/0/local/notes").asText()).isEqualTo("Nota manual");
        var keep = review(doc);
        keep.putObject("decisions").put(id, "keepLocal");
        assertThat(send("confirm", keep, 200).at("/totals/skipped").asInt()).isOne();
        row.remove("notes");
        row.put("effectiveMinutes", 17);
        var correction = review(doc);
        correction.putObject("decisions").put(id, "acceptChanges");
        assertThat(send("confirm", correction, 200).at("/totals/updated").asInt()).isOne();
        var edited = sessions.get(session.id());
        assertThat(edited.details().notes()).isEqualTo("Nota manual");
        assertThat(edited.details().effectiveMinutes()).isEqualTo(17);
        assertThat(send("confirm", review(doc), 200).at("/totals/skipped").asInt()).isOne();
        sessions.delete(edited.id(), edited.version());
        assertThat(send("confirm", review(doc), 422).at("/items/0/code").asText()).isEqualTo("RETIRED_ID");
        assertThat(sessions.list()).isEmpty();
    }

    @Test
    void blocksRestCreationAndChangesEvenWhenOtherRowsAreValid() throws Exception {
        calendar.configure(new PracticeCalendar.Settings("UTC", null));
        var plan = rests.plan(LocalDate.of(2100, 1, 1), "global", null, "test-rest").plan();
        var doc = example(1);
        doc.put("kind", "incremental").retain("kind", "schemaVersion", "producer", "entries");
        var rest = (ObjectNode) json.valueToTree(plan);
        rest.remove(List.of("cancelledAt", "cultivationId"));
        doc.putArray("plannedRests").add(rest);
        assertThat(send("preview", doc, 200).at("/items/1/code").asText()).isEqualTo("UNCHANGED");
        rests.cancel(plan.id());
        assertThat(send("confirm", review(doc), 422).at("/items/1/code").asText()).isEqualTo("IMMUTABLE_REST");
        rest.put("id", UUID.randomUUID().toString());
        assertThat(send("preview", doc, 200).at("/items/1/code").asText()).isEqualTo("LOCAL_PLAN_REQUIRED");
        rest.put("targetDate", "2001-02-04").put("plannedAt", "2001-02-03T12:00:00Z");
        assertThat(send("confirm", review(doc), 422).at("/items/1/code").asText()).isEqualTo("RETROACTIVE_REST");
        assertThat(identities()).isOne();
    }

    @Test
    void rejectsInvalidPointersBrokenLinksDuplicateIdsAndInvalidDurations() throws Exception {
        var doc = example(1);
        ((ObjectNode) doc.at("/sessions/0/activities/0")).put("helpLevel", 5);
        ((ObjectNode) doc.at("/sessions/1")).set("dayId", doc.at("/days/1/id"));
        ((ObjectNode) doc.at("/sessions/2/meta/quality")).put("/missing", "exact");
        ((ObjectNode) doc.at("/entries/0")).put("id", doc.at("/references/0/id").asText().toUpperCase(java.util.Locale.ROOT));
        var report = send("confirm", review(doc), 422);
        assertThat(report.at("/totals/rejected").asInt()).isEqualTo(5);
        assertThat(report.at("/items/0/path").asText()).isEqualTo("/sessions/0/activities/0/helpLevel");
        assertThat(report.path("items").findValuesAsText("code"))
                .contains("DAY_MISMATCH", "INVALID_QUALITY", "DUPLICATE_ID");
        doc = example(1);
        ((ObjectNode) doc.at("/sessions/0")).put("breakMinutes", 31);
        assertThat(send("preview", doc, 200).path("items").findValuesAsText("code")).contains("INCONSISTENT_MINUTES");
        assertThat(identities()).isZero();
    }

    @Test
    void separatesInventoryFromCompletedPracticeAndUsesCalendarTime() throws Exception {
        calendar.configure(new PracticeCalendar.Settings("UTC", null));
        var doc = example(1);
        ((ObjectNode) doc.at("/sessions/2")).put("status", "planned").put("totalMinutes", 35);
        var rows = doc.withArray("sessions");
        rows.add(rows.get(2).<ObjectNode>deepCopy().put("id", UUID.randomUUID().toString())
                .put("status", "completed").put("date", "2100-12-01"));
        var request = review(doc);
        var choices = request.putObject("decisions");
        for (int i : List.of(0, 1)) choices.put(rows.get(i).get("id").asText(), "create");
        var result = send("preview", request, 200);
        var impact = result.at("/impact/after/global");
        assertThat(impact.path("sessions").asInt()).isEqualTo(4);
        assertThat(impact.path("completedThroughToday").asInt()).isEqualTo(2);
        assertThat(impact.path("totalMinutes").asInt()).isEqualTo(50);
        assertThat(impact.path("activeDays").asInt()).isEqualTo(2);
        assertThat(result.path("warnings").findValuesAsText("code")).contains("FUTURE_COMPLETED_SESSION");
        assertThat(identities()).isZero();
    }

    @Test
    void closedSelectionsRequireParentsAndNewPeriodsAreProtected() throws Exception {
        var owner = catalog.create(Cultivation.Profile.named("Other"));
        var doc = example(2);
        ((ObjectNode) doc.at("/sessions/0")).put("cultivationId", owner.id().toString());
        assertThat(send("preview", doc, 200).at("/items/0/code").asText()).isEqualTo("NEW");
        doc.put("kind", "selection");
        for (String field : List.of("cultivations", "days", "entries", "references")) doc.putArray(field);
        assertThat(send("preview", doc, 200).at("/items/0/code").asText()).isEqualTo("MISSING_PARENT");
        var parent = doc.withArray("cultivations").addObject().put("id", owner.id().toString()).put("name", "Other");
        parent.putObject("meta").put("source", "manual");
        parent.putArray("activePeriods").addObject().put("from", "2000-01-01");
        assertThat(send("confirm", review(doc), 422).at("/items/0/code").asText()).isEqualTo("PROTECTED_PERIODS");
        assertThat(catalog.find(owner.id()).activePeriods()).isEmpty();
        assertThat(sessions.list()).isEmpty();
    }

    @Test
    void rollsBackParentsAndIdentitiesOnLateDatabaseFailure() throws Exception {
        var doc = example(1);
        doc.putArray("sessions");
        var request = review(doc);
        jdbc.execute("ALTER TABLE journal_item ADD CONSTRAINT test_failure CHECK (item_kind <> 'reference')");
        var result = send("confirm", request, 500);
        assertThat(result.required("committed").asBoolean()).isFalse();
        assertThat(result.at("/totals/imported").asInt()).isZero();
        assertThat(result.at("/totals/notApplied").asInt()).isEqualTo(6);
        assertThat(result.at("/byCollection/cultivations/notApplied").asInt()).isEqualTo(2);
        assertThat(result.path("warnings").findValuesAsText("code")).contains("IMPORT_ROLLED_BACK");
        assertThat(result.toString()).doesNotContain("test_failure", "SQLException");
        assertThat(identities()).isZero();
        assertThat(catalog.list(null)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM journal_item", Integer.class)).isZero();
    }

    @Test
    void concurrentConfirmationsCommitExactlyOnce() throws Exception {
        var doc = example(1);
        doc.putArray("sessions");
        var request = json.writeValueAsBytes(review(doc));
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> confirm = () -> {
                gate.await();
                return mvc.perform(post("/api/imports/confirm").contentType(APPLICATION_JSON).content(request))
                        .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(confirm);
            var second = pool.submit(confirm);
            gate.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(identities()).isEqualTo(6);
    }
}
