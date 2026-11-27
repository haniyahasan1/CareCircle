package com.carecircle.medication;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    Optional<Schedule> findByIdAndMedicationId(Long id, Long medicationId);

    @Query("select s from Schedule s left join fetch s.assignedUser where s.medication.id = :medicationId order by s.id")
    List<Schedule> findAllForMedication(Long medicationId);

    /**
     * Schedules of many medications in one query (with their assigned caregiver), used to
     * list a circle's medications without one extra query per medication (N+1).
     */
    @Query("select s from Schedule s left join fetch s.assignedUser where s.medication.id in :medicationIds "
            + "order by s.id")
    List<Schedule> findAllForMedications(Collection<Long> medicationIds);

    /**
     * Every schedule of every active medication, with medication and circle loaded in the same
     * query (the nightly job needs the circle's time zone for each one).
     */
    @Query("select s from Schedule s join fetch s.medication m join fetch m.circle where m.active = true")
    List<Schedule> findAllActiveWithCircle();

    /** The circle's schedules assigned to this person (used when they leave the chain). */
    @Query("select s from Schedule s join fetch s.medication m "
            + "where s.assignedUser.id = :userId and m.circle.id = :circleId")
    List<Schedule> findAssignedTo(Long circleId, Long userId);
}
