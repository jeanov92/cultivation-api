package com.micultivo.cultivationapi.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.micultivo.cultivationapi.calendar.RestService;
import java.time.LocalDate;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "cultivation.legacy-compatibility=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StructuredApiIntegrationTest {
    private static final String CATALOG = "/api/v2/cultivations";
    private static final String SESSIONS = "/api/v2/sessions";
    private static final String PLANS = "/api/v2/planned-rests";
    private final MockMvc mvc;
    private final ObjectMapper json;
    private final RestService rests;

    @Autowired
    StructuredApiIntegrationTest(MockMvc mvc, ObjectMapper json, RestService rests) {
        this.mvc = mvc;
        this.json = json;
        this.rests = rests;
    }

    private JsonNode send(MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        var result = mvc.perform(request.contentType(APPLICATION_JSON).content(body))
                .andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private String createCultivation(String name) throws Exception {
        return send(post(CATALOG), "{\"name\":\"" + name + "\"}", 201).get("id").asText();
    }

    private void configure() throws Exception {
        send(put("/api/v2/calendar"), "{\"timeZone\":\"America/Argentina/Buenos_Aires\"}", 200);
    }

    @Test
    void importBlocksSessionsTheLegacyListCannotRepresent() throws Exception {
        var document = new org.springframework.core.io.ClassPathResource("contract/example-5-1.json");
        mvc.perform(post("/api/imports/preview").contentType(APPLICATION_JSON).content(document.getContentAsByteArray()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canConfirm").value(false))
                .andExpect(jsonPath("$.items[6].code").value("LEGACY_UI_INCOMPATIBLE"));
    }

    @Test
    void catalogueKeepsClosedPeriodsAndRejectsOverlap() throws Exception {
        configure();
        String id = createCultivation("Test");
        String path = CATALOG + "/" + id;
        send(patch(path), "{\"goals\":[\"Read\"]}", 200);
        mvc.perform(get(path)).andExpect(jsonPath("$.goals[0]").value("Read"))
                .andExpect(jsonPath("$.name").value("Test"));
        send(post(path + "/activate"), "{\"date\":\"2000-01-01\"}", 422);
        send(post(path + "/activate"), "{\"date\":\"2090-01-01\"}", 200);
        send(post(path + "/activate"), "{\"date\":\"2090-01-02\"}", 409);
        send(post(path + "/pause"), "{\"date\":\"2090-01-02\"}", 200);
        send(post(path + "/activate"), "{\"date\":\"2090-02-01\"}", 200);
        mvc.perform(get(path)).andExpect(jsonPath("$.activePeriods.length()").value(2));
        assertThat(send(get(CATALOG).param("activeOn", "2090-01-01"), "", 200).toString()).contains(id);
        assertThat(send(get(CATALOG).param("activeOn", "2090-01-02"), "", 200).toString()).doesNotContain(id);
    }

    @Test
    void orderedActivitiesWithVersionedChangesAndRepeatedSession() throws Exception {
        String id = createCultivation("Study");
        String day = send(post("/api/v2/days"), "{\"cultivationId\":\"" + id + "\",\"number\":4}", 201)
                .get("id").asText();
        String body = """
                {"cultivationId":"%s","dayId":"%s","status":"completed",
                 "startedAt":"2026-01-01T23:55-03:00","endedAt":"2026-01-02T00:25-03:00",
                 "totalMinutes":30,"breakMinutes":5,"minuteSources":{"totalMinutes":"timer"},
                 "meta":{"source":"test","quality":{"/totalMinutes":"exact","/breakMinutes":"estimated"}},
                 "journal":{"learning":"Test"},"activities":[{"name":"Read"},
                 {"name":"Code","helpLevel":0,"tools":["Editor"],"attributes":{"level":1}}]}
                """.formatted(id, day);
        send(post(SESSIONS), body.replace(id, createCultivation("Other")), 422);
        send(post(SESSIONS), body.replace("\"helpLevel\":0", "\"helpLevel\":5"), 400);
        send(post(SESSIONS), body.replace("/breakMinutes", "/effectiveMinutes"), 422);
        send(post(SESSIONS), body.replace("\"breakMinutes\":5", "\"breakMinutes\":31"), 422);
        var first = send(post(SESSIONS), body, 201);
        String path = SESSIONS + "/" + first.get("id").asText();
        assertThat(send(post(SESSIONS), body, 201).get("id")).isNotEqualTo(first.get("id"));
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-01-01"))
                .andExpect(jsonPath("$.resolvedEffectiveMinutes").value(25))
                .andExpect(jsonPath("$.effectiveMinutes").doesNotExist())
                .andExpect(jsonPath("$.effectiveOrigin").value("calculated"))
                .andExpect(jsonPath("$.effectiveQuality").value("estimated"))
                .andExpect(jsonPath("$.activities[1].attributes.level").value(1))
                .andExpect(jsonPath("$.activities[0].name").value("Read"));
        var edited = send(put(path).param("version", "0"), body.replace("Read", "Review"), 200);
        assertThat(edited.get("version").asInt()).isEqualTo(1);
        send(put(path).param("version", "0"), body, 409);
        mvc.perform(delete(path).param("version", "1")).andExpect(status().isNoContent());
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get(CATALOG + "/" + id)).andExpect(status().isOk());
    }

    @Test
    void incompatibleSessionCannotBreakLegacyList() throws Exception {
        String body = "{\"cultivationId\":\"" + createCultivation("Incomplete") + "\",\"notes\":\"Note\"}";
        send(post(SESSIONS), body, 409);
        mvc.perform(get("/api/sessions")).andExpect(status().isOk());
    }

    @Test
    void serverControlsPlanningAndRetainsCancelledPlansAcrossRetries() throws Exception {
        configure();
        String body = "{\"scope\":\"global\",\"targetDate\":\"2090-01-03\"}";
        send(post(PLANS).header("Idempotency-Key", "late"), body.replace("2090", "2000"), 422);
        send(post(PLANS).header("Idempotency-Key", "fake"),
                body.replace("}", ",\"plannedAt\":\"2000-01-01T00:00:00Z\"}"), 400);
        var created = send(post(PLANS).header("Idempotency-Key", "A"), body, 201);
        send(post(PLANS).header("Idempotency-Key", "A"), body.replace("2090", "2091"), 409);
        send(post(PLANS).header("Idempotency-Key", "B"), body, 409);
        String cancel = PLANS + "/" + created.get("id").asText() + "/cancel";
        send(post(cancel), "{\"cancelledAt\":\"2000-01-01T00:00:00Z\"}", 422);
        var cancelled = send(post(cancel), "", 200);
        assertThat(cancelled.get("plannedAt")).isEqualTo(created.get("plannedAt"));
        assertThat(cancelled.get("cancelledAt").isTextual()).isTrue();
        assertThat(send(post(cancel), "", 200)).isEqualTo(cancelled);
        assertThat(send(post(PLANS).header("Idempotency-Key", "A"), body, 200)).isEqualTo(cancelled);
        var next = send(post(PLANS).header("Idempotency-Key", "B"), body, 201);
        assertThat(next.get("id")).isNotEqualTo(created.get("id"));
        String id = createCultivation("Practice");
        String individual = body.replace("\"global\"", "\"cultivation\",\"cultivationId\":\"" + id + "\"");
        send(post(PLANS).header("Idempotency-Key", "C"), individual, 422);
        send(post(CATALOG + "/" + id + "/activate"), "{\"date\":\"2090-01-03\"}", 200);
        send(post(PLANS).header("Idempotency-Key", "C"), individual, 201);
        send(post(SESSIONS), """
                {"cultivationId":"%s","date":"2090-01-03","totalMinutes":5,
                 "status":"completed","activities":[{"name":"Practice"}]}
                """.formatted(id), 201);
        mvc.perform(get(PLANS).param("scope", "cultivation").param("cultivationId", id))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(PLANS).param("scope", "global").param("through", "2090-01-03"))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void concurrentRequestsProduceOnePlanAndOneReplay() throws Exception {
        configure();
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Callable<RestService.Result> request = () -> {
                barrier.await();
                return rests.plan(LocalDate.of(2091, 1, 1), "global", null, "concurrent");
            };
            var first = executor.submit(request);
            var second = executor.submit(request);
            assertThat(first.get().plan()).isEqualTo(second.get().plan());
            assertThat(first.get().created()).isNotEqualTo(second.get().created());
        }
    }
}
