package com.micultivo.cultivationapi.cultivation;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogService {
    private final CultivationRepository catalog;
    private final PracticeDayRepository days;
    private final RecordIdentities identities;
    private final PracticeCalendar calendar;
    private final Clock clock;

    public CatalogService(CultivationRepository catalog, PracticeDayRepository days,
                          RecordIdentities identities, PracticeCalendar calendar, Clock clock) {
        this.catalog = catalog;
        this.days = days;
        this.identities = identities;
        this.calendar = calendar;
        this.clock = clock;
    }

    public record CultivationView(UUID id, Metadata meta, @JsonUnwrapped Cultivation.Profile profile,
                                  List<ActivePeriod> activePeriods) {
        static CultivationView of(Cultivation c) {
            return new CultivationView(c.id(), c.meta(), c.profile(), c.periods());
        }
    }

    public record DayInput(@NotNull UUID cultivationId, Integer number, LocalDate date,
                           Map<String, String> journal, String notes) {}

    public record DayView(UUID id, Metadata meta, @JsonUnwrapped DayInput day) {
        static DayView of(PracticeDay day) {
            return new DayView(day.id(), day.meta(), new DayInput(day.cultivation().id(), day.number(),
                    day.date(), day.journal(), day.notes()));
        }
    }

    public Cultivation require(UUID id) {
        return catalog.findById(id).orElseThrow(() -> DomainException.missing("Cultivation"));
    }

    public CultivationView find(UUID id) {
        return CultivationView.of(require(id));
    }

    public PracticeDay requireDay(UUID id) {
        return days.findById(id).orElseThrow(() -> DomainException.missing("Practice day"));
    }

    public List<CultivationView> list(LocalDate activeOn) {
        return catalog.findAll().stream().filter(c -> activeOn == null || c.activeOn(activeOn))
                .map(CultivationView::of).toList();
    }

    @Transactional
    public CultivationView create(Cultivation.Profile profile) {
        var cultivation = new Cultivation(identities.register("cultivation"), profile, Metadata.manual());
        return CultivationView.of(catalog.save(cultivation));
    }

    @Transactional
    public CultivationView edit(UUID id, Cultivation.Profile profile) {
        identities.lockForRestore();
        var cultivation = require(id);
        cultivation.edit(profile);
        return CultivationView.of(cultivation);
    }

    @Transactional
    public CultivationView changePeriod(UUID id, LocalDate date, boolean activate) {
        var zone = calendar.lockZone();
        if (date.isBefore(LocalDate.now(clock.withZone(zone)))) {
            throw new DomainException("PAST_PERIOD", "Periods cannot be changed retroactively.");
        }
        Cultivation cultivation = require(id);
        if (activate) cultivation.activate(date);
        else cultivation.pause(date);
        return CultivationView.of(cultivation);
    }

    @Transactional
    public DayView createDay(DayInput input) {
        var day = new PracticeDay(identities.register("day"), require(input.cultivationId()), input.number(),
                input.date(), input.journal(), input.notes(), Metadata.manual());
        return DayView.of(days.save(day));
    }

    public List<DayView> days(UUID cultivationId) {
        return days.findAll().stream()
                .filter(day -> cultivationId == null || cultivationId.equals(day.cultivation().id()))
                .map(DayView::of).toList();
    }
}
