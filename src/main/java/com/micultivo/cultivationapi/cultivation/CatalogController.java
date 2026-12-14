package com.micultivo.cultivationapi.cultivation;

import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import com.micultivo.cultivationapi.cultivation.CatalogService.CultivationView;
import com.micultivo.cultivationapi.cultivation.CatalogService.DayInput;
import com.micultivo.cultivationapi.cultivation.CatalogService.DayView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2")
public class CatalogController {
    private final CatalogService catalog;
    private final PracticeCalendar calendar;

    public CatalogController(CatalogService catalog, PracticeCalendar calendar) {
        this.catalog = catalog;
        this.calendar = calendar;
    }

    @GetMapping("/calendar")
    public PracticeCalendar.Settings settings() {
        return calendar.settings();
    }

    @GetMapping("/calendar/today")
    public LocalDate today() {
        return calendar.today();
    }

    @PutMapping("/calendar")
    public PracticeCalendar.Settings configure(@Valid @RequestBody PracticeCalendar.Settings settings) {
        return calendar.configure(settings);
    }

    @GetMapping("/cultivations")
    public List<CultivationView> list(@RequestParam(required = false) LocalDate activeOn) {
        return catalog.list(activeOn);
    }

    @GetMapping("/cultivations/{id}")
    public CultivationView find(@PathVariable UUID id) {
        return catalog.find(id);
    }

    @PostMapping("/cultivations")
    @ResponseStatus(HttpStatus.CREATED)
    public CultivationView create(@Valid @RequestBody Cultivation.Profile profile) {
        return catalog.create(profile);
    }

    @PatchMapping("/cultivations/{id}")
    public CultivationView edit(@PathVariable UUID id, @Valid @RequestBody Cultivation.Profile profile) {
        return catalog.edit(id, profile);
    }

    public record PeriodChange(@NotNull LocalDate date) {}

    @PostMapping("/cultivations/{id}/activate")
    public CultivationView activate(@PathVariable UUID id, @Valid @RequestBody PeriodChange change) {
        return catalog.changePeriod(id, change.date(), true);
    }

    @PostMapping("/cultivations/{id}/pause")
    public CultivationView pause(@PathVariable UUID id, @Valid @RequestBody PeriodChange change) {
        return catalog.changePeriod(id, change.date(), false);
    }

    @GetMapping("/days")
    public List<DayView> days(@RequestParam(required = false) UUID cultivationId) {
        return catalog.days(cultivationId);
    }

    @PostMapping("/days")
    @ResponseStatus(HttpStatus.CREATED)
    public DayView createDay(@Valid @RequestBody DayInput input) {
        return catalog.createDay(input);
    }
}
