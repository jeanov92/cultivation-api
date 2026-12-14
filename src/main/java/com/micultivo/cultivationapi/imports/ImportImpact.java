package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.session.persistence.SessionTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public record ImportImpact(Map<String, Totals> before, Map<String, Totals> after) {
    public record Totals(int sessions, int undated, Integer completedThroughToday, Long totalMinutes,
                         int withTotal, Long effectiveMinutes, int withEffective, Integer activeDays) {}

    static Map<String, Totals> measure(ImportState state) {
        Map<String, Accumulator> groups = new LinkedHashMap<>();
        groups.put("global", new Accumulator());
        state.group("cultivations").keySet().forEach(id -> groups.put(id, new Accumulator()));
        for (var session : state.group("sessions").values()) {
            var date = calendarDate(session, state.zone);
            boolean completed = date != null && !date.isAfter(state.today)
                    && session.path("status").asText().equals("completed");
            groups.get("global").add(session, completed ? date : null);
            groups.get(session.get("cultivationId").asText()).add(session, completed ? date : null);
        }
        Map<String, Totals> result = new LinkedHashMap<>();
        groups.forEach((id, accumulator) -> result.put(id, accumulator.result(state.zone != null)));
        return result;
    }

    static LocalDate calendarDate(ObjectNode session, ZoneId zone) {
        if (zone == null || !session.has("date")) return null;
        if (session.has("startedAt")) {
            var instant = SessionTime.startInstant(session.get("startedAt").asText(), session.path("timeZone").textValue());
            if (instant != null) return instant.atZone(zone).toLocalDate();
        }
        return LocalDate.parse(session.get("date").asText());
    }

    private static class Accumulator {
        private final Set<LocalDate> days = new HashSet<>();
        private int sessions, undated, completed, withTotal, withEffective;
        private long total, effective;

        void add(ObjectNode session, LocalDate completedDate) {
            sessions++;
            if (!session.has("date")) undated++;
            if (completedDate == null) return;
            completed++;
            if (session.has("totalMinutes")) {
                days.add(completedDate);
                withTotal++;
                total += session.get("totalMinutes").asInt();
            }
            if (session.has("effectiveMinutes")) {
                withEffective++;
                effective += session.get("effectiveMinutes").asInt();
            } else if (session.has("totalMinutes") && session.has("breakMinutes")) {
                withEffective++;
                effective += session.get("totalMinutes").asInt() - session.get("breakMinutes").asInt();
            }
        }

        Totals result(boolean calendarKnown) {
            return new Totals(sessions, undated, calendarKnown ? completed : null, withTotal == 0 ? null : total, withTotal,
                    withEffective == 0 ? null : effective, withEffective, calendarKnown ? days.size() : null);
        }
    }
}
