package com.micultivo.cultivationapi.calendar;

import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class PlannedRest {
    @Id private UUID id;
    @Version private Long version;
    private LocalDate targetDate;
    private Instant plannedAt;
    private Instant cancelledAt;
    private String timeZone;
    private String scope;
    private UUID cultivationId;
    private String requestKey;
    @JdbcTypeCode(SqlTypes.JSON) private Metadata meta;

    protected PlannedRest() {}

    public PlannedRest(UUID id, LocalDate date, UUID cultivationId, Instant now, ZoneId zone, String key) {
        this.id = id;
        this.targetDate = date;
        this.timeZone = zone.getId();
        checkDeadline(now);
        this.cultivationId = cultivationId;
        this.scope = cultivationId == null ? "global" : "cultivation";
        this.requestKey = key;
        this.plannedAt = now;
        this.meta = Metadata.manual();
    }

    public void cancel(Instant now) {
        if (cancelledAt != null) return;
        checkDeadline(now);
        if (now.isBefore(plannedAt)) {
            throw DomainException.conflict("Cancellation cannot precede the plan.");
        }
        cancelledAt = now;
    }

    public static PlannedRest restore(View source) {
        var plan = new PlannedRest(source.id(), source.targetDate(), source.cultivationId(),
                source.plannedAt(), ZoneId.of(source.timeZone()), "restored-" + source.id());
        if (!plan.scope.equals(source.scope())) {
            throw new DomainException("INVALID_SCOPE", "Rest scope and cultivation do not match.");
        }
        plan.meta = source.meta();
        if (source.cancelledAt() != null) plan.cancel(source.cancelledAt());
        return plan;
    }

    private void checkDeadline(Instant now) {
        if (now.atZone(ZoneId.of(timeZone)).toLocalDate().isAfter(targetDate)) {
            throw new DomainException("RETROACTIVE_REST", "The target day has already ended.");
        }
    }

    public record View(UUID id, Metadata meta, LocalDate targetDate, Instant plannedAt, Instant cancelledAt,
                       String timeZone, String scope, UUID cultivationId) {}

    public View view() {
        return new View(id, meta, targetDate, plannedAt, cancelledAt, timeZone, scope, cultivationId);
    }
}
