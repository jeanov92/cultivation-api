package com.micultivo.cultivationapi.backup;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v2/backups")
public class BackupController {
    private final BackupService service;

    public BackupController(BackupService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<byte[]> export() {
        var file = service.export();
        return download("mi-cultivo-backup.json").header("X-Backup-SHA256", file.sha256()).body(file.content());
    }

    @GetMapping("/index")
    public ResponseEntity<byte[]> index() {
        return download("mi-cultivo-index.json").body(service.index());
    }

    @PostMapping(value = "/restore/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BackupService.Preview> preview(InputStream input) throws IOException {
        var preview = service.preview(input.readNBytes(BackupFormat.MAX_BYTES + 1));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preview);
    }

    @PostMapping(value = "/restore/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    public BackupDocument.Counts confirm(@RequestHeader("X-Restore-Token") UUID token, InputStream input)
            throws IOException {
        return service.confirm(input.readNBytes(BackupFormat.MAX_BYTES + 1), token);
    }

    private ResponseEntity.BodyBuilder download(String filename) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
    }
}
