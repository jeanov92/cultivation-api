package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.calendar.PlannedRest;
import com.micultivo.cultivationapi.cultivation.ActivePeriod;
import com.micultivo.cultivationapi.cultivation.CatalogService.DayInput;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import jakarta.validation.Validator;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

import static com.micultivo.cultivationapi.backup.BackupFormat.require;

@Component
class BackupValidator {
    private static final Set<String> JOURNAL = Set.of("emotionsBefore", "emotionsDuring", "emotionsAfter",
            "learnings", "reflection", "difficulties", "results", "nextSteps");
    private static final Set<String> METRICS = Set.of("effectiveMinutes", "totalMinutes", "sessionCount", "activeDays");
    private final BackupFormat format;
    private final Validator validator;

    BackupValidator(BackupFormat format, Validator validator) {
        this.format = format;
        this.validator = validator;
    }

    RestorePlan plan(BackupDocument doc) {
        try {
            return validate(doc);
        } catch (DateTimeException | IllegalArgumentException | NullPointerException | ClassCastException e) {
            throw BackupFormat.invalid();
        }
    }

    private RestorePlan validate(BackupDocument doc) {
        require("1.0".equals(doc.schemaVersion()) && "backup".equals(doc.kind())
                && BackupDocument.PRODUCER.equals(doc.producer()) && doc.generatedAt() != null);
        var settings = doc.calendar();
        require(settings != null && settings.timeZone() != null && ZoneId.getAvailableZoneIds().contains(settings.timeZone()));
        var zone = ZoneId.of(settings.timeZone());
        require(settings.catalogKnownFrom() == null
                || !settings.catalogKnownFrom().isAfter(doc.generatedAt().atZone(zone).toLocalDate()));

        var ids = new HashSet<UUID>();
        for (var group : List.of(doc.cultivations(), doc.days(), doc.sessions(), doc.entries(),
                doc.references(), doc.plannedRests())) {
            for (var row : group) {
                require(ids.add(id(row)));
                validateContent(row);
            }
        }
        for (UUID retired : doc.retiredIds()) require(retired != null && ids.add(retired));

        var plan = new RestorePlan(doc.ordered(), new LinkedHashMap<>(), new LinkedHashMap<>(),
                new LinkedHashMap<>(), new ArrayList<>());
        for (var row : doc.cultivations()) {
            var profile = format.readFields(row, Cultivation.Profile.class, "id", "meta", "activePeriods");
            var cultivation = new Cultivation(id(row), profile, metadata(row));
            for (var period : row.path("activePeriods")) {
                var range = format.readFields((ObjectNode) period, ActivePeriod.class);
                cultivation.activate(range.from());
                if (range.until() != null) cultivation.pause(range.until());
            }
            plan.cultivations().put(id(row), cultivation);
        }
        for (var row : doc.days()) {
            DayInput data = format.readFields(row, DayInput.class, "id", "meta");
            var owner = plan.cultivations().get(data.cultivationId());
            require(owner != null);
            plan.days().put(id(row), new PracticeDay(id(row), owner, data.number(), data.date(),
                    data.journal(), data.notes(), metadata(row)));
        }
        for (var row : doc.sessions()) {
            SessionDetails data = format.readFields(row, SessionDetails.class, "id");
            require(validator.validate(data).isEmpty() && plan.cultivations().containsKey(data.cultivationId()));
            // Exercise the same domain invariants as a write without consuming a local sequence number.
            var session = plan.session(0L, id(row), data);
            require(format.object(session.details()).put("id", id(row).toString()).equals(row));
            plan.sessions().put(id(row), data);
        }
        for (var row : doc.entries()) {
            var entry = format.readFields(row, Entry.class);
            require(entry.topic() != null && entry.text() != null);
            require(entry.cultivationId() == null || plan.cultivations().containsKey(entry.cultivationId()));
        }
        for (var row : doc.references()) {
            var ref = format.readFields(row, Reference.class);
            require(ref.value() != null && ref.value().isIntegralNumber()
                    && ref.value().bigIntegerValue().signum() >= 0 && METRICS.contains(ref.metric()));
            require(ref.cultivationId() == null || plan.cultivations().containsKey(ref.cultivationId()));
            require(ref.from() == null || ref.through() == null || !ref.from().isAfter(ref.through()));
        }
        validateRests(plan);
        return plan;
    }

