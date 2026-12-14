package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.statistics.PracticeStatistics;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
public class SelectionController {
    private final BackupStore store;
    private final BackupFormat format;
    private final Clock clock;

    public SelectionController(BackupStore store, BackupFormat format, Clock clock) {
        this.store = store;
        this.format = format;
        this.clock = clock;
    }

    private record Filters(String owner, String session, LocalDate from, LocalDate through,
                           boolean includeGlobalPlans, boolean includeUndated) {
        boolean ownerMatches(ObjectNode value) {
            return owner == null || owner.equals(value.path("cultivationId").asText());
        }

        boolean within(LocalDate day) {
            if (from == null && through == null) return true;
            if (day == null) return includeUndated;
            return (from == null || !day.isBefore(from)) && (through == null || !day.isAfter(through));
        }

        boolean reference(ObjectNode row) {
            if (session != null || !ownerMatches(row)) return false;
            if (from == null && through == null) return true;
            var start = PracticeStatistics.date(row, "from");
            var end = PracticeStatistics.date(row, "through");
            return start != null && end != null && within(start) && within(end);
        }
    }

    @GetMapping(value = "/api/exports", produces = MediaType.APPLICATION_JSON_VALUE)
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ResponseEntity<byte[]> selection(@RequestParam(defaultValue = "selection") String kind,
                    @RequestParam(required = false) UUID cultivationId, @RequestParam(required = false) UUID sessionId,
                    @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate through,
                    @RequestParam(defaultValue = "false") boolean includeGlobalPlans,
                    @RequestParam(defaultValue = "false") boolean includeUndated) {
        if (!"selection".equals(kind) || from != null && through != null && through.isBefore(from)
                || sessionId == null && cultivationId == null && from == null && through == null) {
            throw new DomainException("INVALID_SELECTION", "Choose a session, cultivation or date range.");
        }
        var data = store.importState();
        if (data.calendar() == null && (from != null || through != null)) throw DomainException.missing("Calendar");
        var zone = data.calendar() == null ? null : ZoneId.of(data.calendar().timeZone());
        var f = new Filters(cultivationId == null ? null : cultivationId.toString(),
                sessionId == null ? null : sessionId.toString(), from, through, includeGlobalPlans, includeUndated);
        var candidates = data.sessions().stream().filter(f::ownerMatches)
                .filter(s -> f.session == null || f.session.equals(s.get("id").asText())).toList();
        var sessions = candidates.stream().filter(s -> f.within(PracticeStatistics.calendarDate(s, zone))).toList();
        if (sessionId != null && sessions.isEmpty()) throw DomainException.missing("Session");
        Set<String> linked = new HashSet<>();
        sessions.forEach(s -> { if (s.has("dayId")) linked.add(s.get("dayId").asText()); });
        var days = data.days().stream().filter(f::ownerMatches).filter(d -> linked.contains(d.get("id").asText())
                || sessionId == null && f.within(PracticeStatistics.date(d, "date"))).toList();
        var entries = data.entries().stream().filter(e -> sessionId == null && f.ownerMatches(e)
                && f.within(PracticeStatistics.date(e, "date"))).toList();
        var references = data.references().stream().filter(f::reference).toList();
        var plans = data.plannedRests().stream().filter(p -> sessionId == null
                && (f.ownerMatches(p) || f.includeGlobalPlans && !p.has("cultivationId"))
                && f.within(PracticeStatistics.date(p, "targetDate"))).toList();
        Set<String> owners = new HashSet<>();
        if (f.owner != null) owners.add(f.owner);
        for (var group : List.of(sessions, days, entries, references, plans)) {
            for (var row : group) if (row.has("cultivationId")) owners.add(row.get("cultivationId").asText());
        }
        var crops = data.cultivations().stream().filter(c -> owners.contains(c.get("id").asText())).toList();
        if (f.owner != null && crops.isEmpty()) throw DomainException.missing("Cultivation");
        var result = format.object(java.util.Map.of("schemaVersion", "1.0", "kind", "selection",
                "producer", "mi-cultivo", "generatedAt", clock.instant(), "cultivations", crops,
                "days", days, "sessions", sessions, "entries", entries, "references", references, "plannedRests", plans));
        long omitted = !includeUndated && (from != null || through != null)
                ? candidates.stream().filter(s -> !s.has("date")).count() : 0;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=mi-cultivo-selection.json")
                .header("X-Omitted-Undated-Sessions", Long.toString(omitted)).body(format.encode(result));
    }
}
