package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

class DuplicateFinder {
    private final Map<List<String>, Set<String>> index = new HashMap<>();

    void add(String group, ObjectNode row) {
        for (var key : keys(group, row)) {
            index.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(row.get("id").asText());
        }
    }

    List<String> candidates(String group, ObjectNode row) {
        var matches = new LinkedHashSet<String>();
        for (var key : keys(group, row)) {
            for (String id : index.getOrDefault(key, Set.of())) {
                if (!id.equals(row.get("id").asText())) matches.add(id);
                if (matches.size() == 20) return List.copyOf(matches);
            }
        }
        return List.copyOf(matches);
    }

    private static String normal(JsonNode field) {
        return Normalizer.normalize(field.asText(""), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
    }

    private List<List<String>> keys(String group, ObjectNode row) {
        String owner = row.path("cultivationId").asText("");
        String date = row.path("date").asText("");
        var keys = new ArrayList<List<String>>();
        switch (group) {
            case "cultivations" -> keys.add(List.of(group, normal(row.path("name"))));
            case "days" -> {
                if (!date.isEmpty()) keys.add(List.of(group, owner, "date", date));
                if (row.has("number")) keys.add(List.of(group, owner, "number", row.get("number").asText()));
            }
            case "entries" -> keys.add(List.of(group, owner, date, normal(row.path("topic")), normal(row.path("text"))));
            case "references" -> keys.add(List.of(group, owner, row.path("from").asText(""),
                    row.path("through").asText(""), row.path("metric").asText(), row.path("value").asText()));
            case "sessions" -> {
                if (!date.isEmpty()) {
                    for (var activity : row.path("activities")) {
                        keys.add(List.of(group, owner, date, "activity", normal(activity.path("name"))));
                    }
                    if (row.has("startedAt")) keys.add(List.of(group, owner, date, "start", row.get("startedAt").asText()));
                    if (!row.has("activities")) {
                        keys.add(List.of(group, owner, date, "minutes", row.path("totalMinutes").asText(""),
                                row.path("effectiveMinutes").asText("")));
                    }
                } else if (row.has("dayId")) {
                    keys.add(List.of(group, owner, "day", row.get("dayId").asText()));
                }
                if (row.at("/meta/reference").isTextual()) {
                    keys.add(List.of(group, owner, "source", row.at("/meta/source").asText(),
                            row.at("/meta/reference").asText()));
                }
            }
            default -> { }
        }
        return keys;
    }
}
