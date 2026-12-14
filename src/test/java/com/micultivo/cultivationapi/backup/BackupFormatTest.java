package com.micultivo.cultivationapi.backup;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.micultivo.cultivationapi.domain.DomainException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackupFormatTest {
    @Test
    void trustsOnlyExactBytesRecordedByTheLocalApplication(@TempDir Path dir) throws Exception {
        var evidence = new BackupEvidence(dir.resolve("private").toString());
        byte[] bytes = "abc".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> evidence.verify(bytes)).isInstanceOf(DomainException.class);
        String hash = evidence.register(bytes);
        assertThat(hash).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(evidence.register(bytes)).isEqualTo(hash);
        assertThat(evidence.verify(bytes)).isEqualTo(hash);
        assertThatThrownBy(() -> evidence.verify("abc ".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DomainException.class);
        Files.writeString(dir.resolve("private").resolve(hash + ".sha256"), "0".repeat(64));
        assertThatThrownBy(() -> evidence.verify(bytes)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> evidence.register(bytes)).isInstanceOf(DomainException.class);
    }

    @Test
    void rejectsOversizeDuplicateKeysAndTrailingDocuments() {
        var format = new BackupFormat(new ObjectMapper().findAndRegisterModules());
        assertThatThrownBy(() -> format.decode(new byte[BackupFormat.MAX_BYTES + 1]))
                .isInstanceOf(DomainException.class).hasMessageContaining("10 MiB");
        for (String text : new String[]{"{\"kind\":\"backup\",\"kind\":\"backup\"}", "{} {}", "null"}) {
            assertThatThrownBy(() -> format.decode(text.getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(DomainException.class);
        }
    }
}
