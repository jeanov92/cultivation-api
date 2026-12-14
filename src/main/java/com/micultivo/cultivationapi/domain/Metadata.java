package com.micultivo.cultivationapi.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Metadata(@NotBlank String source, String reference, Map<String, String> quality) {
    public Metadata {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("A source is required");
        }
        quality = quality == null ? null : Map.copyOf(quality);
    }

    public static Metadata manual() {
        return new Metadata("manual", null, null);
    }
}
