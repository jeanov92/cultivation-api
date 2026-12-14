package com.micultivo.cultivationapi.statistics;

import com.micultivo.cultivationapi.backup.BackupStore;
import com.micultivo.cultivationapi.domain.DomainException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2/statistics")
public class StatisticsController {
    private final BackupStore store;
    private final Clock clock;

    public StatisticsController(BackupStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public record Report(String timeZone, LocalDate today, LocalDate from, LocalDate through, String scope,
                         UUID cultivationId, LocalDate catalogKnownFrom, boolean completeCoverage,
                         int activeDays, int streak, int undated, int unknownStatus, PracticeStatistics.Progress progress,
                         List<PracticeStatistics.Day> days, List<PracticeStatistics.Comparison> references) {}

    @GetMapping("/consistency")
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public Report consistency(@RequestParam(required = false) LocalDate from,
                              @RequestParam(required = false) LocalDate through,
                              @RequestParam(defaultValue = "global") String scope,
                              @RequestParam(required = false) UUID cultivationId) {
        if (!(cultivationId == null ? "global" : "cultivation").equals(scope)) {
            throw new DomainException("INVALID_SCOPE", "Choose global or a specific cultivation.");
        }
        var data = store.statisticsState();
        String key = cultivationId == null ? "global" : cultivationId.toString();
        if (cultivationId != null && data.cultivations().stream().noneMatch(c -> key.equals(c.get("id").asText()))) {
            throw DomainException.missing("Cultivation");
        }
        var zone = ZoneId.of(data.calendar().timeZone());
        var today = LocalDate.now(clock.withZone(zone));
        if (through == null) through = today;
        if (from == null) from = through.minusDays(13);
        var known = data.calendar().catalogKnownFrom();
        var stats = new PracticeStatistics(zone, today, known, data.cultivations(), data.sessions(), data.plannedRests());
        var days = stats.calendar(key, from, through);
        var progress = stats.progress(key, from, through);
        var comparisons = data.references().stream()
                .filter(ref -> key.equals(ref.path("cultivationId").asText("global")))
                .map(ref -> stats.compare(key, ref)).toList();
        return new Report(zone.getId(), today, from, through, scope, cultivationId, known, stats.covered(from),
                progress.activeDays(), stats.streak(key, through), stats.undated(key), stats.unknownStatus(key),
                progress, days, comparisons);
    }
}
