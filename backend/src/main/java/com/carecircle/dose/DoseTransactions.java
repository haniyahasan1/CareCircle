package com.carecircle.dose;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.Membership;
import com.carecircle.common.PersonRef;
import com.carecircle.common.error.ApiException;
import com.carecircle.common.idempotency.IdempotencyKeys;
import com.carecircle.dose.DoseDtos.DoseResponse;
import com.carecircle.medication.Medication;
import com.carecircle.medication.PillCounter;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The transactional work behind "Mark as given" and "Skip". Called only through
 * {@link DoseActionService}, which handles the case where another request won the race.
 *
 * <p>Everything in {@link #administer} happens in ONE database transaction:
 * <pre>
 *   permission check -> idempotency key -> is it still pending? -> mark GIVEN (version check)
 *   -> take pills off the count -> audit event -> announce the change (cache + live update, after commit)
 * </pre>
 * If any step fails, all of them are undone: no pills disappear for a dose that wasn't
 * recorded, and no audit entry describes something that didn't happen.
 */
@Service
class DoseTransactions {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private final ScheduledDoseRepository doses;
    private final CircleAccess access;
    private final IdempotencyKeys idempotencyKeys;
    private final PillCounter pillCounter;
    private final AuditLog auditLog;
    private final TimelineChanges timelineChanges;
    private final Clock clock;

    DoseTransactions(ScheduledDoseRepository doses, CircleAccess access, IdempotencyKeys idempotencyKeys,
                     PillCounter pillCounter, AuditLog auditLog, TimelineChanges timelineChanges, Clock clock) {
        this.doses = doses;
        this.access = access;
        this.idempotencyKeys = idempotencyKeys;
        this.pillCounter = pillCounter;
        this.auditLog = auditLog;
        this.timelineChanges = timelineChanges;
        this.clock = clock;
    }

    @Transactional
    public DoseResponse administer(Long userId, Long doseId, String idempotencyKey) {
        ScheduledDose dose = find(doseId);
        Medication medication = dose.getMedication();
        CareCircle circle = medication.getCircle();
        Membership caregiver = access.require(userId, circle.getId(), CirclePermission.LOG_DOSES);

        // A retry of a request that already succeeded gets the original answer back. This must
        // come before the "already given?" check, or the retry would be told "already given".
        Optional<DoseResponse> earlier = claim(userId, idempotencyKey, "administer dose " + doseId);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        ensurePending(dose, circle.zone());
        Instant now = clock.instant();
        if (TimelineStatus.of(dose.getStatus(), dose.getDueAt(), now) == TimelineStatus.UPCOMING) {
            throw ApiException.unprocessable("This dose isn't due until "
                    + TIME.format(dose.getDueAt().atZone(circle.zone()))
                    + ". It can be marked as given from 30 minutes before.");
        }

        dose.markGiven(caregiver.getUser(), now);
        // Sends: UPDATE scheduled_doses SET status = 'GIVEN', ..., version = 1
        //        WHERE id = ? AND version = 0
        // If someone else updated the dose since we read it, the WHERE matches no row and
        // Hibernate throws an optimistic locking exception, rolling everything back.
        doses.saveAndFlush(dose);

        int pillsLeft = pillCounter.takeOneDose(medication.getId());
        auditLog.record(circle.getId(), userId, AuditAction.DOSE_GIVEN, Map.of(
                "doseId", doseId,
                "medicationId", medication.getId(),
                "medicationName", medication.getName(),
                "dueAt", dose.getDueAt().toString(),
                "pillsRemaining", pillsLeft));
        timelineChanges.doseGiven(circle.getId(), doseId, medication.getName(), PersonRef.of(caregiver.getUser()));

        DoseResponse response = DoseResponse.from(dose, pillsLeft);
        complete(userId, idempotencyKey, response);
        return response;
    }

    /** Skipping can be done any time before the dose is handled (e.g. "doctor paused it"). */
    @Transactional
    public DoseResponse skip(Long userId, Long doseId, String reason, String idempotencyKey) {
        ScheduledDose dose = find(doseId);
        Medication medication = dose.getMedication();
        CareCircle circle = medication.getCircle();
        Membership caregiver = access.require(userId, circle.getId(), CirclePermission.LOG_DOSES);

        Optional<DoseResponse> earlier = claim(userId, idempotencyKey, "skip dose " + doseId);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        ensurePending(dose, circle.zone());
        dose.markSkipped(caregiver.getUser(), clock.instant(), reason.trim());
        doses.saveAndFlush(dose); // same version check as administer

        auditLog.record(circle.getId(), userId, AuditAction.DOSE_SKIPPED, Map.of(
                "doseId", doseId,
                "medicationId", medication.getId(),
                "medicationName", medication.getName(),
                "dueAt", dose.getDueAt().toString(),
                "reason", dose.getSkipReason()));
        timelineChanges.doseSkipped(circle.getId(), doseId, medication.getName(), PersonRef.of(caregiver.getUser()));

        DoseResponse response = DoseResponse.from(dose, null);
        complete(userId, idempotencyKey, response);
        return response;
    }

    /**
     * Builds the 409 for a request that lost the race, reading the dose fresh in a new
     * transaction (the losing one has been rolled back).
     */
    @Transactional(readOnly = true)
    public ApiException conflictFor(Long doseId) {
        ScheduledDose dose = find(doseId);
        return dose.isPending()
                ? ApiException.conflict("Someone else just updated this dose. Please try again.")
                : alreadyHandled(dose, dose.getMedication().getCircle().zone());
    }

    private void ensurePending(ScheduledDose dose, ZoneId zone) {
        if (!dose.isPending()) {
            throw alreadyHandled(dose, zone);
        }
    }

    /**
     * 409 Conflict saying who handled the dose and when, both as a sentence for the UI and as
     * fields: {"detail": "Already given by Sara at 8:04 AM", "administeredBy": {...}, ...}.
     */
    private ApiException alreadyHandled(ScheduledDose dose, ZoneId zone) {
        String who = dose.getAdministeredBy().getName();
        var at = dose.getAdministeredAt().atZone(zone);
        String when = TIME.format(at);
        if (!at.toLocalDate().equals(LocalDate.ofInstant(clock.instant(), zone))) {
            when += " on " + DATE.format(at); // not today: say which day
        }
        String detail = dose.getStatus() == DoseStatus.GIVEN
                ? "Already given by " + who + " at " + when
                : "Already skipped by " + who + " at " + when + " (" + dose.getSkipReason() + ")";

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("doseStatus", dose.getStatus());
        properties.put("administeredBy", PersonRef.of(dose.getAdministeredBy()));
        properties.put("administeredAt", dose.getAdministeredAt());
        if (dose.getSkipReason() != null) {
            properties.put("skipReason", dose.getSkipReason());
        }
        return new ApiException(HttpStatus.CONFLICT, detail, properties);
    }

    private Optional<DoseResponse> claim(Long userId, String key, String request) {
        return key == null ? Optional.empty() : idempotencyKeys.claim(userId, key, request, DoseResponse.class);
    }

    private void complete(Long userId, String key, DoseResponse response) {
        if (key != null) {
            idempotencyKeys.complete(userId, key, response);
        }
    }

    private ScheduledDose find(Long doseId) {
        return doses.findById(doseId).orElseThrow(() -> ApiException.notFound("Dose not found"));
    }
}
