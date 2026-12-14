package com.micultivo.cultivationapi.domain;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class RecordIdentities {
    private final JdbcTemplate jdbc;

    public RecordIdentities(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID register(String kind) {
        UUID id = UUID.randomUUID();
        register(id, kind);
        return id;
    }

    public void register(UUID id, String kind) {
        lockForRestore();
        jdbc.update("INSERT INTO record_identity (public_id, record_kind) VALUES (?, ?)", id, kind);
    }

    public void lockForRestore() {
        jdbc.queryForObject("SELECT singleton FROM restore_guard WHERE singleton=1 FOR UPDATE", Integer.class);
    }

    public long nextSessionId() {
        return jdbc.queryForObject("SELECT NEXT VALUE FOR session_local_id", Long.class);
    }

    public void retire(UUID id) {
        jdbc.update("UPDATE record_identity SET retired = TRUE WHERE public_id = ?", id);
    }
}
