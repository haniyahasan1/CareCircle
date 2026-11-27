package com.carecircle.dose;

import com.carecircle.auth.User;
import com.carecircle.medication.Medication;
import com.carecircle.medication.Schedule;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * One dose that should be given at one moment. administeredBy / administeredAt record who
 * handled it and when, whether it was GIVEN or SKIPPED. Rows are created by {@link DoseGenerator}
 * (with plain SQL, for its ON CONFLICT DO NOTHING), and read here through JPA.
 */
@Entity
@Table(name = "scheduled_doses")
public class ScheduledDose {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medication_id")
    private Medication medication;

    /** Null once the schedule that produced it has been deleted (the dose stays as history). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_id")
    private Schedule schedule;

    /** Always UTC. Convert with the circle's time zone to display. */
    @Column(nullable = false)
    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DoseStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "administered_by")
    private User administeredBy;

    private Instant administeredAt;

    /** Why it was skipped ("Refused", "Doctor paused it"). Only for SKIPPED doses. */
    private String skipReason;

    /**
     * Optimistic locking (milestone 4): every UPDATE checks and bumps this number, so two
     * people saving the same dose at once can't both succeed.
     */
    @Version
    private long version;

    protected ScheduledDose() {
    }

    public boolean isPending() {
        return status == DoseStatus.PENDING;
    }

    // The only two ways a dose changes, both one-way. Callers check isPending() first; the
    // version check and the database trigger catch anyone who raced past that check.
    void markGiven(User by, Instant at) {
        this.status = DoseStatus.GIVEN;
        this.administeredBy = by;
        this.administeredAt = at;
    }

    void markSkipped(User by, Instant at, String reason) {
        this.status = DoseStatus.SKIPPED;
        this.administeredBy = by;
        this.administeredAt = at;
        this.skipReason = reason;
    }

    public Long getId() {
        return id;
    }

    public Medication getMedication() {
        return medication;
    }

    public Schedule getSchedule() {
        return schedule;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public DoseStatus getStatus() {
        return status;
    }

    public User getAdministeredBy() {
        return administeredBy;
    }

    public Instant getAdministeredAt() {
        return administeredAt;
    }

    public String getSkipReason() {
        return skipReason;
    }

    public long getVersion() {
        return version;
    }
}
