package com.micultivo.cultivationapi.cultivation;

import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Lob;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Version;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class Cultivation {
    @Id private UUID id;
    @Version private Long version;
    private String name;
    @Lob private String description;
    @Lob private String purpose;
    private LocalDate createdOn;
    @JdbcTypeCode(SqlTypes.JSON) private List<String> goals;
    @JdbcTypeCode(SqlTypes.JSON) private List<String> preferences;
    @JdbcTypeCode(SqlTypes.JSON) private List<String> commitments;
    @Lob private String notes;
    @JdbcTypeCode(SqlTypes.JSON) private Metadata meta;

    @ElementCollection
    @CollectionTable(name = "active_period", joinColumns = @JoinColumn(name = "cultivation_id"))
    @OrderColumn(name = "position_index")
    private List<ActivePeriod> activePeriods = new ArrayList<>();

    protected Cultivation() {}

    public Cultivation(UUID id, Profile profile, Metadata meta) {
        this.id = id;
        this.meta = meta;
        edit(profile);
        if (name == null) {
            throw new DomainException("NAME_REQUIRED", "A cultivation needs a name.");
        }
    }

    public void edit(Profile profile) {
        if (profile.name() != null) {
            if (profile.name().isBlank() || profile.name().length() > 255) {
                throw new DomainException("INVALID_NAME", "Invalid cultivation name.");
            }
            name = profile.name();
        }
        if (profile.description() != null) description = profile.description();
        if (profile.purpose() != null) purpose = profile.purpose();
        if (profile.createdOn() != null) createdOn = profile.createdOn();
        if (profile.goals() != null) goals = List.copyOf(profile.goals());
        if (profile.preferences() != null) preferences = List.copyOf(profile.preferences());
        if (profile.commitments() != null) commitments = List.copyOf(profile.commitments());
        if (profile.notes() != null) notes = profile.notes();
    }

    public void updateProfile(Profile profile, Metadata metadata) {
        edit(profile);
        this.meta = metadata;
    }

    public void activate(LocalDate from) {
        if (!activePeriods.isEmpty()) {
            LocalDate end = activePeriods.getLast().until();
            if (end == null || from.isBefore(end)) {
                throw DomainException.conflict("The active periods overlap.");
            }
        }
        activePeriods.add(new ActivePeriod(from, null));
    }

    public void pause(LocalDate until) {
        if (activePeriods.isEmpty() || activePeriods.getLast().until() != null) {
            throw DomainException.conflict("There is no open period to close.");
        }
        activePeriods.set(activePeriods.size() - 1, new ActivePeriod(activePeriods.getLast().from(), until));
    }

    public boolean activeOn(LocalDate date) {
        return activePeriods.stream().anyMatch(period -> period.contains(date));
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public Metadata meta() { return meta; }
    public List<ActivePeriod> periods() { return List.copyOf(activePeriods); }
    public Profile profile() {
        return new Profile(name, description, purpose, createdOn, goals, preferences, commitments, notes);
    }

    public record Profile(@Size(max = 255) String name, String description, String purpose, LocalDate createdOn,
                          List<@NotBlank String> goals, List<@NotBlank String> preferences,
                          List<@NotBlank String> commitments, String notes) {
        public static Profile named(String name) {
            return new Profile(name, null, null, null, null, null, null, null);
        }
    }
}
