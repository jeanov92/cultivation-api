package com.micultivo.cultivationapi.statistics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.session.persistence.SessionTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class PracticeStatistics {
    private final LocalDate today;
    private final LocalDate knownFrom;
    private final Map<String, List<Period>> periods = new LinkedHashMap<>();
    private final Map<LocalDate, Map<String, String>> plans = new HashMap<>();
    private final NavigableMap<LocalDate, List<ObjectNode>> completed = new TreeMap<>();
    private final Map<String, Integer> undated = new HashMap<>();
    private final Map<String, Integer> unknownStatus = new HashMap<>();

    private record Period(LocalDate from, LocalDate until) {
        boolean contains(LocalDate date) {
            return !date.isBefore(from) && (until == null || date.isBefore(until));
        }
    }

    public record Day(LocalDate date, String state, String cause, boolean provisional, boolean covered,
                      boolean paused, int streak, List<String> sessionIds, List<String> planIds,
                      Map<String, Long> effectiveByCultivation) {}

    public record Progress(int sessions, int activeDays, Long totalMinutes, int withTotal, Long breakMinutes,
                           int withBreak, Long effectiveMinutes, int withEffective, int calculated,
                           long exactEffectiveMinutes, int exactCount, int inferredDates) {}

    public record Comparison(String id, String metric, LocalDate from, LocalDate through, long declared,
                             Long calculated, Long difference, boolean partial) {}

    public PracticeStatistics(ZoneId zone, LocalDate today, LocalDate knownFrom, Collection<ObjectNode> cultivations,
                              Collection<ObjectNode> sessions, Collection<ObjectNode> rests) {
        this.today = today;
        for (var crop : cultivations) {
            var ranges = new ArrayList<Period>();
            for (var interval : crop.path("activePeriods")) {
                ranges.add(new Period(date(interval, "from"), date(interval, "until")));
            }
            periods.put(crop.get("id").asText(), ranges);
        }
        this.knownFrom = periods.values().stream().anyMatch(List::isEmpty) ? null : knownFrom;
        for (var rest : rests) {
            if (rest.has("cancelledAt")) continue;
            plans.computeIfAbsent(date(rest, "targetDate"), ignored -> new LinkedHashMap<>())
                    .put(rest.path("cultivationId").asText("global"), rest.get("id").asText());
        }
        for (var session : sessions) {
            LocalDate day = calendarDate(session, zone);
            if (!session.has("date")) count(undated, session);
            if (!session.has("status")) count(unknownStatus, session);
            if (day != null && !day.isAfter(today) && "completed".equals(session.path("status").asText())) {
                completed.computeIfAbsent(day, ignored -> new ArrayList<>()).add(session);
            }
        }
    }

    private static void count(Map<String, Integer> counts, ObjectNode row) {
        counts.merge("global", 1, Integer::sum);
        counts.merge(row.get("cultivationId").asText(), 1, Integer::sum);
    }

    public int undated(String scope) { return undated.getOrDefault(scope, 0); }
    public int unknownStatus(String scope) { return unknownStatus.getOrDefault(scope, 0); }

    public static LocalDate date(JsonNode row, String key) {
        return row.hasNonNull(key) ? LocalDate.parse(row.get(key).asText()) : null;
    }

    public static LocalDate calendarDate(ObjectNode session, ZoneId zone) {
        if (zone == null || !session.has("date")) return null;
        if (session.has("startedAt")) {
            var instant = SessionTime.startInstant(session.get("startedAt").asText(), session.path("timeZone").textValue());
            if (instant != null) return instant.atZone(zone).toLocalDate();
        }
        return date(session, "date");
    }

    private static boolean matches(String scope, ObjectNode session) {
        return "global".equals(scope) || scope.equals(session.get("cultivationId").asText());
    }

    private static Integer effective(ObjectNode row) {
        if (row.has("effectiveMinutes")) return row.get("effectiveMinutes").asInt();
        if (!row.has("totalMinutes") || !row.has("breakMinutes")) return null;
        return row.get("totalMinutes").asInt() - row.get("breakMinutes").asInt();
    }

    private static boolean exact(ObjectNode session, String field) {
        return "exact".equals(session.path("meta").path("quality").path("/" + field).asText());
    }

    public Progress progress(String scope, LocalDate from, LocalDate through) {
        int sessions = 0, active = 0, withTotal = 0, withBreak = 0, withEffective = 0, calculated = 0, exactCount = 0, inferred = 0;
        long total = 0, breaks = 0, effective = 0, exactMinutes = 0;
        for (var rows : completed.subMap(from, true, through, true).values()) {
            boolean counts = false;
            for (var row : rows) {
                if (!matches(scope, row)) continue;
                sessions++;
                if ("inferred".equals(row.at("/meta/quality/~1date").asText())) inferred++;
                if (row.has("totalMinutes")) {
                    counts = true;
                    withTotal++;
                    total += row.get("totalMinutes").asInt();
                }
                if (row.has("breakMinutes")) {
                    withBreak++;
                    breaks += row.get("breakMinutes").asInt();
                }
                Integer value = effective(row);
                if (value != null) {
                    withEffective++;
                    effective += value;
                    boolean reported = row.has("effectiveMinutes");
                    if (!reported) calculated++;
                    if (reported ? exact(row, "effectiveMinutes") : exact(row, "totalMinutes") && exact(row, "breakMinutes")) {
                        exactCount++;
                        exactMinutes += value;
                    }
                }
            }
            if (counts) active++;
        }
        return new Progress(sessions, active, withTotal == 0 ? null : total, withTotal,
                withBreak == 0 ? null : breaks, withBreak, withEffective == 0 ? null : effective,
                withEffective, calculated, exactMinutes, exactCount, inferred);
    }

    public Comparison compare(String scope, ObjectNode reference) {
        var from = date(reference, "from");
        var through = date(reference, "through");
        String metric = reference.get("metric").asText();
        long declared = reference.get("value").asLong();
        Long value = null;
        boolean partial = true;
        if (from != null && through != null && !through.isAfter(today)) {
            var p = progress(scope, from, through);
            value = switch (metric) {
                case "sessionCount" -> (long) p.sessions();
                case "activeDays" -> (long) p.activeDays();
                case "totalMinutes" -> p.totalMinutes();
                case "effectiveMinutes" -> p.effectiveMinutes();
                default -> null;
            };
            partial = unknownStatus(scope) > 0 || undated(scope) > 0 || p.inferredDates() > 0
                    || "effectiveMinutes".equals(metric) && p.withEffective() < p.sessions()
                    || ("activeDays".equals(metric) || "totalMinutes".equals(metric)) && p.withTotal() < p.sessions();
        }
        return new Comparison(reference.get("id").asText(), metric, from, through, declared,
                value, value == null ? null : value - declared, partial);
    }

    public boolean covered(LocalDate day) {
        return knownFrom != null && !day.isBefore(knownFrom);
    }

    private Period period(String scope, LocalDate day) {
        for (var period : periods.getOrDefault(scope, List.of())) if (period.contains(day)) return period;
        return null;
    }

    private Day evaluate(String scope, LocalDate date, int previous) {
        var active = new ArrayList<String>();
        var minutes = new LinkedHashMap<String, Long>();
        for (var row : completed.getOrDefault(date, List.of())) {
            if (!matches(scope, row)) continue;
            if (row.has("totalMinutes")) active.add(row.get("id").asText());
            Integer value = effective(row);
            if (value != null) minutes.merge(row.get("cultivationId").asText(), value.longValue(), Long::sum);
        }
        var scheduled = plans.getOrDefault(date, Map.of());
        var evidence = new ArrayList<String>();
        boolean covered = covered(date);
        var period = period(scope, date);
        boolean paused = !periods.getOrDefault(scope, List.of()).isEmpty() && period == null;
        if (paused || period != null && date.equals(period.from())) previous = 0;
        if (scheduled.containsKey("global")) evidence.add(scheduled.get("global"));
        if (!scope.equals("global") && scheduled.containsKey(scope)) evidence.add(scheduled.get(scope));
        boolean derived = false;
        if (scope.equals("global") && covered && !scheduled.isEmpty()) {
            var required = periods.keySet().stream().filter(id -> period(id, date) != null).toList();
            derived = !required.isEmpty() && scheduled.keySet().containsAll(required);
            if (derived) required.forEach(id -> evidence.add(scheduled.get(id)));
        }
        String state, cause;
        if (date.isAfter(today)) {
            state = "future";
            cause = evidence.isEmpty() ? "NONE" : "SCHEDULED";
        } else if (!active.isEmpty()) {
            state = "active";
            cause = "PRACTICE";
            if (!paused) previous++;
        } else if (!evidence.isEmpty()) {
            state = "plannedRest";
            cause = scheduled.containsKey("global") ? "GLOBAL_PLAN" : derived ? "ALL_PLANNED" : "OWN_PLAN";
        } else if (date.equals(today)) {
            state = "pending";
            cause = "OPEN_DAY";
        } else {
            state = "inactive";
            cause = "NO_PRACTICE";
            previous = 0;
        }
        return new Day(date, state, cause, date.equals(today), covered, paused, previous, active, evidence, minutes);
    }

    public int streak(String scope, LocalDate through) {
        LocalDate date = through.isAfter(today) ? today : through;
        int count = 0;
        while (true) {
            Day day = evaluate(scope, date, 0);
            if (day.paused() || day.state().equals("inactive")) break;
            if (day.state().equals("active")) count++;
            Period period = period(scope, date);
            if (period != null && period.from().equals(date) || date.equals(LocalDate.MIN)) break;
            date = date.minusDays(1);
        }
        return count;
    }

    public List<Day> calendar(String scope, LocalDate from, LocalDate through) {
        if (from.getYear() < 1 || through.getYear() > 9999 || through.isBefore(from)
                || ChronoUnit.DAYS.between(from, through) >= 3660) {
            throw new DomainException("INVALID_RANGE", "Choose a range of 1 to 3660 days.");
        }
        var days = new ArrayList<Day>();
        int previous = streak(scope, from.minusDays(1));
        for (LocalDate date = from; !date.isAfter(through); date = date.plusDays(1)) {
            Day day = evaluate(scope, date, previous);
            days.add(day);
            previous = day.streak();
        }
        return days;
    }
}
