package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ImportReport(String schemaVersion, String previewHash, boolean canConfirm, boolean committed,
                           Counts totals, Map<String, Counts> byCollection, List<Item> items,
                           List<Warning> warnings, ImportImpact impact) {
    public record Counts(int imported, int updated, int skipped, int rejected, int conflicts, int notApplied) {}
    public record Warning(String path, String code) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(String collection, String id, String path, String action, String code, String message,
                       ObjectNode local, ObjectNode proposed, List<String> candidates) {
        boolean writes() {
            return action.equals("import") || action.equals("update");
        }
    }

    private static Counts count(List<Item> items, boolean failed) {
        int added = 0, updated = 0, skipped = 0, rejected = 0, conflicts = 0;
        for (var item : items) {
            switch (item.action()) {
                case "import" -> added++;
                case "update" -> updated++;
                case "skip" -> skipped++;
                case "reject" -> rejected++;
                case "conflict" -> conflicts++;
                default -> throw new IllegalStateException("Unknown import action");
            }
        }
        return new Counts(failed ? 0 : added, failed ? 0 : updated, skipped, rejected, conflicts,
                failed ? added + updated : 0);
    }

    static ImportReport of(String hash, List<Item> items, List<Warning> warnings, ImportImpact impact,
                           boolean accepted, boolean confirm) {
        var counts = count(items, false);
        boolean valid = counts.rejected == 0 && counts.conflicts == 0 && (warnings.isEmpty() || accepted);
        return build(hash, items, warnings, impact, valid, confirm);
    }

    ImportReport rolledBack() {
        var notices = new java.util.ArrayList<>(warnings);
        notices.add(new Warning("", "IMPORT_ROLLED_BACK"));
        return build(previewHash, items, notices, impact, false, true);
    }

    private static ImportReport build(String hash, List<Item> items, List<Warning> warnings,
                                      ImportImpact impact, boolean valid, boolean confirm) {
        boolean failed = confirm && !valid;
        Map<String, Counts> groups = new LinkedHashMap<>();
        for (String group : ImportSchema.COLLECTIONS) {
            groups.put(group, count(items.stream().filter(i -> group.equals(i.collection())).toList(), failed));
        }
        return new ImportReport("1.0", hash, valid && !confirm, valid && confirm, count(items, failed),
                groups, items, warnings, impact);
    }
}
