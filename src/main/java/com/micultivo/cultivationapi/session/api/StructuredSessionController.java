package com.micultivo.cultivationapi.session.api;

import com.micultivo.cultivationapi.session.service.StructuredSessionService;
import com.micultivo.cultivationapi.session.service.StructuredSessionService.View;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2/sessions")
public class StructuredSessionController {
    private final StructuredSessionService service;

    public StructuredSessionController(StructuredSessionService service) {
        this.service = service;
    }

    @GetMapping
    public List<View> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public View get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public View create(@Valid @RequestBody SessionDetails details) {
        return service.create(details);
    }

    @PutMapping("/{id}")
    public View replace(@PathVariable UUID id, @RequestParam long version, @Valid @RequestBody SessionDetails details) {
        return service.replace(id, version, details);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @RequestParam long version) {
        service.delete(id, version);
    }
}
