package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.micultivo.cultivationapi.domain.DomainException;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Applies the fixed 1.0 record definitions, never a schema or URL supplied by the caller. */
@Component
class ImportSchema {
    static final List<String> COLLECTIONS = List.of("cultivations", "days", "sessions", "entries",
            "references", "plannedRests");
    private final JsonNode schema;

    ImportSchema(ObjectMapper mapper) throws IOException {
        try (var input = new ClassPathResource("contract/mi-cultivo-1.0.schema.json").getInputStream()) {
            schema = mapper.readTree(input);
        }
    }

    static DomainException bad(String message) {
        return new DomainException(HttpStatus.BAD_REQUEST, "INVALID_IMPORT", message);
    }

    void envelope(ObjectNode document) {
        if (!"1.0".equals(document.path("schemaVersion").textValue())) throw bad("Unsupported schemaVersion.");
        String kind = document.path("kind").asText();
        if (!List.of("full", "selection", "incremental").contains(kind)) {
            throw bad("Expected full, selection or incremental. Restore backups separately.");
        }
        for (String name : List.of("producer", "generatedAt")) {
            if (name.equals("generatedAt") && !document.has(name)) continue;
            if (error(document.path(name), schema.path("properties").get(name), "/" + name) != null) {
                throw bad("Invalid /" + name);
            }
        }
        document.fieldNames().forEachRemaining(key -> {
            if (!schema.path("properties").has(key) || key.equals("calendar") || key.equals("retiredIds")) {
                throw bad("Unknown or protected document property.");
            }
        });
        int count = 0;
        for (String key : COLLECTIONS) {
            if (!document.has(key) && (kind.equals("incremental") || key.equals("plannedRests"))) continue;
            if (!document.path(key).isArray()) throw bad("Expected array /" + key);
            count += document.get(key).size();
        }
        if (kind.equals("incremental") && count == 0) throw bad("An incremental import needs records.");
        if (count > 5000) throw new DomainException(HttpStatus.PAYLOAD_TOO_LARGE,
                "IMPORT_TOO_LARGE", "Split the import into batches of up to 5000 records.");
    }

    String recordError(String collection, JsonNode value, String path) {
        return error(value, schema.path("properties").get(collection).get("items"), path);
    }

    // Return the first precise JSON Pointer per record. Root collection rules are checked separately.
    private String error(JsonNode value, JsonNode rule, String path) {
        if (rule.has("$ref")) return error(value, schema.at(rule.get("$ref").asText().substring(1)), path);
        if (rule.has("const") && !rule.get("const").equals(value)) return path;
        if (rule.has("enum") && !java.util.stream.StreamSupport.stream(rule.get("enum").spliterator(), false).anyMatch(value::equals)) return path;
        if (rule.has("type")) {
            boolean valid = switch (rule.get("type").asText()) {
                case "string" -> value.isTextual() && stringMatches(value.asText(), rule);
                case "integer" -> value.isIntegralNumber()
                        && (!rule.has("minimum") || value.bigIntegerValue().compareTo(rule.get("minimum").bigIntegerValue()) >= 0)
                        && (!rule.has("maximum") || value.bigIntegerValue().compareTo(rule.get("maximum").bigIntegerValue()) <= 0);
                case "number" -> value.isNumber() && Double.isFinite(value.asDouble());
                case "boolean" -> value.isBoolean();
                case "array" -> value.isArray() && value.size() >= rule.path("minItems").asInt();
                case "object" -> value.isObject() && value.size() >= rule.path("minProperties").asInt();
                default -> false;
            };
            if (!valid) return path;
        }
        if (value.isObject()) {
            for (var field : rule.path("required")) {
                if (!value.has(field.asText())) return path + "/" + field.asText();
            }
            var names = value.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                String child = path + "/" + name.replace("~", "~0").replace("/", "~1");
                if (rule.has("propertyNames") && error(TextNode.valueOf(name), rule.get("propertyNames"), child) != null) {
                    return child;
                }
                var spec = rule.path("properties").get(name);
                if (spec == null) spec = rule.get("additionalProperties");
                if (spec == null) continue;
                if (spec.isBoolean() && !spec.asBoolean()) return child;
                String failure = error(value.get(name), spec, child);
                if (failure != null) return failure;
            }
        }
        if (value.isArray() && rule.has("items")) {
            for (int i = 0; i < value.size(); i++) {
                String failure = error(value.get(i), rule.get("items"), path + "/" + i);
                if (failure != null) return failure;
            }
        }
        if (rule.has("pattern") && !rule.has("type") && !stringMatches(value.asText(), rule)) return path;
        if (rule.has("not") && error(value, rule.get("not"), path) == null) return path;
        if (rule.has("if")) {
            String branch = error(value, rule.get("if"), path) == null ? "then" : "else";
            if (rule.has(branch)) return error(value, rule.get(branch), path);
        }
        if (rule.has("anyOf")) {
            for (var option : rule.get("anyOf")) if (error(value, option, path) == null) return null;
            return path;
        }
        return null;
    }

    private boolean stringMatches(String text, JsonNode rule) {
        if (rule.has("maxLength") && text.length() > rule.get("maxLength").asInt()) return false;
        if (rule.has("pattern")) {
            String pattern = rule.get("pattern").asText();
            if ("\\S".equals(pattern)) return !text.isBlank();
            if (text.length() > 1024 || !Pattern.compile(pattern).matcher(text).find()) return false;
        }
        try {
            switch (rule.path("format").asText()) {
                case "date" -> LocalDate.parse(text);
                case "date-time" -> {
                    if (!text.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(?:\\.\\d+)?(?:Z|[+-]\\d\\d:\\d\\d)")) return false;
                    OffsetDateTime.parse(text);
                }
                case "uuid" -> { return text.length() == 36; }
                default -> { }
            }
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }
}
