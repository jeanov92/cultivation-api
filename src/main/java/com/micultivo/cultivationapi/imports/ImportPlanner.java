package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.imports.ImportReport.Item;
import com.micultivo.cultivationapi.imports.ImportReport.Warning;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class ImportPlanner {
    private final ImportSchema schema;
    private final ImportRecords records;

    ImportPlanner(ImportSchema schema, ImportRecords records) {
        this.schema = schema;
        this.records = records;
    }

    private record Row(String group, String id, String path, ObjectNode value) {
        Item reject(String code, String field, String reason) {
            return new Item(group, id, path + field, "reject", code, reason, null, null, null);
        }

        Item skip(String code) {
            return new Item(group, id, path, "skip", code, "No write.", null, null, null);
        }
    }

    ImportReport plan(ImportInput.Request request, ImportState state, String hash, boolean confirm) {
        var document = request.document();
        var items = new ArrayList<Item>();
        var warnings = new ArrayList<Warning>();
        var rows = new ArrayList<Row>();
        Map<String, String> supplied = new HashMap<>();
        Set<String> repeated = new HashSet<>();
        var finder = new DuplicateFinder();
        state.rows.forEach((key, group) -> group.values().forEach(row -> finder.add(key, row)));
        for (String group : ImportSchema.COLLECTIONS) {
            int index = 0;
            for (var raw : document.path(group)) {
                String path = "/" + group + "/" + index++;
                String error = schema.recordError(group, raw, path);
                if (error != null) {
                    items.add(new Item(group, raw.path("id").textValue(), error, "reject",
                            "INVALID_FIELD", "Invalid or missing field.", null, null, null));
                    continue;
                }
                ObjectNode value = raw.deepCopy();
                for (String field : List.of("id", "cultivationId", "dayId")) {
                    if (value.has(field)) value.put(field, value.get(field).asText().toLowerCase(Locale.ROOT));
                }
                if (group.equals("sessions") && !value.has("date") && value.has("startedAt")) {
                    value.put("date", value.get("startedAt").asText().substring(0, 10));
                }
                String id = value.get("id").asText();
                if (supplied.putIfAbsent(id, group) != null) repeated.add(id);
                rows.add(new Row(group, id, path, value));
                finder.add(group, value);
            }
        }
        if (!supplied.keySet().containsAll(request.decisions().keySet())) {
            throw DomainException.conflict("Decision does not belong to this file.");
        }
        var before = ImportImpact.measure(state);
        boolean closed = !"incremental".equals(document.get("kind").asText());
        for (Row row : rows) {
            Item item;
            try {
                item = repeated.contains(row.id) ? row.reject("DUPLICATE_ID", "/id", "Repeated UUID in the file.")
                        : resolve(row, state, finder, closed ? supplied : null, request.decisions().get(row.id), warnings);
            } catch (DomainException ex) {
                if ("STALE_DECISION".equals(ex.code())) throw ex;
                item = row.reject(ex.code(), "", ex.getMessage());
            } catch (IllegalArgumentException | java.time.DateTimeException ex) {
                item = row.reject("INVALID_VALUE", "", "Invalid record value.");
            }
            items.add(item);
            if (item.writes()) state.group(row.group).put(row.id, item.proposed());
        }
        if (state.zone == null && items.stream().anyMatch(Item::writes)) {
            warnings.add(new Warning("", "CALENDAR_NOT_CONFIGURED"));
        }
        var impact = new ImportImpact(before, ImportImpact.measure(state));
        return ImportReport.of(hash, items, warnings, impact, request.acceptWarnings(), confirm);
    }

    private Item resolve(Row row, ImportState state, DuplicateFinder finder, Map<String, String> supplied,
                         String decision, List<Warning> warnings) {
        String previous = state.kinds.get(row.id);
        if ("retired".equals(previous)) {
            if ("skip".equals(decision)) return row.skip("RETIRED_ID");
            check(decision, "skip");
            return new Item(row.group, row.id, row.path, "conflict", "RETIRED_ID",
                    "This UUID was retired. Skip it or correct the file.", null, null, null);
        }
        if (previous != null && !row.group.equals(previous)) {
            return row.reject("TYPE_MISMATCH", "/id", "UUID assigned to another record type.");
        }
        var local = state.group(row.group).get(row.id);
        if (row.group.equals("plannedRests")) {
            if (row.value.equals(local)) {
                if (supplied != null && row.value.has("cultivationId")
                        && !"cultivations".equals(supplied.get(row.value.get("cultivationId").asText()))) {
                    return row.reject("MISSING_PARENT", "/cultivationId", "Missing cultivation in this file.");
                }
                check(decision, "skip");
                return row.skip("UNCHANGED");
            }
            if (local != null) return row.reject("IMMUTABLE_REST", "", "A plan cannot be changed by import.");
            var target = LocalDate.parse(row.value.get("targetDate").asText());
            String code = state.today != null && target.isBefore(state.today) ? "RETROACTIVE_REST" : "LOCAL_PLAN_REQUIRED";
            return row.reject(code, "/targetDate", "New plans must be created locally with the server clock.");
        }
        if (row.value.has("activePeriods") && (local == null
                || !row.value.get("activePeriods").equals(local.get("activePeriods")))) {
            return row.reject("PROTECTED_PERIODS", "/activePeriods", "Manage activity periods in the catalog.");
        }
        var sources = row.value.path("minuteSources").fieldNames();
        while (sources.hasNext()) {
            String field = sources.next();
            if (!row.value.has(field)) {
                return row.reject("INVALID_SOURCE", "/minuteSources/" + field, "Include the corresponding minutes.");
            }
        }
        ObjectNode proposed = ImportMerge.apply(local, row.value);
        for (String field : List.of("cultivationId", "dayId")) {
            if (!proposed.has(field)) continue;
            String key = field.equals("dayId") ? "days" : "cultivations";
            String parent = proposed.get(field).asText();
            var linked = state.group(key).get(parent);
            if (linked == null || supplied != null && row.value.has(field) && !key.equals(supplied.get(parent))) {
                return row.reject("MISSING_PARENT", "/" + field, "Missing or skipped dependency.");
            }
            if (field.equals("dayId") && !linked.get("cultivationId").equals(proposed.get("cultivationId"))) {
                return row.reject("DAY_MISMATCH", "/dayId", "Day belongs to a different cultivation.");
            }
        }
        if (local != null && row.group.equals("days") && !local.get("cultivationId").equals(proposed.get("cultivationId"))) {
            return row.reject("DAY_MISMATCH", "/cultivationId", "Moving a day could invalidate existing sessions.");
        }
        if (proposed.equals(local)) {
            check(decision, "skip", "keepLocal");
            return row.skip("UNCHANGED");
        }
        List<String> notices = records.validate(row.group, proposed, state);
        if (local != null) {
            check(decision, "skip", "keepLocal", "acceptChanges");
            if (decision == null) {
                return new Item(row.group, row.id, row.path, "conflict", "LOCAL_DIFFERENCE",
                        "Compare the proposed record with the local version.", local, proposed, null);
            }
            if (!"acceptChanges".equals(decision)) return row.skip("KEPT_LOCAL");
        } else {
            var candidates = finder.candidates(row.group, proposed);
            if ("skip".equals(decision)) return row.skip("EXPLICIT_SKIP");
            if (candidates.isEmpty()) check(decision, "skip");
            else {
                check(decision, "skip", "create");
                if (decision == null) {
                    return new Item(row.group, row.id, row.path, "conflict", "POSSIBLE_DUPLICATE",
                            "Confirm a distinct record or link the canonical UUID and preview again.",
                            null, proposed, candidates);
                }
            }
        }
        notices.forEach(code -> warnings.add(new Warning(row.path, code)));
        return new Item(row.group, row.id, row.path, local == null ? "import" : "update",
                local == null ? "NEW" : "ACCEPTED_CHANGE", "Ready to apply.", local, proposed, null);
    }

    private static void check(String decision, String... allowed) {
        if (decision != null && !List.of(allowed).contains(decision)) {
            throw new DomainException(org.springframework.http.HttpStatus.CONFLICT,
                    "STALE_DECISION", "Decision does not match the current proposal.");
        }
    }
}
