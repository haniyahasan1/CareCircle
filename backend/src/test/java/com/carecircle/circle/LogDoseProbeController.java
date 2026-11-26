package com.carecircle.circle;

import com.carecircle.common.security.CurrentUserId;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * TEST-ONLY endpoint (it lives in src/test, so it never ships in the real app).
 *
 * <p>Milestone 2's acceptance criterion is "a VIEWER is blocked from logging doses", but the
 * real POST /api/doses/{id}/administer endpoint arrives in milestone 4. This stand-in runs
 * exactly the check that endpoint will run, {@code require(..., LOG_DOSES)}, through the full
 * HTTP + security stack. Milestone 4 replaces it with tests against the real endpoint.
 */
@RestController
class LogDoseProbeController {

    static final String PATH = "/api/test-only/circles/{circleId}/log-dose-check";

    private final CircleAccess access;

    LogDoseProbeController(CircleAccess access) {
        this.access = access;
    }

    @PostMapping(PATH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void checkCanLogDose(@CurrentUserId Long userId, @PathVariable Long circleId) {
        access.require(userId, circleId, CirclePermission.LOG_DOSES);
    }
}
