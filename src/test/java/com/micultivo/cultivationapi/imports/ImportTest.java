package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ImportInput input = new ImportInput(json);

    private ObjectNode object(String text) throws IOException {
        return input.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsAmbiguousMalformedOrOversizedInput() throws Exception {
        assertThat(object("\uFEFF{\"notes\":\"á\"}").get("notes").asText()).isEqualTo("á");
        for (String invalid : new String[]{"[]", "{} {}", "{\"x\":{\"a\":1,\"a\":2}}",
                "{\"x\":" + "[".repeat(35) + "]".repeat(35) + "}"}) {
            assertThatThrownBy(() -> object(invalid)).isInstanceOf(DomainException.class);
        }
        byte[] malformed = {'{', '"', 'x', '"', ':', '"', (byte) 0xff, '"', '}'};
        assertThatThrownBy(() -> input.parse(new ByteArrayInputStream(malformed))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> input.parse(new ByteArrayInputStream(new byte[10 * 1024 * 1024 + 1])))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.status().value()).isEqualTo(413));
    }

    @Test
    void validatesTheOrdinaryEnvelopeAndRecordTypes() throws Exception {
        var schema = new ImportSchema(json);
        var doc = object("""
                {"schemaVersion":"1.0","kind":"incremental","producer":"test","sessions":[]}
                """);
        assertThatThrownBy(() -> schema.envelope(doc)).isInstanceOf(DomainException.class);
        var row = doc.withArray("sessions").addObject();
        schema.envelope(doc);
        row.put("id", "10000000-0000-4000-8000-000000000001")
                .put("cultivationId", "20000000-0000-4000-8000-000000000002").put("date", "2026-02-29");
        row.putObject("meta").put("source", "test");
        assertThat(schema.recordError("sessions", row, "/sessions/0")).isEqualTo("/sessions/0/date");
        row.put("date", "2024-02-29").put("totalMinutes", "5");
        assertThat(schema.recordError("sessions", row, "")).isEqualTo("/totalMinutes");
        row.put("totalMinutes", 5);
        assertThat(schema.recordError("sessions", row, "")).isNull();
        row.put("private/field~", "x");
        assertThat(schema.recordError("sessions", row, "")).isEqualTo("/private~1field~0");
        assertThatThrownBy(() -> schema.envelope(doc.deepCopy().put("kind", "backup"))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> schema.envelope(doc.deepCopy().put("schemaVersion", "1.1"))).isInstanceOf(DomainException.class);
        doc.putObject("calendar");
        assertThatThrownBy(() -> schema.envelope(doc)).isInstanceOf(DomainException.class);
    }

    @Test
    void replacesListsAndDropsOnlyObsoletePrecisionAndMinuteSources() throws Exception {
        var local = object("""
                {"notes":"  conservar  ","totalMinutes":30,"breakMinutes":4,"activities":[{"name":"A"},{"name":"B"}],
                 "meta":{"source":"manual","quality":{"/activities/0/name":"exact","/activities/1/name":"exact",
                         "/totalMinutes":"exact","/breakMinutes":"estimated"}},
                 "minuteSources":{"totalMinutes":"watch","breakMinutes":"journal"}}
                """);
        var correction = object("""
                {"activities":[{"name":"A"}],"totalMinutes":40,"meta":{"source":"manual"}}
                """);
        var result = ImportMerge.apply(local, correction);
        assertThat(result.get("notes").asText()).isEqualTo("  conservar  ");
        assertThat(result.get("activities").size()).isOne();
        assertThat(result.at("/meta/quality")).isEqualTo(object("{\"/breakMinutes\":\"estimated\"}"));
        assertThat(result.get("minuteSources")).isEqualTo(object("{\"breakMinutes\":\"journal\"}"));
        assertThat(local.get("activities").size()).isEqualTo(2);
        assertThat(ImportMerge.apply(result, correction)).isEqualTo(result);
        correction.putObject("minuteSources").put("totalMinutes", "new");
        ((ObjectNode) correction.get("meta")).putObject("quality").put("/totalMinutes", "exact");
        var reaffirmed = ImportMerge.apply(local, correction);
        assertThat(reaffirmed.at("/meta/quality/~1totalMinutes").asText()).isEqualTo("exact");
        assertThat(reaffirmed.at("/minuteSources/totalMinutes").asText()).isEqualTo("new");
    }

    @Test
    void suggestsSimilarNamesWithoutConflatingTheirIdsOrChangingTheText() throws Exception {
        var finder = new DuplicateFinder();
        var first = object("{\"id\":\"a\",\"name\":\"  Práctica  Diaria \"}");
        var second = object("{\"id\":\"b\",\"name\":\"PRACTICA diaria\"}");
        finder.add("cultivations", first);
        finder.add("cultivations", second);
        assertThat(finder.candidates("cultivations", second)).containsExactly("a");
        assertThat(first.get("name").asText()).isEqualTo("  Práctica  Diaria ");
    }
}
