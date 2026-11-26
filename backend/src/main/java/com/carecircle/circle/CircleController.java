package com.carecircle.circle;

import com.carecircle.circle.CircleDtos.ChangeRoleRequest;
import com.carecircle.circle.CircleDtos.CircleResponse;
import com.carecircle.circle.CircleDtos.CreateCircleRequest;
import com.carecircle.circle.CircleDtos.CreateInviteRequest;
import com.carecircle.circle.CircleDtos.EscalationOrderRequest;
import com.carecircle.circle.CircleDtos.InviteCreatedResponse;
import com.carecircle.circle.CircleDtos.InvitePreviewResponse;
import com.carecircle.circle.CircleDtos.MemberResponse;
import com.carecircle.circle.CircleDtos.PendingInviteResponse;
import com.carecircle.common.security.CurrentUserId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoints for circles, members and invites. Every circle-scoped method passes the caller's
 * id to the service, which checks their permission in that circle (see CircleAccess).
 */
@RestController
public class CircleController {

    private final CircleService circleService;
    private final MembershipService membershipService;
    private final InviteService inviteService;

    public CircleController(CircleService circleService, MembershipService membershipService,
                            InviteService inviteService) {
        this.circleService = circleService;
        this.membershipService = membershipService;
        this.inviteService = inviteService;
    }

    // ----- Circles -----

    @PostMapping("/api/circles")
    @ResponseStatus(HttpStatus.CREATED)
    public CircleResponse create(@CurrentUserId Long userId, @Valid @RequestBody CreateCircleRequest request) {
        return circleService.create(userId, request);
    }

    @GetMapping("/api/circles")
    public List<CircleResponse> myCircles(@CurrentUserId Long userId) {
        return circleService.listForUser(userId);
    }

    @GetMapping("/api/circles/{circleId}")
    public CircleResponse get(@CurrentUserId Long userId, @PathVariable Long circleId) {
        return circleService.get(userId, circleId);
    }

    // ----- Members -----

    @GetMapping("/api/circles/{circleId}/members")
    public List<MemberResponse> members(@CurrentUserId Long userId, @PathVariable Long circleId) {
        return membershipService.list(userId, circleId);
    }

    @PatchMapping("/api/circles/{circleId}/members/{memberUserId}")
    public MemberResponse changeRole(@CurrentUserId Long userId, @PathVariable Long circleId,
                                     @PathVariable Long memberUserId, @Valid @RequestBody ChangeRoleRequest request) {
        return membershipService.changeRole(userId, circleId, memberUserId, request.role());
    }

    @DeleteMapping("/api/circles/{circleId}/members/{memberUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@CurrentUserId Long userId, @PathVariable Long circleId,
                             @PathVariable Long memberUserId) {
        membershipService.remove(userId, circleId, memberUserId);
    }

    @PutMapping("/api/circles/{circleId}/escalation-order")
    public List<MemberResponse> reorderChain(@CurrentUserId Long userId, @PathVariable Long circleId,
                                             @Valid @RequestBody EscalationOrderRequest request) {
        return membershipService.reorderChain(userId, circleId, request.userIds());
    }

    // ----- Invites -----

    @PostMapping("/api/circles/{circleId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteCreatedResponse invite(@CurrentUserId Long userId, @PathVariable Long circleId,
                                        @Valid @RequestBody CreateInviteRequest request) {
        return inviteService.create(userId, circleId, request);
    }

    @GetMapping("/api/circles/{circleId}/invites")
    public List<PendingInviteResponse> pendingInvites(@CurrentUserId Long userId, @PathVariable Long circleId) {
        return inviteService.listPending(userId, circleId);
    }

    /** Public (see SecurityConfig): shown on the invite page before the person logs in. */
    @GetMapping("/api/invites/{token}")
    public InvitePreviewResponse previewInvite(@PathVariable String token) {
        return inviteService.preview(token);
    }

    @PostMapping("/api/invites/{token}/accept")
    public CircleResponse acceptInvite(@CurrentUserId Long userId, @PathVariable String token) {
        return inviteService.accept(userId, token);
    }
}
