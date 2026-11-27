package com.carecircle.circle;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.auth.User;
import com.carecircle.auth.UserRepository;
import com.carecircle.circle.CircleDtos.CircleResponse;
import com.carecircle.circle.CircleDtos.CreateInviteRequest;
import com.carecircle.circle.CircleDtos.InviteCreatedResponse;
import com.carecircle.circle.CircleDtos.InvitePreviewResponse;
import com.carecircle.circle.CircleDtos.InviteStatus;
import com.carecircle.circle.CircleDtos.PendingInviteResponse;
import com.carecircle.common.error.ApiException;
import com.carecircle.common.security.SecureTokens;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Inviting people to a circle by link.
 *
 * <p>Flow: an admin creates an invite for an email and role, and gets back a link containing a
 * random token. They send it to the person (by email or text). The person opens the link,
 * signs up or logs in with <em>that same email</em>, and accepts. The token is single use and
 * expires after 72 hours.
 *
 * <p>Requiring the email to match means a forwarded or leaked link is useless to anyone else.
 */
@Service
public class InviteService {

    private final InviteRepository invites;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final CircleAccess access;
    private final InviteProperties properties;
    private final AuditLog auditLog;
    private final Clock clock;

    public InviteService(InviteRepository invites, MembershipRepository memberships, UserRepository users,
                         CircleAccess access, InviteProperties properties, AuditLog auditLog, Clock clock) {
        this.invites = invites;
        this.memberships = memberships;
        this.users = users;
        this.access = access;
        this.properties = properties;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    @Transactional
    public InviteCreatedResponse create(Long adminId, Long circleId, CreateInviteRequest request) {
        Membership admin = access.require(adminId, circleId, CirclePermission.MANAGE_MEMBERS);
        String email = User.normalizeEmail(request.email());
        if (memberships.existsByCircleIdAndUserEmail(circleId, email)) {
            throw ApiException.conflict(email + " is already a member of this circle");
        }

        Instant now = clock.instant();
        String token = SecureTokens.generate();
        Invite invite = invites.save(new Invite(admin.getCircle(), email, request.role(), SecureTokens.hash(token),
                admin.getUser(), now.plus(properties.ttl()), now));

        // The token is a secret: only the email and role go in the permanent log.
        auditLog.record(circleId, adminId, AuditAction.INVITE_CREATED,
                Map.of("inviteId", invite.getId(), "email", email, "role", request.role()));

        String url = properties.frontendBaseUrl() + "/invites/" + token;
        return new InviteCreatedResponse(invite.getId(), invite.getEmail(), invite.getRole(), invite.getExpiresAt(), url);
    }

    @Transactional(readOnly = true)
    public List<PendingInviteResponse> listPending(Long adminId, Long circleId) {
        access.require(adminId, circleId, CirclePermission.MANAGE_MEMBERS);
        return invites.findPending(circleId, clock.instant()).stream()
                .map(i -> new PendingInviteResponse(i.getId(), i.getEmail(), i.getRole(), i.getExpiresAt()))
                .toList();
    }

    /** Public: anyone holding the link can see who invited them and to what. */
    @Transactional(readOnly = true)
    public InvitePreviewResponse preview(String token) {
        Invite invite = findByToken(token);
        InviteStatus status = invite.isAccepted() ? InviteStatus.ACCEPTED
                : invite.isExpired(clock.instant()) ? InviteStatus.EXPIRED
                : InviteStatus.PENDING;
        return new InvitePreviewResponse(invite.getCircle().getRecipientName(), invite.getInvitedBy().getName(),
                invite.getEmail(), invite.getRole(), invite.getExpiresAt(), status);
    }

    @Transactional
    public CircleResponse accept(Long userId, String token) {
        Instant now = clock.instant();
        Invite invite = findByToken(token);
        User user = users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Account no longer exists"));

        if (invite.isAccepted()) {
            throw ApiException.conflict("This invite has already been used");
        }
        if (invite.isExpired(now)) {
            throw ApiException.gone("This invite has expired. Ask the circle admin for a new one.");
        }
        if (!invite.getEmail().equals(user.getEmail())) {
            throw new AccessDeniedException("This invite was sent to " + invite.getEmail()
                    + ". Log in with that email to accept it.");
        }
        Long circleId = invite.getCircle().getId();
        if (memberships.findByCircleIdAndUserId(circleId, userId).isPresent()) {
            throw ApiException.conflict("You are already a member of this circle");
        }

        Integer escalationOrder = invite.getRole().isInEscalationChain()
                ? memberships.findMaxEscalationOrder(circleId) + 1
                : null;
        Membership membership = memberships.save(
                new Membership(user, invite.getCircle(), invite.getRole(), escalationOrder, now));
        invite.markAccepted(user, now);
        auditLog.record(circleId, userId, AuditAction.INVITE_ACCEPTED,
                Map.of("inviteId", invite.getId(), "role", invite.getRole()));
        return CircleResponse.from(membership);
    }

    private Invite findByToken(String token) {
        return invites.findByTokenHash(SecureTokens.hash(token))
                .orElseThrow(() -> ApiException.notFound("This invite link is not valid"));
    }
}
