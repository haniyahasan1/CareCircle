package com.carecircle.dose;

import com.carecircle.circle.MemberLeftChainEvent;
import com.carecircle.medication.MedicationChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Keeps doses and the cached timeline in step with changes made in other packages.
 *
 * <p>Plain {@code @EventListener}s run synchronously, in the publisher's transaction. So a
 * schedule edit and the regenerated doses are saved together: if generating failed, the edit
 * would roll back too, and the timeline could never disagree with the schedule.
 */
@Component
class DoseSyncListener {

    private final DoseGenerator generator;
    private final TimelineCache timelineCache;

    DoseSyncListener(DoseGenerator generator, TimelineCache timelineCache) {
        this.generator = generator;
        this.timelineCache = timelineCache;
    }

    @EventListener
    void onMedicationChanged(MedicationChangedEvent event) {
        generator.syncMedication(event.medicationId()); // also clears the circle's cached timeline
    }

    /** Their schedules were just un-assigned, and the cached timeline still shows their name. */
    @EventListener
    void onMemberLeftChain(MemberLeftChainEvent event) {
        timelineCache.evictAfterCommit(event.circleId());
    }
}
