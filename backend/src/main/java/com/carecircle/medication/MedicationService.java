package com.carecircle.medication;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.common.error.ApiException;
import com.carecircle.medication.MedicationDtos.MedicationRequest;
import com.carecircle.medication.MedicationDtos.MedicationResponse;
import com.carecircle.medication.MedicationDtos.ScheduleResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Creating, listing, editing and stopping a circle's medications. */
@Service
public class MedicationService {

    private final MedicationRepository medications;
    private final ScheduleRepository schedules;
    private final CircleAccess access;
    private final ApplicationEventPublisher events;
    private final AuditLog auditLog;
    private final Clock clock;

    public MedicationService(MedicationRepository medications, ScheduleRepository schedules, CircleAccess access,
                             ApplicationEventPublisher events, AuditLog auditLog, Clock clock) {
        this.medications = medications;
        this.schedules = schedules;
        this.access = access;
        this.events = events;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /** Active medications, alphabetically, each with its schedules. Two queries in total. */
    @Transactional(readOnly = true)
    public List<MedicationResponse> list(Long userId, Long circleId) {
        access.require(userId, circleId, CirclePermission.VIEW_CIRCLE);
        List<Medication> active = medications.findByCircleIdAndActiveTrueOrderByNameAsc(circleId);
        if (active.isEmpty()) {
            return List.of();
        }

        // Load all schedules at once, then group them by medication in a single pass (O(n)).
        // Asking for each medication's schedules separately would be one query per medication.
        Map<Long, List<ScheduleResponse>> schedulesByMedication = new HashMap<>();
        for (Schedule schedule : schedules.findAllForMedications(active.stream().map(Medication::getId).toList())) {
            schedulesByMedication
                    .computeIfAbsent(schedule.getMedication().getId(), id -> new ArrayList<>())
                    .add(ScheduleResponse.from(schedule));
        }
        return active.stream()
                .map(m -> MedicationResponse.from(m, schedulesByMedication.getOrDefault(m.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public MedicationResponse get(Long userId, Long circleId, Long medicationId) {
        access.require(userId, circleId, CirclePermission.VIEW_CIRCLE);
        return toResponse(find(circleId, medicationId));
    }

    @Transactional
    public MedicationResponse create(Long userId, Long circleId, MedicationRequest request) {
        Membership admin = access.require(userId, circleId, CirclePermission.MANAGE_MEDICATIONS);
        Medication medication = medications.save(
                new Medication(admin.getCircle(), request.toDetails(), clock.instant()));
        auditLog.record(circleId, userId, AuditAction.MEDICATION_CREATED, describe(medication));
        // No schedules yet, so no doses to generate: nothing to announce.
        return MedicationResponse.from(medication, List.of());
    }

    @Transactional
    public MedicationResponse update(Long userId, Long circleId, Long medicationId, MedicationRequest request) {
        access.require(userId, circleId, CirclePermission.MANAGE_MEDICATIONS);
        Medication medication = find(circleId, medicationId);
        if (!medication.isActive()) {
            throw ApiException.conflict("This medication has been stopped and can't be edited");
        }
        medication.update(request.toDetails());
        auditLog.record(circleId, userId, AuditAction.MEDICATION_UPDATED, describe(medication));
        // The name and dosage appear on the timeline, so its cache must be cleared.
        events.publishEvent(new MedicationChangedEvent(circleId, medicationId));
        return toResponse(medication);
    }

    /**
     * Stops a medication (DELETE). The row is kept so its dose history survives; its future,
     * not-yet-given doses are removed by the dose package when it hears about the change.
     * Stopping an already-stopped medication does nothing, so retrying is safe.
     */
    @Transactional
    public void stop(Long userId, Long circleId, Long medicationId) {
        access.require(userId, circleId, CirclePermission.MANAGE_MEDICATIONS);
        Medication medication = find(circleId, medicationId);
        if (medication.isActive()) {
            medication.stop();
            auditLog.record(circleId, userId, AuditAction.MEDICATION_STOPPED, describe(medication));
            events.publishEvent(new MedicationChangedEvent(circleId, medicationId));
        }
    }

    /** The medication's details as they are after the change, for the audit log. */
    static Map<String, Object> describe(Medication medication) {
        Map<String, Object> details = new HashMap<>();
        details.put("medicationId", medication.getId());
        details.put("name", medication.getName());
        details.put("dosage", medication.getDosage());
        details.put("pillsRemaining", medication.getPillsRemaining());
        details.put("pillsPerDose", medication.getPillsPerDose());
        return details;
    }

    private Medication find(Long circleId, Long medicationId) {
        return medications.findByIdAndCircleId(medicationId, circleId)
                .orElseThrow(() -> ApiException.notFound("Medication not found"));
    }

    private MedicationResponse toResponse(Medication medication) {
        return MedicationResponse.from(medication, schedules.findAllForMedication(medication.getId()).stream()
                .map(ScheduleResponse::from)
                .toList());
    }
}
