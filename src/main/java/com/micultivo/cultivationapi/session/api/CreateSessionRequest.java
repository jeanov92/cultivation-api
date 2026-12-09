package com.micultivo.cultivationapi.session.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateSessionRequest(
        @NotBlank @Size(max = 255) String cultivation,
        @NotBlank @Size(max = 255) String activity,
        @NotNull LocalDate date,
        @NotNull @Positive Integer durationInMinutes,
        String notes) {
}
