package com.micultivo.cultivationapi.imports;

import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api/imports", consumes = MediaType.APPLICATION_JSON_VALUE)
public class ImportController {
    private final ImportInput input;
    private final ImportService service;

    public ImportController(ImportInput input, ImportService service) {
        this.input = input;
        this.service = service;
    }

    @PostMapping("/preview")
    public ResponseEntity<ImportReport> preview(InputStream body) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.preview(input.request(body, false)));
    }

    @PostMapping("/confirm")
    public ResponseEntity<ImportReport> confirm(InputStream body) throws IOException {
        var result = service.confirm(input.request(body, true));
        return ResponseEntity.status(result.committed() ? 200 : 422).cacheControl(CacheControl.noStore()).body(result);
    }

    @ExceptionHandler(ImportService.WriteFailure.class)
    ResponseEntity<ImportReport> rolledBack(ImportService.WriteFailure failure) {
        return ResponseEntity.internalServerError().cacheControl(CacheControl.noStore()).body(failure.report);
    }
}
