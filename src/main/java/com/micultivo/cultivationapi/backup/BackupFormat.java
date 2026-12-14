package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BackupFormat {
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private final ObjectMapper json;

    BackupFormat(ObjectMapper mapper) {
        json = mapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        json.getFactory().setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).build());
    }

    public ObjectNode object(Object value) {
        return json.valueToTree(value);
    }

    public <T> T readFields(ObjectNode node, Class<T> type, String... excluded) {
        ObjectNode fields = node.deepCopy().without(List.of(excluded));
        T value = json.convertValue(fields, type);
        require(fields.equals(object(value)));
        return value;
    }

    ObjectNode storedItem(String content) {
        try {
            return json.readValue(content, ObjectNode.class);
        } catch (IOException e) {
            throw invalid();
        }
    }

    byte[] encode(Object source) {
        try {
            byte[] bytes = json.writeValueAsBytes(source);
            checkSize(bytes);
            return bytes;
        } catch (IOException e) {
            throw invalid();
        }
    }

    BackupDocument decode(byte[] bytes) {
        checkSize(bytes);
        try {
            JsonNode root = json.readTree(bytes);
            BackupDocument doc = json.treeToValue(root, BackupDocument.class);
            require(doc != null && root.equals(object(doc)));
            return doc;
        } catch (IOException | IllegalArgumentException e) {
            throw invalid();
        }
    }

    static void checkSize(byte[] bytes) {
        if (bytes.length > MAX_BYTES) {
            throw new DomainException(HttpStatus.PAYLOAD_TOO_LARGE, "BACKUP_TOO_LARGE", "Maximum backup size is 10 MiB.");
        }
    }

    static void require(boolean condition) {
        if (!condition) throw invalid();
    }

    static DomainException invalid() {
        return new DomainException("INVALID_BACKUP", "The backup is incomplete or violates the 1.0 contract.");
    }
}
