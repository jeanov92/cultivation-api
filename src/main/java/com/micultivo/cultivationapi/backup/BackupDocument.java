package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record BackupDocument(String schemaVersion, String kind, String producer, Instant generatedAt,
                      PracticeCalendar.Settings calendar, List<ObjectNode> cultivations,
                      List<ObjectNode> days, List<ObjectNode> sessions, List<ObjectNode> entries,
                      List<ObjectNode> references, List<ObjectNode> plannedRests, List<UUID> retiredIds) {
    static final String PRODUCER = "mi-cultivo";

    BackupDocument ordered() {
        return new BackupDocument(schemaVersion, kind, producer, generatedAt, calendar, sorted(cultivations),
                sorted(days), sorted(sessions), sorted(entries), sorted(references), sorted(plannedRests),
                retiredIds.stream().sorted(Comparator.comparing(UUID::toString)).toList());
    }

    private static List<ObjectNode> sorted(List<ObjectNode> values) {
        return values.stream().sorted(Comparator.comparing(n -> n.required("id").asText())).toList();
    }

    public record Counts(int cultivations, int days, int sessions, int entries, int references, int plannedRests,
                  int retiredIds) {}

    Counts counts() {
        return new Counts(cultivations.size(), days.size(), sessions.size(), entries.size(),
                references.size(), plannedRests.size(), retiredIds.size());
    }
}
