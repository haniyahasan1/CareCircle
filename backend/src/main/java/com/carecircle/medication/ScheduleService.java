package com.carecircle.medication;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.auth.User;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.circle.MembershipRepository;
import com.carecircle.common.error.ApiException;
import com.carecircle.medication.MedicationDtos.ScheduleRequest;
import com.carecircle.medication.MedicationDtos.ScheduleResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Schedules of one medication (/api/medications/{id}/schedules).
 *
 * <p>The URL has no circle id, so each method first loads the medication to find its circle,
 * then runs the usual permission check for that circle. An unknown medication id is a 404.
 *
 * <p>Every change publishes {@link MedicationChangedEvent}. The dose package listens and
 * regenerates that medication's upcoming doses in the same transaction, so the new schedule
 * shows on the timeline immediately rather than after the nightly job.
 */
@Service
public class ScheduleService {

    private final MedicationRepository medications;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final CircleAccess access;
    private final ApplicationEventPublisher events;
    private final AuditLog auditLog;
    private final Clock clock;

    public ScheduleService(MedicationRepository medications, ScheduleRepository schedules,
                           MembershipRepository memberships, CircleAccess access,
                           ApplicationEventPublisher events, AuditLog auditLog, Clock clock) {
        this.medications = medications;
        this.schedules = schedules;
        this.memberships = memberships;
        this.access = access;
        this.events = events;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> list(Long userId, Long medicationId) {
        Medication medication = findMedication(medicationId);
        access.require(userId, circleIdOf(medication), CirclePermission.VIEW_CIRCLE);
        return schedules.findAllForMedication(medicationId).stream().map(ScheduleResponse::from).toList();
    }

    @Transactional
    public ScheduleResponse create(Long userId, Long medicationId, ScheduleRequest request) {
        Medication medication = findMedication(medicationId);
        access.require(userId, circleIdOf(medication), CirclePermission.MANAGE_MEDICATIONS);
        if (!medication.isActive()) {
            throw ApiException.conflict("This medication has been stopped. Add it again to give it a new schedule.");
        }
        Schedule schedule = schedules.save(new Schedule(medication, request.timesOfDay(), request.daysOfWeek(),
                assignee(medication, request.assignedUserId()), clock.instant()));
        announceChange(medication);
        audit(userId, medication, AuditAction.SCHEDULE_CREATED, schedule);
        return ScheduleResponse.from(schedule);
    }

    @Transactional
    public ScheduleResponse update(Long userId, Long medicationId, Long scheduleId, ScheduleRequest request) {
        Medication medication = findMedication(medicationId);
        access.require(userId, circleIdOf(medication), CirclePermission.MANAGE_MEDICATIONS);
        Schedule schedule = findSchedule(medicationId, scheduleId);
        schedule.update(request.timesOfDay(), request.daysOfWeek(), assignee(medication, request.assignedUserId()));
        announceChange(medication);
        audit(userId, medication, AuditAction.SCHEDULE_UPDATED, schedule);
        return ScheduleResponse.from(schedule);
    }

    @Transactional
    public void delete(Long userId, Long medicationId, Long scheduleId) {
        Medication medication = findMedication(medicationId);
        access.require(userId, circleIdOf(medication), CirclePermission.MANAGE_MEDICATIONS);
        Schedule schedule = findSchedule(medicationId, scheduleId);
        audit(userId, medication, AuditAction.SCHEDULE_DELETED, schedule);
        schedules.delete(schedule);
        announceChange(medication);
    }

    /**
     * The assigned caregiver must be someone in this circle who can log doses. Otherwise an
     * admin could assign a viewer (who can't give the dose) or a stranger.
     */
    private User assignee(Medication medication, Long assignedUserId) {
        if (assignedUserId == null) {
            return null;
        }
        return memberships.findByCircleIdAndUserId(circleIdOf(medication), assignedUserId)
                .filter(membership -> membership.can(CirclePermission.LOG_DOSES))
                .map(Membership::getUser)
                .orElseThrow(() -> ApiException.badRequest(
                        "The assigned person must be an admin or caregiver in this circle"));
    }

    private void announceChange(Medication medication) {
        // Write the schedule change to the database now, so the dose generator (which reads
        // schedules and writes doses with plain SQL) sees it.
        schedules.flush();
        events.publishEvent(new MedicationChangedEvent(circleIdOf(medication), medication.getId()));
    }

    private void audit(Long userId, Medication medication, AuditAction action, Schedule schedule) {
        Map<String, Object> details = new HashMap<>();
        details.put("medicationId", medication.getId());
        details.put("medicationName", medication.getName());
        details.put("scheduleId", schedule.getId());
        details.put("timesOfDay", schedule.getTimesOfDay().stream().map(Object::toString).toList());
        details.put("daysOfWeek", schedule.daysOfWeek());
        details.put("assignedUserId", schedule.getAssignedUser() == null ? null : schedule.getAssignedUser().getId());
        auditLog.record(circleIdOf(medication), userId, action, details);
    }

    private Medication findMedication(Long medicationId) {
        return medications.findById(medicationId)
                .orElseThrow(() -> ApiException.notFound("Medication not found"));
    }

    private Schedule findSchedule(Long medicationId, Long scheduleId) {
        return schedules.findByIdAndMedicationId(scheduleId, medicationId)
                .orElseThrow(() -> ApiException.notFound("Schedule not found"));
    }

    private static Long circleIdOf(Medication medication) {
        // Reading the id of a lazy association doesn't trigger a query: Hibernate already has it.
        return medication.getCircle().getId();
    }
}
