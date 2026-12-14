package com.micultivo.cultivationapi.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class LegacyMigrationIntegrationTest {
    private final JdbcTemplate jdbc;
    private final LegacySessionMigration migration;

    @Autowired
    LegacyMigrationIntegrationTest(JdbcTemplate jdbc, LegacySessionMigration migration) {
        this.jdbc = jdbc;
        this.migration = migration;
    }

    @Test
    void rollsBackConflictThenMigratesOnceAndPreservesTheNextId(@TempDir Path dir) throws IOException {
        jdbc.execute("""
                CREATE TABLE cultivation_session (id BIGINT PRIMARY KEY, cultivation VARCHAR(255),
                activity VARCHAR(255), session_date DATE, duration_in_minutes INTEGER, notes CLOB)
                """);
        String id = "6486616c-7950-40be-a5cf-619aa84db5b7";
        jdbc.update("INSERT INTO cultivation_session VALUES (7,'Study','Read','2026-01-01',15,'Local notes')");
        jdbc.update("INSERT INTO cultivation_session VALUES (9,'Study','Read + Code','2026-01-01',30,?)", "UUID - " + id);
        Path snapshot = dir.resolve("history.json");
        String history = """
                {"schemaVersion":"1.0","kind":"full","entries":[],"references":[],
                "cultivations":[{"id":"cc1d60ca-e1b1-461e-a709-19fde49a8d73","name":"Study","meta":{"source":"test"}}],
                "days":[],"sessions":[{"id":"%s","cultivationId":"cc1d60ca-e1b1-461e-a709-19fde49a8d73",
                "meta":{"source":"test"},"date":"2026-01-01","totalMinutes":30,"breakMinutes":5,
                "activities":[{"name":"Read"},{"name":"Code","helpLevel":0,"tools":["Editor"]}]}]}
                """.formatted(id);
        Files.writeString(snapshot, history.replace("30,", "31,"));
        assertThatThrownBy(() -> migration.migrate(snapshot)).hasMessageContaining("Conflict");
        assertThat(count("record_identity")).isZero();
        assertThat(count("practice_session")).isZero();
        assertThat(count("domain_migration")).isZero();
        Files.writeString(snapshot, history);
        migration.migrate(snapshot);
        migration.migrate(null);
        assertThat(count("cultivation_session")).isEqualTo(2);
        assertThat(count("cultivation")).isOne();
        assertThat(count("session_activity")).isEqualTo(3);
        assertThat(count("practice_session")).isEqualTo(2);
        assertThat(count("domain_migration")).isOne();
        assertThat(jdbc.queryForObject("SELECT NEXT VALUE FOR session_local_id", Long.class)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT public_id FROM practice_session WHERE id=9", String.class)).isEqualTo(id);
        assertThat(jdbc.queryForObject("SELECT legacy_minutes FROM practice_session WHERE id=7", Integer.class)).isEqualTo(15);
        assertThat(jdbc.queryForObject("SELECT effective_minutes FROM practice_session WHERE id=7", Integer.class)).isNull();
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
