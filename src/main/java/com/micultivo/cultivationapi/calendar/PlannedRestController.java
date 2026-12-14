package com.micultivo.cultivationapi.calendar;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.micultivo.cultivationapi.domain.DomainException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v2/planned-rests")
public class PlannedRestController {
    private final RestService service;

    public PlannedRestController(RestService service) {
        this.service = service;
    }

    public record Request(@NotNull LocalDate targetDate, @NotBlank String scope, UUID cultivationId) {
        @JsonAnySetter
        public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unexpected field.");
        }
    }

    @PostMapping
    public ResponseEntity<PlannedRest.View> create(@Valid @RequestBody Request body,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 128) String key) {
        var result = service.plan(body.targetDate(), body.scope(), body.cultivationId(), key);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.plan());
    }

    @PostMapping("/{id}/cancel")
    public PlannedRest.View cancel(@PathVariable UUID id, @RequestBody(required = false) String body) {
        if (body != null && !body.isBlank()) {
            throw new DomainException("INVALID_BODY", "A cancellation does not accept a request body.");
        }
        return service.cancel(id);
    }

    @GetMapping
    public List<PlannedRest.View> list(@RequestParam(required = false) LocalDate from,
                                      @RequestParam(required = false) LocalDate through,
                                      @RequestParam(required = false) String scope,
                                      @RequestParam(required = false) UUID cultivationId) {
        return service.list(from, through, scope, cultivationId);
    }
}
