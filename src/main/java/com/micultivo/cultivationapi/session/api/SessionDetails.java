package com.micultivo.cultivationapi.session.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.session.persistence.SessionActivity;
import com.micultivo.cultivationapi.session.persistence.SessionTime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionDetails(@NotNull UUID cultivationId, UUID dayId, String status, LocalDate date,
                             String startedAt, String endedAt, String timeZone,
                             Integer totalMinutes, Integer breakMinutes, Integer effectiveMinutes,
                             Map<String, String> minuteSources,
                             @Size(min = 1) List<@Valid @NotNull SessionActivity> activities,
                             Map<String, String> journal, String notes, @Valid Metadata meta) {
    public SessionTime time() {
        if (minuteSources != null) {
            minuteSources.forEach((key, value) -> {
                Integer minutes = switch (key) {
                    case "totalMinutes" -> totalMinutes;
                    case "breakMinutes" -> breakMinutes;
                    case "effectiveMinutes" -> effectiveMinutes;
                    default -> null;
                };
                if (minutes == null || value == null || value.isBlank()) {
                    throw new DomainException("INVALID_SOURCE", "Each minute source needs a declared value.");
                }
            });
        }
        return new SessionTime(totalMinutes, breakMinutes, effectiveMinutes, startedAt, endedAt, timeZone);
    }
}
