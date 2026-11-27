package com.carecircle.medication;

import com.carecircle.common.security.CurrentUserId;
import com.carecircle.medication.MedicationDtos.MedicationRequest;
import com.carecircle.medication.MedicationDtos.MedicationResponse;
import com.carecircle.medication.MedicationDtos.ScheduleRequest;
import com.carecircle.medication.MedicationDtos.ScheduleResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Medication CRUD under a circle, and schedule CRUD under a medication (spec section 6).
 * Everyone in the circle can read; only admins (MANAGE_MEDICATIONS) can change anything.
 */
@RestController
public class MedicationController {

    private final MedicationService medicationService;
    private final ScheduleService scheduleService;
    private final RefillService refillService;

    public MedicationController(MedicationService medicationService, ScheduleService scheduleService,
                                RefillService refillService) {
        this.medicationService = medicationService;
        this.scheduleService = scheduleService;
        this.refillService = refillService;
    }

    /** Predicted run-out date for each medication, soonest first (spec: GET /refills). */
    @GetMapping("/api/circles/{circleId}/refills")
    public List<RefillService.Forecast> refills(@CurrentUserId Long userId, @PathVariable Long circleId) {
        return refillService.forCircle(userId, circleId);
    }

    // ----- Medications -----

    @GetMapping("/api/circles/{circleId}/medications")
    public List<MedicationResponse> list(@CurrentUserId Long userId, @PathVariable Long circleId) {
        return medicationService.list(userId, circleId);
    }

    @PostMapping("/api/circles/{circleId}/medications")
    @ResponseStatus(HttpStatus.CREATED)
    public MedicationResponse create(@CurrentUserId Long userId, @PathVariable Long circleId,
                                     @Valid @RequestBody MedicationRequest request) {
        return medicationService.create(userId, circleId, request);
    }

    @GetMapping("/api/circles/{circleId}/medications/{medicationId}")
    public MedicationResponse get(@CurrentUserId Long userId, @PathVariable Long circleId,
                                  @PathVariable Long medicationId) {
        return medicationService.get(userId, circleId, medicationId);
    }

    @PutMapping("/api/circles/{circleId}/medications/{medicationId}")
    public MedicationResponse update(@CurrentUserId Long userId, @PathVariable Long circleId,
                                     @PathVariable Long medicationId, @Valid @RequestBody MedicationRequest request) {
        return medicationService.update(userId, circleId, medicationId, request);
    }

    /** Stops the medication. Its history is kept; its upcoming doses disappear from the timeline. */
    @DeleteMapping("/api/circles/{circleId}/medications/{medicationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@CurrentUserId Long userId, @PathVariable Long circleId, @PathVariable Long medicationId) {
        medicationService.stop(userId, circleId, medicationId);
    }

    // ----- Schedules -----

    @GetMapping("/api/medications/{medicationId}/schedules")
    public List<ScheduleResponse> schedules(@CurrentUserId Long userId, @PathVariable Long medicationId) {
        return scheduleService.list(userId, medicationId);
    }

    @PostMapping("/api/medications/{medicationId}/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    public ScheduleResponse createSchedule(@CurrentUserId Long userId, @PathVariable Long medicationId,
                                           @Valid @RequestBody ScheduleRequest request) {
        return scheduleService.create(userId, medicationId, request);
    }

    @PutMapping("/api/medications/{medicationId}/schedules/{scheduleId}")
    public ScheduleResponse updateSchedule(@CurrentUserId Long userId, @PathVariable Long medicationId,
                                           @PathVariable Long scheduleId, @Valid @RequestBody ScheduleRequest request) {
        return scheduleService.update(userId, medicationId, scheduleId, request);
    }

    @DeleteMapping("/api/medications/{medicationId}/schedules/{scheduleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSchedule(@CurrentUserId Long userId, @PathVariable Long medicationId,
                               @PathVariable Long scheduleId) {
        scheduleService.delete(userId, medicationId, scheduleId);
    }
}
