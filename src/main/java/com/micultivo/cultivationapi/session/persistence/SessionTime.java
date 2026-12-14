package com.micultivo.cultivationapi.session.persistence;

import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import jakarta.persistence.Embeddable;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalQueries;
import java.util.regex.Pattern;

@Embeddable
public record SessionTime(Integer totalMinutes, Integer breakMinutes, Integer effectiveMinutes,
                          String startedAt, String endedAt, String timeZone) {
    private static final Pattern MOMENT = Pattern.compile(
            "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}(:[0-9]{2})?(Z|[+-][0-9]{2}:[0-9]{2})?");

    public SessionTime {
        if (totalMinutes != null && totalMinutes <= 0 || breakMinutes != null && breakMinutes < 0
                || effectiveMinutes != null && effectiveMinutes < 0) {
            throw new DomainException("INVALID_MINUTES", "Invalid duration.");
        }
        if (totalMinutes != null && (breakMinutes != null && breakMinutes > totalMinutes
                || effectiveMinutes != null && effectiveMinutes > totalMinutes
                || breakMinutes != null && effectiveMinutes != null && totalMinutes - breakMinutes != effectiveMinutes)) {
            throw new DomainException("INCONSISTENT_MINUTES", "Check total, break and effective minutes.");
        }
    }

    public Integer resolvedEffectiveMinutes() {
        if (effectiveMinutes != null) return effectiveMinutes;
        if (totalMinutes == null || breakMinutes == null) return null;
        return totalMinutes - breakMinutes;
    }

    public String effectiveOrigin() {
        if (effectiveMinutes != null) return "reported";
        return resolvedEffectiveMinutes() == null ? "unknown" : "calculated";
    }

    public String effectiveQuality(Metadata meta) {
        var quality = meta.quality();
        if (quality == null || resolvedEffectiveMinutes() == null) return null;
        if (effectiveMinutes != null) return quality.get("/effectiveMinutes");
        String total = quality.get("/totalMinutes");
        String pause = quality.get("/breakMinutes");
        if (total == null || pause == null) return null;
        if ("inferred".equals(total) || "inferred".equals(pause)) return "inferred";
        if ("estimated".equals(total) || "estimated".equals(pause)) return "estimated";
        return "exact";
    }

    public String intervalWarning(Metadata meta) {
        if (startedAt == null || endedAt == null) return null;
        ZoneId zone = timeZone == null ? null : ZoneId.of(timeZone);
        Instant start = instant(startedAt, zone);
        Instant end = instant(endedAt, zone);
        if (start == null || end == null) return "UNVERIFIABLE_INTERVAL";
        if (totalMinutes == null || Duration.between(start, end).equals(Duration.ofMinutes(totalMinutes))) return null;
        var quality = meta.quality();
        if (quality != null && "exact".equals(quality.get("/startedAt"))
                && "exact".equals(quality.get("/endedAt")) && "exact".equals(quality.get("/totalMinutes"))) {
            throw new DomainException("INVALID_DURATION", "Exact timestamps contradict the exact total.");
        }
        return "INTERVAL_MISMATCH";
    }

    public LocalDate validate(LocalDate date) {
        try {
            if (timeZone != null && !ZoneId.getAvailableZoneIds().contains(timeZone)) {
                throw new DateTimeException("Unknown region");
            }
            ZoneId zone = timeZone == null ? null : ZoneId.of(timeZone);
            Instant start = instant(startedAt, zone);
            Instant end = instant(endedAt, zone);
            if (start != null && end != null && !end.isAfter(start)) {
                throw new DomainException("INVALID_INTERVAL", "The end must follow the start.");
            }
            if (startedAt == null) return date;
            LocalDate startDate = LocalDate.parse(startedAt.substring(0, 10));
            if (date != null && !date.equals(startDate)) {
                throw new DomainException("INVALID_DATE", "The session date must match the local start date.");
            }
            return startDate;
        } catch (DateTimeException e) {
            throw new DomainException("INVALID_TIME", "Invalid time, offset or zone.");
        }
    }

    public static Instant startInstant(String startedAt, String timeZone) {
        return instant(startedAt, timeZone == null ? null : ZoneId.of(timeZone));
    }

    private static Instant instant(String value, ZoneId zone) {
        if (value == null) return null;
        if (!MOMENT.matcher(value).matches()) throw new DateTimeException("Invalid timestamp");
        var parsed = DateTimeFormatter.ISO_DATE_TIME.parse(value);
        var local = LocalDateTime.from(parsed);
        ZoneOffset offset = parsed.query(TemporalQueries.offset());
        if (zone != null) {
            var offsets = zone.getRules().getValidOffsets(local);
            if (offsets.isEmpty() || offset != null && !offsets.contains(offset)) {
                throw new DateTimeException("Inconsistent offset");
            }
            if (offset == null && offsets.size() == 1) offset = offsets.getFirst();
        }
        return offset == null ? null : local.toInstant(offset);
    }
}
