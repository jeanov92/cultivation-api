package com.micultivo.cultivationapi.cultivation;

import com.micultivo.cultivationapi.domain.DomainException;
import com.micultivo.cultivationapi.domain.Metadata;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
public class PracticeDay {
    @Id private UUID id;
    @Version private Long version;
    @ManyToOne(optional = false) private Cultivation cultivation;
    @Column(name = "day_number") private Integer number;
    @Column(name = "practice_date") private LocalDate date;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> journal;
    @Lob private String notes;
    @JdbcTypeCode(SqlTypes.JSON) private Metadata meta;

    protected PracticeDay() {}

    public PracticeDay(UUID id, Cultivation cultivation, Integer number, LocalDate date,
                       Map<String, String> journal, String notes, Metadata meta) {
        if ((number != null && number < 1) || (number == null && date == null
                && (journal == null || journal.isEmpty()) && (notes == null || notes.isBlank()))) {
            throw new DomainException("INVALID_DAY", "Provide a positive number, date, journal or notes.");
        }
        this.id = id;
        this.cultivation = cultivation;
        this.number = number;
        this.date = date;
        this.journal = journal;
        this.notes = notes;
        this.meta = meta;
    }

    public void updateDetails(PracticeDay source) {
        if (!id.equals(source.id) || !cultivation.id().equals(source.cultivation.id())) {
            throw new DomainException("DAY_MISMATCH", "A day cannot change its cultivation.");
        }
        number = source.number;
        date = source.date;
        journal = source.journal;
        notes = source.notes;
        meta = source.meta;
    }

    public UUID id() { return id; }
    public Cultivation cultivation() { return cultivation; }
    public Integer number() { return number; }
    public LocalDate date() { return date; }
    public Map<String, String> journal() { return journal; }
    public String notes() { return notes; }
    public Metadata meta() { return meta; }
}
