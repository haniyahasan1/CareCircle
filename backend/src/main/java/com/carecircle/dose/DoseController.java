package com.carecircle.dose;

import com.carecircle.common.security.CurrentUserId;
import com.carecircle.dose.DoseDtos.DoseResponse;
import com.carecircle.dose.DoseDtos.SkipRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/doses/{id}/administer and /skip. Admins and caregivers only (LOG_DOSES).
 *
 * <p>Responses: 200 with the dose; 409 if it was already given or skipped (body says who and
 * when); 422 if it isn't due yet. The optional {@code Idempotency-Key} header makes a retry
 * return the first result instead of a 409.
 */
@RestController
public class DoseController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final DoseActionService doseActions;

    public DoseController(DoseActionService doseActions) {
        this.doseActions = doseActions;
    }

    @PostMapping("/api/doses/{doseId}/administer")
    public DoseResponse administer(@CurrentUserId Long userId, @PathVariable Long doseId,
                                   @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey) {
        return doseActions.administer(userId, doseId, idempotencyKey);
    }

    @PostMapping("/api/doses/{doseId}/skip")
    public DoseResponse skip(@CurrentUserId Long userId, @PathVariable Long doseId,
                             @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
                             @Valid @RequestBody SkipRequest request) {
        return doseActions.skip(userId, doseId, request.reason(), idempotencyKey);
    }
}
