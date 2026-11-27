package com.carecircle.medication;

import com.carecircle.circle.MemberLeftChainEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * When someone can no longer log doses in a circle (removed, or made a viewer), their
 * schedules in that circle become unassigned, so nobody waits on a person who can't act.
 *
 * <p>{@code @EventListener} runs synchronously, inside the transaction that published the
 * event: the role change and the un-assignment commit (or roll back) together.
 */
@Component
class ScheduleAssigneeCleaner {

    private final ScheduleRepository schedules;

    ScheduleAssigneeCleaner(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    @EventListener
    void onMemberLeftChain(MemberLeftChainEvent event) {
        schedules.findAssignedTo(event.circleId(), event.userId()).forEach(Schedule::unassign);
    }
}
