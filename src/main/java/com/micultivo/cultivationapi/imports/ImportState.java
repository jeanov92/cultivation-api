package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.backup.BackupDocument;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class ImportState {
    final Map<String, Map<String, ObjectNode>> rows = new LinkedHashMap<>();
    final Map<String, String> kinds = new HashMap<>();
    final ZoneId zone;
    final LocalDate today;
    final LocalDate knownFrom;

    ImportState(BackupDocument document, Clock clock) {
        zone = document.calendar() == null ? null : ZoneId.of(document.calendar().timeZone());
        today = zone == null ? null : LocalDate.now(clock.withZone(zone));
        knownFrom = zone == null ? null : document.calendar().catalogKnownFrom();
        add("cultivations", document.cultivations());
        add("days", document.days());
        add("sessions", document.sessions());
        add("entries", document.entries());
        add("references", document.references());
        add("plannedRests", document.plannedRests());
        document.retiredIds().forEach(id -> kinds.put(id.toString(), "retired"));
    }

    private void add(String kind, List<ObjectNode> values) {
        Map<String, ObjectNode> group = new LinkedHashMap<>();
        for (var value : values) {
            String id = value.required("id").asText();
            group.put(id, value);
            kinds.put(id, kind);
        }
        rows.put(kind, group);
    }

    Map<String, ObjectNode> group(String kind) {
        return rows.get(kind);
    }
}
