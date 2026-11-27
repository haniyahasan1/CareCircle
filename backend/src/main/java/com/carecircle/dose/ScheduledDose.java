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
 * One dose that should be given at one moment. Rows are created by {@link DoseGenerator}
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

    /**
     * Optimistic locking (milestone 4): every UPDATE checks and bumps this number, so two
     * people saving the same dose at once can't both succeed.
     */
    @Version
    private long version;

    protected ScheduledDose() {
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
}
