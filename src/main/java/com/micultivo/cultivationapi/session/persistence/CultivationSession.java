package com.micultivo.cultivationapi.session.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(
        name = "uk_session_identity", columnNames = {"cultivation", "activity", "session_date"}))
public class CultivationSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String cultivation;

    @Column(nullable = false)
    private String activity;

    @Column(name = "session_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false)
    private Integer durationInMinutes;

    @Lob
    private String notes;

    protected CultivationSession() {
    }

    public CultivationSession(String cultivation, String activity, LocalDate date,
                              Integer durationInMinutes, String notes) {
        update(cultivation, activity, date, durationInMinutes, notes);
    }

    public void update(String cultivation, String activity, LocalDate date,
                       Integer durationInMinutes, String notes) {
        this.cultivation = cultivation;
        this.activity = activity;
        this.date = date;
        this.durationInMinutes = durationInMinutes;
        this.notes = notes;
    }

    public Long getId() {
        return id;
    }

    public String getCultivation() {
        return cultivation;
    }

    public String getActivity() {
        return activity;
    }

    public LocalDate getDate() {
        return date;
    }

    public Integer getDurationInMinutes() {
        return durationInMinutes;
    }

    public String getNotes() {
        return notes;
    }
}
