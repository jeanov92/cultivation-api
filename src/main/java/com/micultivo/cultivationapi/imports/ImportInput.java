package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
class ImportInput {
    private static final int LIMIT = 10 * 1024 * 1024;
    private final ObjectMapper json;

    ImportInput(ObjectMapper mapper) {
        json = mapper.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        json.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).build());
    }

    record Request(ObjectNode document, String previewHash, Map<String, String> decisions, boolean acceptWarnings) {}

    ObjectNode parse(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(LIMIT + 1);
        if (bytes.length > LIMIT) throw new DomainException(HttpStatus.PAYLOAD_TOO_LARGE,
                "IMPORT_TOO_LARGE", "Maximum request size is 10 MiB.");
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\uFEFF")) text = text.substring(1);
            if (json.readTree(text) instanceof ObjectNode root) return root;
        } catch (IOException e) {
            throw ImportSchema.bad("Invalid UTF-8, duplicate keys, excessive nesting or malformed JSON.");
        }
        throw ImportSchema.bad("Expected a JSON object.");
    }

    Request request(InputStream input, boolean confirm) throws IOException {
        var body = parse(input);
        if (!confirm && !body.has("document")) return new Request(body, null, Map.of(), false);
        body.fieldNames().forEachRemaining(key -> {
            if (!Set.of("document", "previewHash", "decisions", "acceptWarnings").contains(key)) {
                throw ImportSchema.bad("Unknown request option.");
            }
        });
        if (!(body.get("document") instanceof ObjectNode doc)
                || confirm && !body.path("previewHash").isTextual()
                || body.has("decisions") && !body.get("decisions").isObject()
                || body.has("acceptWarnings") && !body.get("acceptWarnings").isBoolean()) {
            throw ImportSchema.bad("Invalid import request.");
        }
        Map<String, String> decisions = new HashMap<>();
        body.path("decisions").fields().forEachRemaining(field -> {
            String key = field.getKey();
            String decision = field.getValue().asText();
            if (!Set.of("skip", "acceptChanges", "keepLocal", "create").contains(decision)
                    || decisions.putIfAbsent(key.toLowerCase(java.util.Locale.ROOT), decision) != null) {
                throw ImportSchema.bad("Invalid or repeated decision.");
            }
        });
        return new Request(doc, body.path("previewHash").textValue(), decisions, body.path("acceptWarnings").asBoolean());
    }
}
