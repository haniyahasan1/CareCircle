package com.carecircle.medication;

import com.carecircle.common.PersonRef;
import com.carecircle.medication.Medication.MedicationDetails;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** Request and response bodies for medications and schedules. */
public final class MedicationDtos {

    private MedicationDtos() {
    }

    /** Used for both create (POST) and edit (PUT): the PUT sends the complete medication. */
    public record MedicationRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 50) String dosage,
            @Size(max = 500) String instructions,
            @NotNull @Min(0) @Max(100_000) Integer pillsRemaining,
            @NotNull @Min(1) @Max(50) Integer pillsPerDose) {

        MedicationDetails toDetails() {
            return new MedicationDetails(name, dosage, instructions, pillsRemaining, pillsPerDose);
        }
    }

    /**
     * Times are local to the care recipient, as "HH:mm" strings in JSON ("08:00").
     * Days are enum names: ["MONDAY", "WEDNESDAY"].
     */
    public record ScheduleRequest(
            @NotEmpty @Size(max = 12) List<@NotNull LocalTime> timesOfDay,
            @NotEmpty Set<@NotNull DayOfWeek> daysOfWeek,
            Long assignedUserId) {
    }

    public record ScheduleResponse(Long id, Long medicationId, List<LocalTime> timesOfDay,
                                   List<DayOfWeek> daysOfWeek, PersonRef assignedTo) {

        static ScheduleResponse from(Schedule schedule) {
            return new ScheduleResponse(schedule.getId(), schedule.getMedication().getId(),
                    schedule.getTimesOfDay(), List.copyOf(schedule.daysOfWeek()),
                    PersonRef.of(schedule.getAssignedUser()));
        }
    }

    public record MedicationResponse(Long id, String name, String dosage, String instructions,
                                     int pillsRemaining, int pillsPerDose, boolean active,
                                     List<ScheduleResponse> schedules) {

        static MedicationResponse from(Medication medication, List<ScheduleResponse> schedules) {
            return new MedicationResponse(medication.getId(), medication.getName(), medication.getDosage(),
                    medication.getInstructions(), medication.getPillsRemaining(), medication.getPillsPerDose(),
                    medication.isActive(), schedules);
        }
    }
}
