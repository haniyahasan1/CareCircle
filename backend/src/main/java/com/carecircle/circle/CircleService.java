package com.carecircle.circle;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.auth.User;
import com.carecircle.auth.UserRepository;
import com.carecircle.circle.CircleDtos.CircleResponse;
import com.carecircle.circle.CircleDtos.CreateCircleRequest;
import com.carecircle.common.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;

/** Creating circles and listing the circles a user belongs to. */
@Service
public class CircleService {

    private final CareCircleRepository circles;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final CircleAccess access;
    private final AuditLog auditLog;
    private final Clock clock;

    public CircleService(CareCircleRepository circles, MembershipRepository memberships, UserRepository users,
                         CircleAccess access, AuditLog auditLog, Clock clock) {
        this.circles = circles;
        this.memberships = memberships;
        this.users = users;
        this.access = access;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * The creator becomes the circle's first ADMIN and first in the escalation chain.
     * {@code @Transactional}: the circle and the membership are saved together. If the second
     * insert failed, the first would be rolled back, so there's never a circle with no admin.
     */
    @Transactional
    public CircleResponse create(Long userId, CreateCircleRequest request) {
        User creator = users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Account no longer exists"));
        CareCircle circle = circles.save(new CareCircle(request.recipientName().trim(), request.recipientTimezone(),
                creator, clock.instant()));
        Membership membership = memberships.save(new Membership(creator, circle, Role.ADMIN, 1, clock.instant()));
        auditLog.record(circle.getId(), userId, AuditAction.CIRCLE_CREATED,
                Map.of("recipientName", circle.getRecipientName(), "timezone", circle.getRecipientTimezone()));
        return CircleResponse.from(membership);
    }

    @Transactional(readOnly = true)
    public List<CircleResponse> listForUser(Long userId) {
        return memberships.findAllForUserWithCircle(userId).stream()
                .map(CircleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public CircleResponse get(Long userId, Long circleId) {
        Membership membership = access.require(userId, circleId, CirclePermission.VIEW_CIRCLE);
        return CircleResponse.from(membership);
    }
}
