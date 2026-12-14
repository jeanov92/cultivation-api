package com.micultivo.cultivationapi.cultivation;

import com.micultivo.cultivationapi.domain.DomainException;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDate;

@Embeddable
public record ActivePeriod(@Column(name = "active_from") LocalDate from,
                           @Column(name = "active_until") LocalDate until) {
    public ActivePeriod {
        if (from == null || (until != null && !until.isAfter(from))) {
            throw new DomainException("INVALID_PERIOD", "An active period must contain at least one day.");
        }
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(from) && (until == null || date.isBefore(until));
    }
}
