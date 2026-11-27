package com.carecircle.dose;

import com.carecircle.common.PersonRef;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Request and response bodies for giving and skipping doses. */
public final class DoseDtos {

    private DoseDtos() {
    }

    /** Why the dose wasn't given, e.g. "Refused" or "Doctor paused it". */
    public record SkipRequest(@NotBlank @Size(max = 200) String reason) {
    }

    /**
     * The dose after the action.
     *
     * @param pillsRemaining the medication's count after a dose was given (null for a skip)
     */
    public record DoseResponse(Long doseId, Long medicationId, String medicationName, DoseStatus status,
                               PersonRef administeredBy, Instant administeredAt, String skipReason,
                               Integer pillsRemaining) {

        static DoseResponse from(ScheduledDose dose, Integer pillsRemaining) {
            return new DoseResponse(dose.getId(), dose.getMedication().getId(), dose.getMedication().getName(),
                    dose.getStatus(), PersonRef.of(dose.getAdministeredBy()), dose.getAdministeredAt(),
                    dose.getSkipReason(), pillsRemaining);
        }
    }
}
