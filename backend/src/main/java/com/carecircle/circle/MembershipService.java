package com.carecircle.circle;

import com.carecircle.audit.AuditAction;
import com.carecircle.audit.AuditLog;
import com.carecircle.circle.CircleDtos.MemberResponse;
import com.carecircle.common.error.ApiException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Listing members, changing roles, removing members, and ordering the escalation chain.
 *
 * <p>Two rules are kept true after every change:
 * <ol>
 *   <li>Every circle has at least one ADMIN (otherwise nobody could manage it).</li>
 *   <li>The escalation chain is exactly the ADMIN and CAREGIVER members, numbered 1..n with no gaps.</li>
 * </ol>
 */
@Service
public class MembershipService {

    /** Chain members first in chain order, then everyone else alphabetically. */
    private static final Comparator<Membership> DISPLAY_ORDER = Comparator
            .comparing(Membership::getEscalationOrder, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(m -> m.getUser().getName(), String.CASE_INSENSITIVE_ORDER);

    private final MembershipRepository memberships;
    private final CircleAccess access;
    private final ApplicationEventPublisher events;
    private final AuditLog auditLog;

    public MembershipService(MembershipRepository memberships, CircleAccess access,
                             ApplicationEventPublisher events, AuditLog auditLog) {
        this.memberships = memberships;
        this.access = access;
        this.events = events;
        this.auditLog = auditLog;
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(Long userId, Long circleId) {
        access.require(userId, circleId, CirclePermission.VIEW_CIRCLE);
        return memberships.findAllInCircleWithUser(circleId).stream()
                .sorted(DISPLAY_ORDER)
                .map(MemberResponse::from)
                .toList();
    }

    @Transactional
    public MemberResponse changeRole(Long adminId, Long circleId, Long memberUserId, Role newRole) {
        access.require(adminId, circleId, CirclePermission.MANAGE_MEMBERS);
        Membership member = findMember(circleId, memberUserId);

        if (member.getRole() == Role.ADMIN && newRole != Role.ADMIN) {
            ensureAnotherAdminExists(circleId);
        }

        Role oldRole = member.getRole();
        boolean wasInChain = oldRole.isInEscalationChain();
        member.changeRole(newRole);
        auditLog.record(circleId, adminId, AuditAction.MEMBER_ROLE_CHANGED,
                Map.of("userId", memberUserId, "from", oldRole, "to", newRole));

        if (wasInChain && !newRole.isInEscalationChain()) {
            member.setEscalationOrder(null);
            renumberChain(circleId);
            events.publishEvent(new MemberLeftChainEvent(circleId, memberUserId));
        } else if (!wasInChain && newRole.isInEscalationChain()) {
            // Newly able to log doses: add them to the end of the chain.
            member.setEscalationOrder(memberships.findMaxEscalationOrder(circleId) + 1);
        }
        return MemberResponse.from(member);
    }

    @Transactional
    public void remove(Long adminId, Long circleId, Long memberUserId) {
        access.require(adminId, circleId, CirclePermission.MANAGE_MEMBERS);
        Membership member = findMember(circleId, memberUserId);
        if (member.getRole() == Role.ADMIN) {
            ensureAnotherAdminExists(circleId);
        }
        boolean wasInChain = member.getRole().isInEscalationChain();
        auditLog.record(circleId, adminId, AuditAction.MEMBER_REMOVED,
                Map.of("userId", memberUserId, "role", member.getRole()));
        memberships.delete(member);
        memberships.flush(); // run the DELETE now so renumberChain doesn't see the removed member
        renumberChain(circleId);
        if (wasInChain) {
            // Lets other features react (e.g. un-assign their schedules) without this class knowing them.
            events.publishEvent(new MemberLeftChainEvent(circleId, memberUserId));
        }
    }

    /**
     * Replaces the whole chain order at once. The request must list every ADMIN and CAREGIVER
     * exactly once. Sending the complete list (instead of "move Sara up one") means two admins
     * editing at the same time can't produce a half-applied, inconsistent order.
     */
    @Transactional
    public List<MemberResponse> reorderChain(Long adminId, Long circleId, List<Long> orderedUserIds) {
        access.require(adminId, circleId, CirclePermission.MANAGE_MEMBERS);
        List<Membership> chain = memberships.findEscalationChain(circleId);

        Set<Long> expected = new HashSet<>(chain.stream().map(m -> m.getUser().getId()).toList());
        if (orderedUserIds.size() != expected.size() || !expected.equals(new HashSet<>(orderedUserIds))) {
            throw ApiException.badRequest("The order must list every admin and caregiver exactly once");
        }

        // Build userId -> position once (O(n)) so each lookup below is O(1). Calling
        // orderedUserIds.indexOf(...) inside the loop would rescan the list every time: O(n^2).
        Map<Long, Integer> positionOf = new HashMap<>();
        for (int i = 0; i < orderedUserIds.size(); i++) {
            positionOf.put(orderedUserIds.get(i), i + 1);
        }
        for (Membership member : chain) {
            member.setEscalationOrder(positionOf.get(member.getUser().getId()));
        }
        auditLog.record(circleId, adminId, AuditAction.ESCALATION_ORDER_CHANGED, Map.of("userIds", orderedUserIds));
        // The unique (circle_id, escalation_order) constraint is DEFERRABLE, so temporary
        // duplicates during these updates are fine; it's checked once at commit.
        return list(adminId, circleId);
    }

    private Membership findMember(Long circleId, Long userId) {
        return memberships.findByCircleIdAndUserId(circleId, userId)
                .orElseThrow(() -> ApiException.notFound("That person is not a member of this circle"));
    }

    private void ensureAnotherAdminExists(Long circleId) {
        if (memberships.countByCircleIdAndRole(circleId, Role.ADMIN) <= 1) {
            throw ApiException.conflict("A circle needs at least one admin. Make someone else an admin first.");
        }
    }

    /** Closes gaps after someone leaves the chain: 1, 3, 4 becomes 1, 2, 3. */
    private void renumberChain(Long circleId) {
        List<Membership> chain = memberships.findEscalationChain(circleId);
        for (int i = 0; i < chain.size(); i++) {
            chain.get(i).setEscalationOrder(i + 1);
        }
    }
}
