package com.carecircle.medication;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * When a medication is given: one or more local times of day, on some days of the week,
 * optionally assigned to one caregiver.
 *
 * <p>Times are <em>local</em> to the care recipient ("08:00" means 8am where Mom lives), not
 * UTC. The dose generator converts them to UTC instants one date at a time, which is what
 * keeps 8am at 8am across daylight saving changes (see DoseCalendar).
 *
 * <p>Both lists are stored as Postgres arrays ({@code TIME[]} and {@code INT[]}) in the same
 * row, so loading a schedule is one row, with no extra join table.
 */
@Entity
@Table(name = "schedules")
public class Schedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medication_id")
    private Medication medication;

    /** Sorted, no duplicates, minute precision. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "time[]")
    private List<LocalTime> timesOfDay;

    /** ISO day numbers, 1 = Monday ... 7 = Sunday. Use {@link #daysOfWeek()} instead. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "days_of_week", nullable = false, columnDefinition = "int[]")
    private List<Integer> isoDaysOfWeek;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private User assignedUser;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Schedule() {
    }

    public Schedule(Medication medication, Collection<LocalTime> timesOfDay, Collection<DayOfWeek> daysOfWeek,
                    User assignedUser, Instant createdAt) {
        this.medication = medication;
        this.createdAt = createdAt;
        update(timesOfDay, daysOfWeek, assignedUser);
    }

    void update(Collection<LocalTime> timesOfDay, Collection<DayOfWeek> daysOfWeek, User assignedUser) {
        // Drop seconds, remove duplicates, sort: "8:00, 20:00, 8:00:30" becomes [08:00, 20:00].
        this.timesOfDay = new ArrayList<>(timesOfDay.stream()
                .map(time -> time.withSecond(0).withNano(0))
                .distinct()
                .sorted()
                .toList());
        // EnumSet iterates in Monday..Sunday order and has no duplicates.
        this.isoDaysOfWeek = new ArrayList<>(EnumSet.copyOf(daysOfWeek).stream()
                .map(DayOfWeek::getValue)
                .toList());
        this.assignedUser = assignedUser;
    }

    void unassign() {
        this.assignedUser = null;
    }

    public Long getId() {
        return id;
    }

    public Medication getMedication() {
        return medication;
    }

    public List<LocalTime> getTimesOfDay() {
        return List.copyOf(timesOfDay);
    }

    public Set<DayOfWeek> daysOfWeek() {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        isoDaysOfWeek.forEach(day -> days.add(DayOfWeek.of(day)));
        return days;
    }

    public User getAssignedUser() {
        return assignedUser;
    }
}
