package com.carecircle.circle;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The authorization check for everything inside a circle.
 *
 * <p>Every service method that touches circle data starts with:
 * <pre>
 * circleAccess.require(userId, circleId, CirclePermission.LOG_DOSES);
 * </pre>
 * It looks up the caller's membership in <em>that specific circle</em> and throws
 * {@link AccessDeniedException} (turned into HTTP 403) if they aren't a member or their role
 * lacks the permission. Being an ADMIN of circle 1 gives no rights in circle 2.
 *
 * <p>Non-members get 403 even if the circle doesn't exist, so the API doesn't reveal which
 * circle ids exist.
 *
 * <p>The check lives in the service layer, not the controller, so any future caller of the
 * service (a scheduled job, a WebSocket handler) goes through the same rule.
 */
@Component
public class CircleAccess {

    private final MembershipRepository memberships;

    public CircleAccess(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    /** @return the caller's membership, for services that also need their role. */
    @Transactional(readOnly = true)
    public Membership require(Long userId, Long circleId, CirclePermission permission) {
        Membership membership = memberships.findByCircleIdAndUserId(circleId, userId)
                .orElseThrow(() -> new AccessDeniedException("You are not a member of this care circle"));
        if (!membership.can(permission)) {
            throw new AccessDeniedException("You don't have permission to " + permission.description());
        }
        return membership;
    }
}
