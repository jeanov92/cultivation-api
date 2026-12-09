package com.micultivo.cultivationapi.session.api;

import java.time.LocalDate;

public record SessionResponse(Long id, String cultivation, String activity, LocalDate date,
                              Integer durationInMinutes, String notes) {
}
