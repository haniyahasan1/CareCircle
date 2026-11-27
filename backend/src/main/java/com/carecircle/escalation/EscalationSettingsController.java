package com.carecircle.escalation;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CareCircle;
import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import com.carecircle.circle.EscalationTiming;
import com.carecircle.common.error.ApiException;
import com.carecircle.common.security.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * GET / PUT /api/circles/{id}/escalation-settings: when the missed-dose alerts go out.
 * Everyone in the circle can see the timing; only admins can change it.
 */
@RestController
class EscalationSettingsController {

    record EscalationSettings(
            @NotNull @Min(1) @Max(EscalationTiming.MAX_MINUTES) Integer firstAlertMinutes,
            @NotNull @Min(1) @Max(EscalationTiming.MAX_MINUTES) Integer secondAlertMinutes,
            @NotNull @Min(1) @Max(EscalationTiming.MAX_MINUTES) Integer adminAlertMinutes) {

        static EscalationSettings from(EscalationTiming timing) {
            return new EscalationSettings(timing.firstAlertMinutes(), timing.secondAlertMinutes(),
                    timing.adminAlertMinutes());
        }

        EscalationTiming toTiming() {
            return new EscalationTiming(firstAlertMinutes, secondAlertMinutes, adminAlertMinutes);
        }
    }

    private final CircleAccess access;
    private final AuditLog auditLog;

    EscalationSettingsController(CircleAccess access, AuditLog auditLog) {
        this.access = access;
        this.auditLog = auditLog;
    }

    @GetMapping("/api/circles/{circleId}/escalation-settings")
    @Transactional(readOnly = true)
    public EscalationSettings get(@CurrentUserId Long userId, @PathVariable Long circleId) {
        CareCircle circle = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE).getCircle();
        return EscalationSettings.from(circle.escalationTiming());
    }

    @PutMapping("/api/circles/{circleId}/escalation-settings")
    @Transactional
    public EscalationSettings update(@CurrentUserId Long userId, @PathVariable Long circleId,
                                     @Valid @RequestBody EscalationSettings request) {
        CareCircle circle = access.require(userId, circleId, CirclePermission.MANAGE_SETTINGS).getCircle();
        EscalationTiming timing = request.toTiming();
        if (!timing.isValid()) {
            throw ApiException.badRequest("Each alert must come after the one before it, within 4 hours");
        }
        circle.changeEscalationTiming(timing);
        auditLog.record(circleId, userId, AuditAction.ESCALATION_SETTINGS_CHANGED, Map.of(
                "firstAlertMinutes", timing.firstAlertMinutes(),
                "secondAlertMinutes", timing.secondAlertMinutes(),
                "adminAlertMinutes", timing.adminAlertMinutes()));
        return EscalationSettings.from(timing);
    }
}
