package com.micultivo.cultivationapi.session.api;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record PatchSessionRequest(
        @Pattern(regexp = "(?Us).*\\S.*", message = "must not be blank")
        @Size(max = 255) String cultivation,
        @Pattern(regexp = "(?Us).*\\S.*", message = "must not be blank")
        @Size(max = 255) String activity,
        LocalDate date,
        @Positive Integer durationInMinutes,
        String notes) {
}
