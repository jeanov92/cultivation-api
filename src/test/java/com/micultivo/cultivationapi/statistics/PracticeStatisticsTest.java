package com.micultivo.cultivationapi.statistics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeStatisticsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final LocalDate start = LocalDate.of(2026, 1, 1);

    private ObjectNode crop(String id) {
        var row = json.createObjectNode().put("id", id);
        row.putArray("activePeriods").addObject().put("from", start.toString());
        return row;
    }

    private ObjectNode session(int offset) {
        return json.createObjectNode().put("id", "s" + offset).put("cultivationId", "a")
                .put("date", start.plusDays(offset).toString()).put("status", "completed").put("totalMinutes", 20);
    }

    private ObjectNode rest(int offset, String owner) {
        var result = json.createObjectNode().put("id", "r" + offset + owner).put("targetDate", start.plusDays(offset).toString());
        if (owner != null) result.put("cultivationId", owner);
        return result;
    }

    private PracticeStatistics stats(List<ObjectNode> crops, List<ObjectNode> sessions, List<ObjectNode> plans) {
        return new PracticeStatistics(ZoneId.of("UTC"), start.plusDays(5), start, crops, sessions, plans);
    }

    @Test
    void carriesStreakAcrossRangePlansAndOpenDayButNeverCountsFuturePractice() {
        var stats = stats(List.of(crop("a"), crop("b")), List.of(session(0), session(1), session(4), session(6)),
                List.of(rest(2, "a"), rest(2, "b"), rest(3, null), rest(4, null)));
        var days = stats.calendar("global", start.plusDays(2), start.plusDays(6));
        assertThat(days).extracting(PracticeStatistics.Day::cause)
                .containsExactly("ALL_PLANNED", "GLOBAL_PLAN", "PRACTICE", "OPEN_DAY", "NONE");
        assertThat(days).extracting(PracticeStatistics.Day::streak).containsExactly(2, 2, 3, 3, 3);
        assertThat(days.get(2).planIds()).hasSize(1);
        assertThat(stats.streak("b", start.plusDays(5))).isZero();
        assertThat(stats.calendar("b", start.plusDays(4), start.plusDays(4)).getFirst().state()).isEqualTo("plannedRest");
    }

    @Test
    void unknownCoverageEmptyRosterAndCancelledPlansCannotGrantGlobalRest() {
        var a = crop("a");
        var b = crop("b");
        var cancelled = rest(1, "b").put("cancelledAt", "2026-01-01T00:00:00Z");
        for (var list : List.of(List.of(a, b), List.of(a, json.createObjectNode().put("id", "unknown")))) {
            assertThat(stats(list, List.of(session(0)), List.of(rest(1, "a"), cancelled))
                    .streak("global", start.plusDays(1))).isZero();
        }
        assertThat(stats(List.of(), List.of(), List.of()).calendar("global", start, start)
                .getFirst().state()).isEqualTo("inactive");
    }

    @Test
    void restartsIndividualStreakAfterPauseEvenIfGlobalRestCoversGap() {
        var a = crop("a");
        ((ObjectNode) a.at("/activePeriods/0")).put("until", start.plusDays(1).toString());
        a.withArray("activePeriods").addObject().put("from", start.plusDays(2).toString());
        var stats = stats(List.of(a), List.of(session(0), session(3)), List.of(rest(1, null), rest(2, null)));
        assertThat(stats.streak("a", start.plusDays(3))).isOne();
        assertThat(stats.streak("global", start.plusDays(3))).isEqualTo(2);
        assertThat(stats.calendar("a", start, start.plusDays(3))).extracting(PracticeStatistics.Day::streak)
                .containsExactly(1, 0, 0, 1);
    }

    @Test
    void comparesReportedAndCalculatedMinutesUsingCalendarDatesWithoutGuessingMissingValues() {
        var first = session(0).put("startedAt", "2026-01-01T23:30-03:00").put("breakMinutes", 0);
        var second = session(1).put("effectiveMinutes", 12);
        second.remove("totalMinutes");
        var stats = stats(List.of(crop("a")), List.of(first, second, session(2).put("status", "planned")), List.of());
        var p = stats.progress("global", start.plusDays(1), start.plusDays(2));
        assertThat(p.sessions()).isEqualTo(2);
        assertThat(p.activeDays()).isOne();
        assertThat(p.calculated()).isOne();
        assertThat(p.effectiveMinutes()).isEqualTo(32);
        var ref = json.createObjectNode().put("id", "r").put("from", start.toString())
                .put("through", start.plusDays(2).toString()).put("metric", "effectiveMinutes").put("value", 35);
        assertThat(stats.compare("a", ref).difference()).isEqualTo(-3);
        ref.remove("through");
        assertThat(stats.compare("a", ref).difference()).isNull();
    }
}
