package com.micultivo.cultivationapi.backup;

import com.micultivo.cultivationapi.domain.DomainException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BackupService {
    private final BackupStore store;
    private final BackupFormat format;
    private final BackupEvidence evidence;
    private final BackupValidator validator;
    private final Clock clock;
    private final AtomicReference<Preview> pending = new AtomicReference<>();

    BackupService(BackupStore store, BackupFormat format, BackupEvidence evidence, BackupValidator validator,
                  Clock clock) {
        this.store = store;
        this.format = format;
        this.evidence = evidence;
        this.validator = validator;
        this.clock = clock;
    }

    public record Download(byte[] content, String sha256) {}
    public record Preview(UUID token, Instant expiresAt, String sha256, Instant generatedAt, String timeZone,
                          BackupDocument.Counts counts) {}

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public Download export() {
        byte[] bytes = format.encode(store.snapshot(clock.instant()));
        validator.plan(format.decode(bytes));
        return new Download(bytes, evidence.register(bytes));
    }

    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public byte[] index() {
        return format.encode(store.index());
    }

    @Transactional(readOnly = true)
    public Preview preview(byte[] content) {
        BackupFormat.checkSize(content);
        store.requireEmpty(false);
        String hash = evidence.verify(content);
        var doc = validator.plan(format.decode(content)).document();
        var preview = new Preview(UUID.randomUUID(), clock.instant().plusSeconds(600), hash, doc.generatedAt(),
                doc.calendar().timeZone(), doc.counts());
        pending.set(preview);
        return preview;
    }

    @Transactional
    public BackupDocument.Counts confirm(byte[] content, UUID token) {
        BackupFormat.checkSize(content);
        store.requireEmpty(true);
        var preview = pending.get();
        if (preview == null || !preview.token().equals(token) || !clock.instant().isBefore(preview.expiresAt())
                || !preview.sha256().equals(evidence.verify(content)) || !pending.compareAndSet(preview, null)) {
            throw DomainException.conflict("Preview these exact bytes again before restoring.");
        }
        var plan = validator.plan(format.decode(content));
        store.restore(plan);
        return plan.document().counts();
    }
}
