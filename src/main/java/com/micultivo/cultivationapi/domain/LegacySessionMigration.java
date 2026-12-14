package com.micultivo.cultivationapi.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.SessionActivity;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** One-time conversion of the local session table, before the web server accepts traffic. */
@Component
public class LegacySessionMigration implements SmartInitializingSingleton {
    private static final Pattern ID_SUFFIX = Pattern.compile("(?m)^UUID - ([a-fA-F0-9-]{36})\\s*\\z");
    private static final Metadata LEGACY = new Metadata("legacy-api", null, null);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final EntityManager entities;
    private final RecordIdentities identities;
    private final ObjectMapper json;
    private final Validator validator;
    private final String historyFile;

    public LegacySessionMigration(JdbcTemplate jdbc, TransactionTemplate transactions, EntityManager entities,
                                  RecordIdentities identities, ObjectMapper json, Validator validator,
                                  @Value("${cultivation.migration.history:}") String historyFile) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.entities = entities;
        this.identities = identities;
        this.json = json;
        this.validator = validator;
        this.historyFile = historyFile;
    }

    @Override
    public void afterSingletonsInstantiated() {
        migrate(historyFile.isBlank() ? null : Path.of(historyFile));
    }

    public void migrate(Path file) {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM domain_migration WHERE revision = 1", Integer.class) != 0) return;
        boolean legacy = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM information_schema.tables
                  WHERE table_schema = CURRENT_SCHEMA AND table_name = 'CULTIVATION_SESSION')
                """, Boolean.class);
        if (!legacy || jdbc.queryForObject("SELECT COUNT(*) FROM cultivation_session", Long.class) == 0) {
            require(file == null, "Migration needs an existing legacy session table.");
            return;
        }
        require(jdbc.queryForObject("SELECT COUNT(*) FROM record_identity", Long.class) == 0,
                "The target already has data. Automatic migration is unsafe.");
        var history = readHistory(file);
        // H2 commits ALTER SEQUENCE implicitly. Do it before starting any data changes.
        long next = Math.addExact(jdbc.queryForObject("SELECT MAX(id) FROM cultivation_session", Long.class), 1);
        jdbc.execute("ALTER SEQUENCE session_local_id RESTART WITH " + next);
        transactions.executeWithoutResult(status -> convert(history));
    }

    private History readHistory(Path file) {
        if (file == null) return new History(List.of(), List.of(), List.of());
        try {
            var root = json.readTree(file.toFile());
            require(root != null && "1.0".equals(root.path("schemaVersion").asText()) && "full".equals(root.path("kind").asText())
                    && !root.has("calendar")
                    && root.path("cultivations").isArray() && root.path("days").isArray()
                    && root.path("sessions").isArray() && root.path("entries").isEmpty()
                    && root.path("references").isEmpty() && root.path("plannedRests").isEmpty(),
                    "Expected a normalized snapshot containing only the original session history.");
            return json.treeToValue(root, History.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read normalized migration history.", e);
        }
    }

    private void convert(History history) {
        var rows = jdbc.query("""
                SELECT id, cultivation, activity, session_date, duration_in_minutes, notes
                FROM cultivation_session ORDER BY id FOR UPDATE
                """, (rs, n) -> new LegacyRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getObject(4, LocalDate.class), rs.getInt(5), rs.getString(6)));

        Map<UUID, Cultivation> catalog = new HashMap<>();
        Map<String, Cultivation> byName = new HashMap<>();
        for (ObjectNode item : history.cultivations()) {
            UUID id = uuid(item);
            var profile = json.convertValue(item, Cultivation.Profile.class);
            var cultivation = new Cultivation(id, profile, metadata(item));
            require(!item.has("activePeriods"), "Legacy migration cannot establish historical activity periods.");
            require(byName.put(profile.name(), cultivation) == null, "Ambiguous cultivation name.");
            identities.register(id, "cultivation");
            entities.persist(cultivation);
            catalog.put(id, cultivation);
        }
        Map<UUID, PracticeDay> days = new HashMap<>();
        for (DayInput item : history.days()) {
            Cultivation owner = catalog.get(item.cultivationId());
            require(owner != null, "Day with unknown cultivation.");
            var day = new PracticeDay(item.id(), owner, item.number(), item.date(), item.journal(), item.notes(), item.meta());
            identities.register(day.id(), "day");
            entities.persist(day);
            days.put(day.id(), day);
        }
        Map<UUID, ObjectNode> sources = new HashMap<>();
        for (ObjectNode item : history.sessions()) {
            require(sources.put(uuid(item), item) == null, "Duplicate UUID in migration snapshot.");
        }

        for (LegacyRow row : rows) {
            var match = ID_SUFFIX.matcher(Objects.toString(row.notes(), ""));
            CultivationSession session;
            if (match.find()) {
                UUID id = UUID.fromString(match.group(1));
                ObjectNode source = sources.remove(id);
                require(source != null, "Missing matching UUID for session " + row.id()
                        + ". Supply the reviewed snapshot with cultivation.migration.history.");
                SessionDetails details = json.convertValue(source, SessionDetails.class);
                require(validator.validate(details).isEmpty(), "Invalid details for session " + row.id());
                Cultivation owner = catalog.get(details.cultivationId());
                require(owner != null, "Unknown session cultivation.");
                require(details.meta() != null, "Missing session provenance.");
                session = new CultivationSession(row.id(), id, owner, days.get(details.dayId()), details);
                require(row.matches(session), "Conflict with existing session " + row.id());
                identities.register(id, "session");
            } else {
                Cultivation owner = byName.computeIfAbsent(row.cultivation(), name -> {
                    var created = new Cultivation(identities.register("cultivation"), Cultivation.Profile.named(name), LEGACY);
                    entities.persist(created);
                    return created;
                });
                // Preserve unclassified legacy durations without labelling them as total or effective.
                var details = new SessionDetails(owner.id(), null, null, row.date(), null, null, null,
                        null, null, null, null, List.of(new SessionActivity(row.activity())), null, row.notes(), LEGACY);
                session = new CultivationSession(row.id(), identities.register("session"), owner, null, details);
            }
            session.preserveLegacy(row.minutes(), row.notes());
            entities.persist(session);
        }
        require(sources.isEmpty(), "Snapshot contains sessions absent from the local database.");
        entities.flush();
        entities.clear();
        for (LegacyRow row : rows) {
            CultivationSession saved = entities.find(CultivationSession.class, row.id());
            require(saved != null && row.matches(saved) && Objects.equals(row.notes(), saved.getNotes()),
                    "Failed to verify migrated session " + row.id());
        }
        jdbc.update("INSERT INTO domain_migration (revision, session_count) VALUES (1, ?)", rows.size());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static UUID uuid(ObjectNode item) {
        return UUID.fromString(item.required("id").asText());
    }

    private Metadata metadata(ObjectNode item) {
        return json.convertValue(item.required("meta"), Metadata.class);
    }

    private record History(List<ObjectNode> cultivations, List<DayInput> days, List<ObjectNode> sessions) {}
    private record DayInput(UUID id, UUID cultivationId, Integer number, LocalDate date,
                            Map<String, String> journal, String notes, Metadata meta) {}
    private record LegacyRow(long id, String cultivation, String activity, LocalDate date, int minutes, String notes) {
        boolean matches(CultivationSession session) {
            return cultivation.equals(session.getCultivation()) && activity.equals(session.getActivity())
                    && date.equals(session.getDate()) && Objects.equals(minutes, session.getDurationInMinutes());
        }
    }
}
