package com.micultivo.cultivationapi.calendar;

import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import jakarta.validation.constraints.NotBlank;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PracticeCalendar {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final RecordIdentities identities;

    public PracticeCalendar(JdbcTemplate jdbc, Clock clock, RecordIdentities identities) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.identities = identities;
    }

    public record Settings(@NotBlank String timeZone, LocalDate catalogKnownFrom) {}

    @Transactional
    public Settings configure(Settings settings) {
        identities.lockForRestore();
        if (!ZoneId.getAvailableZoneIds().contains(settings.timeZone())) {
            throw new DomainException("UNKNOWN_ZONE", "Choose an IANA time zone.");
        }
        ZoneId zone = ZoneId.of(settings.timeZone());
        LocalDate start = settings.catalogKnownFrom();
        if (start != null && start.isAfter(LocalDate.now(clock.withZone(zone)))) {
            throw new DomainException("INVALID_COVERAGE", "Catalog coverage cannot start in the future.");
        }
        var current = read(true);
        if (current == null) {
            jdbc.update("INSERT INTO cultivation_calendar (singleton,time_zone,catalog_known_from) VALUES (1,?,?)",
                    settings.timeZone(), start);
        } else if (!settings.timeZone().equals(current.timeZone())) {
            throw DomainException.conflict("The calendar time zone is fixed.");
        } else if (start != null && !start.equals(current.catalogKnownFrom())) {
            if (current.catalogKnownFrom() != null) throw DomainException.conflict("Coverage already established.");
            jdbc.update("UPDATE cultivation_calendar SET catalog_known_from=? WHERE singleton=1", start);
        }
        return read(false);
    }

    public Settings settings() {
        Settings result = read(false);
        if (result == null) throw DomainException.missing("Calendar");
        return result;
    }

    public Settings settingsIfConfigured() {
        return read(false);
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZoneId.of(settings().timeZone())));
    }

    // Serialize changes to periods and plans on the single user's calendar row.
    public ZoneId lockZone() {
        identities.lockForRestore();
        Settings settings = read(true);
        if (settings == null) throw DomainException.conflict("Configure the calendar before planning.");
        return ZoneId.of(settings.timeZone());
    }

    private Settings read(boolean lock) {
        return jdbc.query("SELECT time_zone,catalog_known_from FROM cultivation_calendar WHERE singleton=1"
                        + (lock ? " FOR UPDATE" : ""),
                (rs, n) -> new Settings(rs.getString(1), rs.getObject(2, LocalDate.class)))
                .stream().findFirst().orElse(null);
    }
}
