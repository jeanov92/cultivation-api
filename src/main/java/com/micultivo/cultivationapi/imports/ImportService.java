package com.micultivo.cultivationapi.imports;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.micultivo.cultivationapi.backup.BackupStore;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.RecordIdentities;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportService {
    private final BackupStore store;
    private final RecordIdentities identities;
    private final ImportPlanner planner;
    private final ImportRecords records;
    private final ImportSchema schema;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final UUID instance = UUID.randomUUID();

    ImportService(BackupStore store, RecordIdentities identities, ImportPlanner planner, ImportRecords records,
                  ImportSchema schema, ObjectMapper mapper, JdbcTemplate jdbc, Clock clock) {
        this.store = store;
        this.identities = identities;
        this.planner = planner;
        this.records = records;
        this.schema = schema;
        this.json = mapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public ImportReport preview(ImportInput.Request request) {
        return process(request, false);
    }

    @Transactional
    public ImportReport confirm(ImportInput.Request request) {
        identities.lockForRestore();
        return process(request, true);
    }

    static class WriteFailure extends RuntimeException {
        final ImportReport report;

        WriteFailure(ImportReport report, RuntimeException cause) {
            super("Import rolled back.", cause);
            this.report = report.rolledBack();
        }
    }

    private ImportReport process(ImportInput.Request request, boolean confirm) {
        schema.envelope(request.document());
        var snapshot = store.importState();
        var state = new ImportState(snapshot, clock);
        var versions = jdbc.queryForList("""
                SELECT id, version FROM cultivation UNION ALL
                SELECT id, version FROM practice_day UNION ALL
                SELECT public_id, version FROM practice_session UNION ALL
                SELECT id, version FROM planned_rest ORDER BY 1
                """);
        String hash = fingerprint(List.of(instance, request.document(), snapshot, versions, String.valueOf(state.today)));
        if (confirm && !hash.equals(request.previewHash())) {
            throw DomainException.conflict("The file, local data or calendar day changed. Preview again.");
        }
        var report = planner.plan(request, state, hash, confirm);
        if (report.committed() && report.items().stream().anyMatch(ImportReport.Item::writes)) {
            try {
                records.apply(report.items());
                var saved = new ImportState(store.importState(), clock);
                if (!state.rows.equals(saved.rows) || !java.util.Objects.equals(state.today, saved.today)) {
                    throw DomainException.conflict("Import verification failed. No changes were saved.");
                }
            } catch (DataAccessException | jakarta.persistence.PersistenceException failure) {
                throw new WriteFailure(report, failure);
            }
        }
        return report;
    }

    private String fingerprint(Object input) {
        try {
            Object canonical = json.convertValue(input, Object.class);
            byte[] bytes = json.writeValueAsBytes(canonical);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot fingerprint the preview.", e);
        }
    }
}
