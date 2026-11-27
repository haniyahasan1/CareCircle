package com.carecircle.dose;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ScheduledDoseRepository extends JpaRepository<ScheduledDose, Long> {

    /**
     * One day of a circle's doses, in timeline order, with everything the timeline shows
     * (medication, assigned caregiver, who gave it) fetched in this single query.
     * Uses the (medication_id, due_at) index for the date range.
     */
    @Query("""
            select d from ScheduledDose d
              join fetch d.medication m
              left join fetch d.schedule s
              left join fetch s.assignedUser
              left join fetch d.administeredBy
            where m.circle.id = :circleId and d.dueAt >= :from and d.dueAt < :to
            order by d.dueAt, m.name, d.id
            """)
    List<ScheduledDose> findForTimeline(Long circleId, Instant from, Instant to);

    /** Doses of one medication not yet given or skipped and not yet due: the ones safe to change. */
    @Query("""
            select new com.carecircle.dose.PendingDose(d.id, s.id, d.dueAt)
            from ScheduledDose d left join d.schedule s
            where d.medication.id = :medicationId and d.status = com.carecircle.dose.DoseStatus.PENDING
              and d.dueAt >= :from
            """)
    List<PendingDose> findPendingFrom(Long medicationId, Instant from);

    @Modifying
    @Query("delete from ScheduledDose d where d.id in :ids")
    void deleteByIds(Collection<Long> ids);

    long countByMedicationId(Long medicationId);
}
