package com.micultivo.cultivationapi.calendar;

import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestService {
    private final PlannedRestRepository plans;
    private final PracticeCalendar calendar;
    private final CatalogService catalog;
    private final RecordIdentities identities;
    private final Clock clock;

    public RestService(PlannedRestRepository plans, PracticeCalendar calendar, CatalogService catalog,
                       RecordIdentities identities, Clock clock) {
        this.plans = plans;
        this.calendar = calendar;
        this.catalog = catalog;
        this.identities = identities;
        this.clock = clock;
    }

    public record Result(PlannedRest.View plan, boolean created) {}

    @Transactional
    public Result plan(LocalDate date, String scope, UUID cultivationId, String key) {
        checkScope(scope, cultivationId);
        var zone = calendar.lockZone();
        var existing = plans.findByRequestKey(key);
        if (existing.isPresent()) {
            var original = existing.get().view();
            if (!original.targetDate().equals(date) || !Objects.equals(original.cultivationId(), cultivationId)) {
                throw DomainException.conflict("This request key was already used for another plan.");
            }
            return new Result(original, false);
        }
        if (cultivationId != null && !catalog.require(cultivationId).activeOn(date)) {
            throw new DomainException("INACTIVE_CULTIVATION", "The cultivation is not active on that date.");
        }
        if (plans.existsByTargetDateAndCultivationIdAndCancelledAtIsNull(date, cultivationId)) {
            throw DomainException.conflict("A plan for this date and scope already exists.");
        }
        var rest = new PlannedRest(identities.register("rest"), date, cultivationId, clock.instant(), zone, key);
        return new Result(plans.saveAndFlush(rest).view(), true);
    }

    @Transactional
    public PlannedRest.View cancel(UUID id) {
        calendar.lockZone();
        var plan = plans.findById(id).orElseThrow(() -> DomainException.missing("Planned rest"));
        plan.cancel(clock.instant());
        return plan.view();
    }

    @Transactional(readOnly = true)
    public List<PlannedRest.View> list(LocalDate from, LocalDate through, String scope, UUID cultivationId) {
        if (cultivationId != null || scope != null && !"cultivation".equals(scope)) checkScope(scope, cultivationId);
        if (from != null && through != null && from.isAfter(through)) {
            throw new DomainException("INVALID_RANGE", "Check the date range.");
        }
        return plans.findAll().stream().map(PlannedRest::view)
                .filter(p -> from == null || !p.targetDate().isBefore(from))
                .filter(p -> through == null || !p.targetDate().isAfter(through))
                .filter(p -> scope == null || scope.equals(p.scope()))
                .filter(p -> cultivationId == null || cultivationId.equals(p.cultivationId()))
                .toList();
    }

    private static void checkScope(String scope, UUID id) {
        if (!(id == null ? "global" : "cultivation").equals(scope)) {
            throw new DomainException("INVALID_SCOPE", "A cultivation ID is required only for cultivation scope.");
        }
    }
}
