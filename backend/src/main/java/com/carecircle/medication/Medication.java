package com.carecircle.medication;

import com.carecircle.circle.CareCircle;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/** A medication given to a circle's care recipient. Its schedules say when. */
@Entity
@Table(name = "medications")
public class Medication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "circle_id")
    private CareCircle circle;

    @Column(nullable = false)
    private String name;

    /** Free text such as "10 mg" or "2 puffs". */
    @Column(nullable = false)
    private String dosage;

    private String instructions;

    @Column(nullable = false)
    private int pillsRemaining;

    @Column(nullable = false)
    private int pillsPerDose;

    /** False once the medication is stopped. Kept (not deleted) so dose history stays intact. */
    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Medication() {
    }

    public Medication(CareCircle circle, MedicationDetails details, Instant createdAt) {
        this.circle = circle;
        this.createdAt = createdAt;
        update(details);
    }

    /** The fields an admin can edit, grouped so create and update share one code path. */
    public record MedicationDetails(String name, String dosage, String instructions,
                                    int pillsRemaining, int pillsPerDose) {
    }

    void update(MedicationDetails details) {
        this.name = details.name().trim();
        this.dosage = details.dosage().trim();
        this.instructions = blankToNull(details.instructions());
        this.pillsRemaining = details.pillsRemaining();
        this.pillsPerDose = details.pillsPerDose();
    }

    void stop() {
        this.active = false;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public Long getId() {
        return id;
    }

    public CareCircle getCircle() {
        return circle;
    }

    public String getName() {
        return name;
    }

    public String getDosage() {
        return dosage;
    }

    public String getInstructions() {
        return instructions;
    }

    public int getPillsRemaining() {
        return pillsRemaining;
    }

    public int getPillsPerDose() {
        return pillsPerDose;
    }

    public boolean isActive() {
        return active;
    }
}
