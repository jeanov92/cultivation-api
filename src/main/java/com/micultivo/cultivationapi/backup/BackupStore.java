package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.calendar.PlannedRest;
import com.micultivo.cultivationapi.calendar.PracticeCalendar;
import com.micultivo.cultivationapi.cultivation.CatalogService;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BackupStore {
    private final JdbcTemplate jdbc;
    private final EntityManager entities;
    private final PracticeCalendar calendar;
    private final CatalogService catalog;
    private final RecordIdentities identities;
    private final BackupFormat format;

    BackupStore(JdbcTemplate jdbc, EntityManager entities, PracticeCalendar calendar,
                CatalogService catalog, RecordIdentities identities, BackupFormat format) {
        this.jdbc = jdbc;
        this.entities = entities;
        this.calendar = calendar;
        this.catalog = catalog;
        this.identities = identities;
        this.format = format;
    }

    BackupDocument snapshot(Instant generatedAt) {
        return snapshot(generatedAt, calendar.settings());
    }

    public BackupDocument importState() {
        return snapshot(Instant.EPOCH, calendar.settingsIfConfigured());
    }

    public BackupDocument statisticsState() {
        return snapshot(Instant.EPOCH, calendar.settings(), true);
    }

    private BackupDocument snapshot(Instant generatedAt, PracticeCalendar.Settings settings) {
        return snapshot(generatedAt, settings, false);
    }

    private BackupDocument snapshot(Instant generatedAt, PracticeCalendar.Settings settings, boolean statisticsOnly) {
        var cultivations = catalog.list(null).stream().map(c -> {
            var node = format.object(c);
            if (c.activePeriods().isEmpty()) node.remove("activePeriods");
            return node;
        }).toList();
        var days = catalog.days(null).stream().map(format::object).toList();
        var sessions = sessions().stream().map(session -> {
            if (!statisticsOnly && session.warnings().contains("UNCLASSIFIED_LEGACY_DURATION")) {
                throw DomainException.conflict("Classify legacy durations before exporting a complete backup.");
            }
            return format.object(session.details()).put("id", session.publicId().toString());
        }).toList();
        var rests = entities.createQuery("select r from PlannedRest r", PlannedRest.class)
                .getResultList().stream().map(r -> format.object(r.view())).toList();
        var retired = jdbc.query("SELECT public_id FROM record_identity WHERE retired",
                (rs, n) -> rs.getObject(1, UUID.class));
        var document = new BackupDocument("1.0", "backup", BackupDocument.PRODUCER, generatedAt, settings,
                cultivations, days, sessions, items("entry"), items("reference"), rests, retired).ordered();
        var counts = document.counts();
        int expected = counts.cultivations() + counts.days() + counts.sessions() + counts.entries()
                + counts.references() + counts.plannedRests() + counts.retiredIds();
        if (jdbc.queryForObject("SELECT COUNT(*) FROM record_identity", Long.class) != expected) {
            throw DomainException.conflict("Inconsistent identity registry.");
        }
        return document;
    }

    private List<CultivationSession> sessions() {
        return entities.createQuery("select s from CultivationSession s", CultivationSession.class).getResultList();
    }

    private List<ObjectNode> items(String kind) {
        return jdbc.query("SELECT content FROM journal_item WHERE item_kind=?",
                (rs, n) -> format.storedItem(rs.getString(1)), kind);
    }

    ObjectNode index() {
        var result = format.object(java.util.Map.of("indexVersion", "1.0"));
        var cultivations = result.putArray("cultivations");
        catalog.list(null).stream().sorted(Comparator.comparing(c -> c.id().toString())).forEach(c ->
                cultivations.addObject().put("id", c.id().toString()).put("name", c.profile().name()));
        var days = result.putArray("days");
        catalog.days(null).stream().sorted(Comparator.comparing(d -> d.id().toString())).forEach(d ->
                days.add(format.object(d).retain("id", "cultivationId", "date", "number")));
        var records = result.putArray("sessions");
        sessions().stream().sorted(Comparator.comparing(s -> s.publicId().toString())).forEach(s -> {
            var details = s.details();
            ObjectNode item = format.object(details).retain("cultivationId", "dayId", "date");
            item.put("id", s.publicId().toString());
            if (details.activities() != null) {
                var names = item.putArray("activityNames");
                details.activities().forEach(a -> names.add(a.name()));
            }
            records.add(item);
        });
        return result;
    }

    void requireEmpty(boolean lock) {
        if (lock) identities.lockForRestore();
        // All personal rows depend on an identity, except the calendar and the frozen v1 table.
        boolean exists = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM record_identity) OR EXISTS(SELECT 1 FROM cultivation_calendar)
                """, Boolean.class);
        boolean legacy = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM information_schema.tables
                WHERE table_schema=CURRENT_SCHEMA AND table_name='CULTIVATION_SESSION')
                """, Boolean.class);
        if (exists || legacy && jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM cultivation_session)", Boolean.class)) {
            throw new DomainException(HttpStatus.CONFLICT, "RESTORE_TARGET_NOT_EMPTY", "Restore requires an empty database.");
        }
    }

    void restore(RestorePlan plan) {
        var doc = plan.document();
        calendar.configure(doc.calendar());
        plan.cultivations().forEach((id, cultivation) -> {
            identities.register(id, "cultivation");
            entities.persist(cultivation);
        });
        entities.flush();
        for (var rest : plan.plans()) {
            identities.register(rest.view().id(), "rest");
            entities.persist(rest);
        }
        plan.days().forEach((id, day) -> {
            identities.register(id, "day");
            entities.persist(day);
        });
        plan.sessions().forEach((id, details) -> {
            identities.register(id, "session");
            entities.persist(plan.session(identities.nextSessionId(), id, details));
        });
        doc.entries().forEach(node -> storeItem("entry", node));
        doc.references().forEach(node -> storeItem("reference", node));
        doc.retiredIds().forEach(id -> {
            identities.register(id, "retired");
            identities.retire(id);
        });
        entities.flush();
        entities.clear();
        if (!doc.equals(snapshot(doc.generatedAt()))) {
            throw DomainException.conflict("Restored data differs from the backup. Restoration rolled back.");
        }
    }

    public void storeItem(String kind, ObjectNode item) {
        UUID id = UUID.fromString(item.required("id").asText());
        UUID owner = item.has("cultivationId") ? UUID.fromString(item.get("cultivationId").asText()) : null;
        identities.register(id, kind);
        jdbc.update("INSERT INTO journal_item(id,cultivation_id,item_kind,content) VALUES(?,?,?,?)",
                id, owner, kind, item.toString());
    }
}
