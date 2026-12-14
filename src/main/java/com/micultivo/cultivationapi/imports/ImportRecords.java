package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micultivo.cultivationapi.backup.BackupFormat;
import com.micultivo.cultivationapi.backup.BackupStore;
import com.micultivo.cultivationapi.cultivation.CatalogService.DayInput;
import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import com.micultivo.cultivationapi.session.persistence.CultivationSession;
import com.micultivo.cultivationapi.session.persistence.CultivationSessionRepository;
import com.micultivo.cultivationapi.session.persistence.SessionTime;
import com.micultivo.cultivationapi.statistics.PracticeStatistics;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class ImportRecords {
    private final BackupFormat format;
    private final BackupStore store;
    private final Validator validator;
    private final EntityManager entities;
    private final RecordIdentities identities;
    private final CultivationSessionRepository sessions;
    private final JdbcTemplate jdbc;
    private final boolean legacyCompatibility;

    ImportRecords(BackupFormat format, BackupStore store, Validator validator, EntityManager entities,
                  RecordIdentities identities, CultivationSessionRepository sessions, JdbcTemplate jdbc,
                  @Value("${cultivation.legacy-compatibility:true}") boolean legacyCompatibility) {
        this.format = format;
        this.store = store;
        this.validator = validator;
        this.entities = entities;
        this.identities = identities;
        this.sessions = sessions;
        this.jdbc = jdbc;
        this.legacyCompatibility = legacyCompatibility;
    }

    private Metadata metadata(ObjectNode row) {
        return format.readFields((ObjectNode) row.get("meta"), Metadata.class);
    }

    private Cultivation cultivation(UUID id, ObjectNode row) {
        var profile = format.readFields(row, Cultivation.Profile.class, "id", "meta", "activePeriods");
        return new Cultivation(id, profile, metadata(row));
    }

    private PracticeDay day(UUID id, ObjectNode row, Cultivation owner) {
        var input = format.readFields(row, DayInput.class, "id", "meta");
        return new PracticeDay(id, owner, input.number(), input.date(), input.journal(), input.notes(), metadata(row));
    }

    private SessionDetails details(ObjectNode row) {
        var details = format.readFields(row, SessionDetails.class, "id");
        if (!validator.validate(details).isEmpty()) throw new DomainException("INVALID_SESSION", "Invalid session fields.");
        return details;
    }

    List<String> validate(String group, ObjectNode row, ImportState state) {
        var warnings = new ArrayList<String>();
        UUID id = UUID.fromString(row.get("id").asText());
        var quality = metadata(row).quality();
        if (quality != null) {
            for (String pointer : quality.keySet()) {
                if (pointer.startsWith("/meta/") || Set.of("/id", "/dayId", "/cultivationId").contains(pointer)
                        || !row.at(pointer).isValueNode()) {
                    throw new DomainException("INVALID_QUALITY", "Precision must refer to an existing scalar field.");
                }
            }
            if (quality.containsValue("inferred")) warnings.add("INFERRED_VALUE");
        }
        if (group.equals("cultivations")) cultivation(id, row);
        if (group.equals("days") || group.equals("sessions")) {
            String ownerId = row.get("cultivationId").asText();
            var owner = cultivation(UUID.fromString(ownerId), state.group("cultivations").get(ownerId));
            if (group.equals("days")) day(id, row, owner);
            else {
                var data = details(row);
                var linked = data.dayId() == null ? null : day(data.dayId(), state.group("days").get(data.dayId().toString()), owner);
                var session = new CultivationSession(0, id, owner, linked, data);
                warnings.addAll(session.warnings());
                if (data.status() == null) warnings.add("UNKNOWN_STATUS");
                if (data.date() == null) warnings.add("UNKNOWN_DATE");
                if (data.totalMinutes() == null) warnings.add("UNKNOWN_TOTAL");
                if (data.startedAt() != null && SessionTime.startInstant(data.startedAt(), data.timeZone()) == null) {
                    warnings.add("LOCAL_START_ONLY");
                }
                var date = PracticeStatistics.calendarDate(row, state.zone);
                if (date != null && "completed".equals(data.status()) && date.isAfter(state.today)) {
                    warnings.add("FUTURE_COMPLETED_SESSION");
                }
                if (legacyCompatibility && !session.legacyCompatible()) {
                    throw new DomainException("LEGACY_UI_INCOMPATIBLE", "The current UI cannot display this session.");
                }
            }
        }
        if (group.equals("references") && row.has("from") && row.has("through")
                && LocalDate.parse(row.get("from").asText()).isAfter(LocalDate.parse(row.get("through").asText()))) {
            throw new DomainException("INVALID_RANGE", "Reference start must not exceed its end.");
        }
        return warnings;
    }

    void apply(List<ImportReport.Item> items) {
        // The planner traverses collections in dependency order.
        boolean flushedParents = false;
        for (var item : items) {
            if (!item.writes()) continue;
            boolean create = item.action().equals("import");
            var row = item.proposed();
            UUID id = UUID.fromString(item.id());
            switch (item.collection()) {
                case "cultivations" -> {
                    var source = cultivation(id, row);
                    if (create) {
                        identities.register(id, "cultivation");
                        entities.persist(source);
                    } else entities.find(Cultivation.class, id).updateProfile(source.profile(), source.meta());
                }
                case "days" -> {
                    var owner = entities.find(Cultivation.class, UUID.fromString(row.get("cultivationId").asText()));
                    var source = day(id, row, owner);
                    if (create) {
                        identities.register(id, "day");
                        entities.persist(source);
                    } else entities.find(PracticeDay.class, id).updateDetails(source);
                }
                case "sessions" -> {
                    var data = details(row);
                    var owner = entities.find(Cultivation.class, data.cultivationId());
                    var day = data.dayId() == null ? null : entities.find(PracticeDay.class, data.dayId());
                    if (create) {
                        identities.register(id, "session");
                        entities.persist(new CultivationSession(identities.nextSessionId(), id, owner, day, data));
                    } else sessions.findByPublicId(id).orElseThrow().replace(owner, day, data);
                }
                case "entries", "references" -> {
                    if (!flushedParents) {
                        entities.flush();
                        flushedParents = true;
                    }
                    if (create) store.storeItem(item.collection().equals("entries") ? "entry" : "reference", row);
                    else {
                        UUID owner = row.has("cultivationId") ? UUID.fromString(row.get("cultivationId").asText()) : null;
                        int count = jdbc.update("UPDATE journal_item SET cultivation_id=?, content=? WHERE id=?",
                                owner, row.toString(), id);
                        if (count != 1) throw DomainException.conflict("Missing journal item.");
                    }
                }
                default -> throw DomainException.conflict("Protected records cannot be imported.");
            }
        }
        entities.flush();
        entities.clear();
    }
}
