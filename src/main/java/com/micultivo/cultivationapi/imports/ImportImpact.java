package com.micultivo.cultivationapi.imports;

import com.micultivo.cultivationapi.statistics.PracticeStatistics;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

public record ImportImpact(Map<String, Totals> before, Map<String, Totals> after) {
    public record Totals(int sessions, int undated, Integer completedThroughToday, Long totalMinutes,
                         int withTotal, Long effectiveMinutes, int withEffective, Integer activeDays,
                         Integer streak, boolean completeCoverage) {}

    static Map<String, Totals> measure(ImportState state) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("global", state.group("sessions").size());
        state.group("cultivations").keySet().forEach(id -> counts.put(id, 0));
        state.group("sessions").values().forEach(row -> counts.merge(row.get("cultivationId").asText(), 1, Integer::sum));
        var stats = new PracticeStatistics(state.zone, state.today, state.knownFrom, state.group("cultivations").values(),
                state.group("sessions").values(), state.group("plannedRests").values());
        Map<String, Totals> result = new LinkedHashMap<>();
        counts.forEach((id, count) -> {
            if (state.today == null) {
                result.put(id, new Totals(count, stats.undated(id), null, null, 0, null, 0, null, null, false));
            } else {
                var p = stats.progress(id, LocalDate.MIN, state.today);
                result.put(id, new Totals(count, stats.undated(id), p.sessions(), p.totalMinutes(), p.withTotal(),
                        p.effectiveMinutes(), p.withEffective(), p.activeDays(), stats.streak(id, state.today),
                        stats.covered(state.today)));
            }
        });
        return result;
    }
}
