package com.carecircle.circle;

import com.carecircle.auth.User;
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
import java.time.ZoneId;

/** A care circle: the group of people looking after one care recipient. */
@Entity
@Table(name = "care_circles")
public class CareCircle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String recipientName;

    /** IANA zone id, e.g. "America/Toronto". All dose times are shown in this zone. */
    @Column(nullable = false)
    private String recipientTimezone;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    // Missed-dose alert timing, in minutes after the due time (see EscalationTiming).
    @Column(nullable = false)
    private int firstAlertMinutes = 15;

    @Column(nullable = false)
    private int secondAlertMinutes = 30;

    @Column(nullable = false)
    private int adminAlertMinutes = 60;

    protected CareCircle() {
    }

    public CareCircle(String recipientName, String recipientTimezone, User createdBy, Instant createdAt) {
        this.recipientName = recipientName;
        this.recipientTimezone = recipientTimezone;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientTimezone() {
        return recipientTimezone;
    }

    public ZoneId zone() {
        return ZoneId.of(recipientTimezone);
    }

    public EscalationTiming escalationTiming() {
        return new EscalationTiming(firstAlertMinutes, secondAlertMinutes, adminAlertMinutes);
    }

    /** Callers validate first; the database CHECK constraint is the backstop. */
    public void changeEscalationTiming(EscalationTiming timing) {
        this.firstAlertMinutes = timing.firstAlertMinutes();
        this.secondAlertMinutes = timing.secondAlertMinutes();
        this.adminAlertMinutes = timing.adminAlertMinutes();
    }
}
