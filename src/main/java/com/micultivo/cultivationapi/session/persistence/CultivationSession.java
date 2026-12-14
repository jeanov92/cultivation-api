package com.micultivo.cultivationapi.session.persistence;

import com.micultivo.cultivationapi.cultivation.Cultivation;
import com.micultivo.cultivationapi.cultivation.PracticeDay;
import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import com.micultivo.cultivationapi.session.api.SessionDetails;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "practice_session")
public class CultivationSession {
    @Id private Long id;
    @Version private Long version;
    private UUID publicId;
    @ManyToOne(optional = false) private Cultivation cultivation;
    @ManyToOne @JoinColumn(name = "day_id") private PracticeDay day;
    @Column(name = "session_date") private LocalDate date;
    private String status;
    @Embedded private SessionTime time;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> minuteSources;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> journal;
    @JdbcTypeCode(SqlTypes.JSON) private Metadata meta;
    @Lob private String notes;
    @ElementCollection
    @CollectionTable(name = "session_activity", joinColumns = @JoinColumn(name = "session_id"))
    @OrderColumn(name = "position_index")
    private List<SessionActivity> activities = new ArrayList<>();

    // Retain the original projection separately when recovering structured history.
    @Lob private String legacyNotes;
    private Integer legacyMinutes;

    protected CultivationSession() {}

    public CultivationSession(long id, UUID publicId, Cultivation cultivation, PracticeDay day,
                              SessionDetails details) {
        this.id = id;
        this.publicId = publicId;
        replace(cultivation, day, details);
    }

    public void preserveLegacy(Integer minutes, String originalNotes) {
        legacyMinutes = minutes;
        legacyNotes = originalNotes;
    }

    public void replace(Cultivation cultivation, PracticeDay day, SessionDetails details) {
        if (!cultivation.id().equals(details.cultivationId())
                || !Objects.equals(day == null ? null : day.id(), details.dayId())
                || day != null && !day.cultivation().id().equals(cultivation.id())) {
            throw new DomainException("DAY_MISMATCH", "The day must belong to the session's cultivation.");
        }
        if (details.status() != null && !List.of("completed", "planned").contains(details.status())) {
            throw new DomainException("INVALID_STATUS", "Unknown session status.");
        }
        SessionTime next = details.time();
        LocalDate startDate = next.validate(details.date());
        if (startDate == null && next.endedAt() == null && next.totalMinutes() == null
                && next.effectiveMinutes() == null && (details.activities() == null || details.activities().isEmpty())
                && (details.notes() == null || details.notes().isBlank())
                && (details.journal() == null || details.journal().isEmpty())) {
            throw new DomainException("EMPTY_SESSION", "Provide at least one session detail.");
        }
        if (!Objects.equals(notes, details.notes())) legacyNotes = null;
        if (!Objects.equals(time().totalMinutes(), next.totalMinutes())
                || !Objects.equals(time().effectiveMinutes(), next.effectiveMinutes())) {
            legacyMinutes = null;
        }
        meta = details.meta() == null ? Metadata.manual() : details.meta();
        next.intervalWarning(meta);
        this.cultivation = cultivation;
        this.day = day;
        date = startDate;
        status = details.status();
        time = next;
        minuteSources = details.minuteSources();
        journal = details.journal();
        notes = details.notes();
        activities.clear();
        if (details.activities() != null) activities.addAll(details.activities());
    }

    public void editLegacy(Cultivation target, String activity, LocalDate newDate, Integer minutes, String newNotes) {
        boolean changeCultivation = !target.id().equals(cultivation.id());
        boolean changeActivity = activity != null && !activity.equals(getActivity());
        boolean changeDate = newDate != null && !newDate.equals(date);
        boolean changeTime = minutes != null && !minutes.equals(getDurationInMinutes());
        boolean changeNotes = newNotes != null && !newNotes.isBlank() && !newNotes.equals(getNotes());
        if ((changeDate || changeTime || changeActivity || changeCultivation || changeNotes)
                && (meta.quality() != null || meta.reference() != null)) {
            throw DomainException.conflict("Review provenance before editing through /api/v2/sessions.");
        }
        if ((changeCultivation && day != null) || (changeActivity && !simpleActivity())
                || (changeDate && (day != null || time().startedAt() != null))
                || (changeTime && (time().breakMinutes() != null || time().effectiveMinutes() != null
                || time().startedAt() != null || legacyMinutes != null || minuteSources != null))) {
            throw DomainException.conflict("Edit the structured session through /api/v2/sessions.");
        }
        cultivation = target;
        if (changeActivity) {
            activities.clear();
            activities.add(new SessionActivity(activity));
        }
        if (changeDate) date = newDate;
        if (changeTime) time = new SessionTime(minutes, null, null, null, null, null);
        if (changeNotes) {
            if (legacyNotes != null && !Objects.equals(legacyNotes, notes)) {
                throw DomainException.conflict("Change structured notes through /api/v2/sessions.");
            }
            notes = newNotes;
            legacyNotes = null;
        }
    }

    private boolean simpleActivity() {
        return activities.size() == 1 && activities.getFirst().isNameOnly() && "legacy-api".equals(meta.source());
    }

    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        String interval = time().intervalWarning(meta);
        if (interval != null) warnings.add(interval);
        if (day != null && day.date() != null && date != null && !day.date().equals(date)) {
            warnings.add("DAY_DATE_MISMATCH");
        }
        Integer effective = time().resolvedEffectiveMinutes();
        if (effective != null && activities.stream().map(SessionActivity::effectiveMinutes)
                .filter(Objects::nonNull).mapToLong(Integer::longValue).sum() > effective) {
            warnings.add("ACTIVITIES_EXCEED_EFFECTIVE");
        }
        if (legacyMinutes != null && time().totalMinutes() == null && time().effectiveMinutes() == null) {
            warnings.add("UNCLASSIFIED_LEGACY_DURATION");
        }
        return warnings;
    }

    public SessionDetails details() {
        SessionTime t = time();
        return new SessionDetails(cultivation.id(), day == null ? null : day.id(), status, date,
                t.startedAt(), t.endedAt(), t.timeZone(), t.totalMinutes(), t.breakMinutes(),
                t.effectiveMinutes(), minuteSources, activities.isEmpty() ? null : List.copyOf(activities), journal, notes, meta);
    }

    public boolean legacyCompatible() {
        return date != null && !getActivity().isBlank() && getDurationInMinutes() != null
                && getDurationInMinutes() > 0 && !"planned".equals(status);
    }

    public Long getId() { return id; }
    public UUID publicId() { return publicId; }
    public Long version() { return version; }
    public Metadata meta() { return meta; }
    public Cultivation cultivation() { return cultivation; }
    public String getCultivation() { return cultivation.name(); }
    public String getActivity() {
        return activities.stream().map(SessionActivity::name).collect(Collectors.joining(" + "));
    }
    public LocalDate getDate() { return date; }
    public SessionTime time() {
        return time == null ? new SessionTime(null, null, null, null, null, null) : time;
    }
    public Integer getDurationInMinutes() {
        if (legacyMinutes != null) return legacyMinutes;
        return time().totalMinutes() != null ? time().totalMinutes() : time().effectiveMinutes();
    }
    public String getNotes() { return legacyNotes != null ? legacyNotes : notes; }
}
