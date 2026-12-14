package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;

final class ImportMerge {
    private ImportMerge() {}

    static ObjectNode apply(ObjectNode local, ObjectNode incoming) {
        if (local == null) return incoming.deepCopy();
        ObjectNode result = local.deepCopy();
        var changedLists = new ArrayList<String>();
        combine(result, incoming, "", changedLists);
        if (result.at("/meta/quality") instanceof ObjectNode quality) {
            var keys = new ArrayList<String>();
            quality.fieldNames().forEachRemaining(keys::add);
            for (String key : keys) {
                if (incoming.at("/meta/quality").has(key)) continue;
                if (!local.at(key).equals(result.at(key)) || changedLists.stream().anyMatch(key::startsWith)) {
                    quality.remove(key);
                }
            }
            if (quality.isEmpty() && !local.at("/meta/quality").isEmpty()) {
                ((ObjectNode) result.get("meta")).remove("quality");
            }
        }
        if (result.get("minuteSources") instanceof ObjectNode sources) {
            for (String key : List.of("totalMinutes", "breakMinutes", "effectiveMinutes")) {
                if (!local.path(key).equals(result.path(key)) && !incoming.path("minuteSources").has(key)) {
                    sources.remove(key);
                }
            }
            if (sources.isEmpty()) result.remove("minuteSources");
        }
        return result;
    }

    private static void combine(ObjectNode target, ObjectNode source, String path, List<String> changed) {
        source.fields().forEachRemaining(field -> {
            String key = field.getKey();
            String child = path + "/" + key;
            JsonNode value = field.getValue();
            if (value instanceof ObjectNode nested && target.get(key) instanceof ObjectNode existing) {
                combine(existing, nested, child, changed);
            } else {
                if (value.isArray() && !value.equals(target.get(key))) changed.add(child + "/");
                target.set(key, value.deepCopy());
            }
        });
    }
}