    private void validateRests(RestorePlan plan) {
        var doc = plan.document();
        for (var row : doc.plannedRests()) {
            var rest = format.readFields(row, PlannedRest.View.class);
            require(rest.targetDate() != null && doc.calendar().timeZone().equals(rest.timeZone())
                    && rest.plannedAt() != null && !rest.plannedAt().isAfter(doc.generatedAt())
                    && (rest.cancelledAt() == null || !rest.cancelledAt().isAfter(doc.generatedAt())));
            require(rest.cultivationId() == null || plan.cultivations().containsKey(rest.cultivationId()));
            plan.plans().add(PlannedRest.restore(rest));
        }
        plan.plans().sort(Comparator.comparing((PlannedRest p) -> p.view().plannedAt())
                .thenComparing(p -> p.view().cancelledAt(), Comparator.nullsLast(Comparator.naturalOrder())));
        Map<Scope, PlannedRest.View> last = new HashMap<>();
        for (var planItem : plan.plans()) {
            var view = planItem.view();
            var previous = last.put(new Scope(view.targetDate(), view.cultivationId()), view);
            require(previous == null || previous.cancelledAt() != null
                    && !previous.cancelledAt().isAfter(view.plannedAt()));
        }
    }

    private static UUID id(ObjectNode row) {
        String value = row.required("id").asText();
        UUID result = UUID.fromString(value);
        require(result.toString().equals(value));
        return result;
    }

    private Metadata metadata(ObjectNode row) {
        return format.readFields((ObjectNode) row.required("meta"), Metadata.class);
    }

    private void validateContent(ObjectNode row) {
        checkText(row, "");
        var meta = metadata(row);
        if (meta.quality() != null) {
            meta.quality().forEach((path, quality) -> {
                require(path.matches("^/([^~/]|~[01])+(/([^~/]|~[01])+)*$")
                        && !path.startsWith("/meta/") && !Set.of("/id", "/cultivationId", "/dayId").contains(path)
                        && row.at(path).isValueNode() && Set.of("exact", "estimated", "inferred").contains(quality));
            });
        }
        if (row.has("activePeriods")) require(row.get("activePeriods").isArray());
        if (row.has("minuteSources")) require(!row.get("minuteSources").isEmpty());
        if (row.has("journal")) {
            var journal = row.get("journal");
            require(journal.isObject() && !journal.isEmpty());
            journal.fields().forEachRemaining(field -> require(JOURNAL.contains(field.getKey())
                    && field.getValue().isTextual() && !field.getValue().asText().isBlank()));
        }
        for (var activity : row.path("activities")) {
            if (!activity.has("attributes")) continue;
            var attributes = activity.get("attributes");
            require(attributes.isObject());
            attributes.fields().forEachRemaining(field -> {
                JsonNode value = field.getValue();
                require(field.getKey().matches("[a-zA-Z][a-zA-Z0-9_]{0,63}"));
                require(value.isBoolean() || value.isNumber() || value.isTextual() && !value.asText().isBlank()
                        || value.isArray());
                if (value.isArray()) value.forEach(v -> require(v.isTextual() && !v.asText().isBlank()));
            });
        }
    }

    private static void checkText(JsonNode value, String key) {
        require(!value.isNull());
        if (value.isTextual()) require("notes".equals(key) || !value.asText().isBlank());
        if (value.isArray()) {
            require(!value.isEmpty());
            value.forEach(child -> checkText(child, ""));
        }
        if (value.isObject()) value.fields().forEachRemaining(field -> checkText(field.getValue(), field.getKey()));
    }

    private record Scope(LocalDate date, UUID cultivationId) {}
    private record Entry(UUID id, Metadata meta, UUID cultivationId, LocalDate date, String topic,
                         String text, String notes) {}
    private record Reference(UUID id, Metadata meta, UUID cultivationId, LocalDate from, LocalDate through,
                             String metric, JsonNode value, String notes) {}
}
