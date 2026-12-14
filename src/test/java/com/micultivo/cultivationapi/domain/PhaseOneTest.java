package com.micultivo.cultivationapi.domain;

import com.micultivo.cultivationapi.calendar.PlannedRest;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.session.persistence.SessionTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhaseOneTest {
    @Test
    void unknownBreakIsNotZero() {
        assertThat(new SessionTime(30, null, null, null, null, null).resolvedEffectiveMinutes()).isNull();
        assertThat(new SessionTime(30, 0, null, null, null, null).resolvedEffectiveMinutes()).isEqualTo(30);
        assertThat(new SessionTime(30, 5, null, null, null, null).resolvedEffectiveMinutes()).isEqualTo(25);
        assertThatThrownBy(() -> new SessionTime(30, 5, 28, null, null, null))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void localMidnightClosesNewPlansAndCancellationsButNotRetries() {
        ZoneId zone = ZoneId.of("America/Argentina/Buenos_Aires");
        LocalDate date = LocalDate.of(2026, 12, 12);
        Instant last = Instant.parse("2026-12-13T02:59:59Z");
        Instant midnight = last.plusSeconds(1);
        var rest = new PlannedRest(UUID.randomUUID(), date, null, last, zone, "request");
        assertThatThrownBy(() -> rest.cancel(midnight)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new PlannedRest(UUID.randomUUID(), date, null, midnight, zone, "late"))
                .isInstanceOf(DomainException.class);
        rest.cancel(last);
        rest.cancel(midnight);
        assertThat(rest.view().cancelledAt()).isEqualTo(last);
    }

    @Test
    void exactDurationRequiresMatchingIntervalAndValidLocalTimes() {
        var meta = new Metadata("test", null, Map.of("/startedAt", "exact", "/endedAt", "exact",
                "/totalMinutes", "exact"));
        var interval = new SessionTime(20, null, null, "2026-01-01T10:00Z", "2026-01-01T10:15Z", null);
        assertThatThrownBy(() -> interval.intervalWarning(meta)).isInstanceOf(DomainException.class);
        assertThat(interval.intervalWarning(Metadata.manual())).isEqualTo("INTERVAL_MISMATCH");
        var gap = new SessionTime(null, null, null, "2026-03-08T02:30", null, "America/New_York");
        assertThatThrownBy(() -> gap.validate(null)).isInstanceOf(DomainException.class);
    }

    @Test
    void pausePreservesHistory() {
        var cultivation = new Cultivation(UUID.randomUUID(), Cultivation.Profile.named("Test"), Metadata.manual());
        LocalDate start = LocalDate.of(2026, 1, 1);
        cultivation.activate(start);
        cultivation.pause(start.plusDays(1));
        cultivation.activate(start.plusDays(3));
        assertThat(cultivation.activeOn(start)).isTrue();
        assertThat(cultivation.activeOn(start.plusDays(1))).isFalse();
        assertThat(cultivation.activeOn(start.plusDays(3))).isTrue();
    }

}
