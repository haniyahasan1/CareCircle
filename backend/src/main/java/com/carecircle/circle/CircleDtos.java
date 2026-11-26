package com.carecircle.circle;

import com.carecircle.common.validation.ValidTimeZone;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request and response bodies for circles, members and invites. */
public final class CircleDtos {

    private CircleDtos() {
    }

    public record CreateCircleRequest(
            @NotBlank @Size(max = 100) String recipientName,
            @NotBlank @ValidTimeZone String recipientTimezone) {
    }

    /** A circle as seen by the current user, including their own role in it. */
    public record CircleResponse(Long id, String recipientName, String recipientTimezone, Role myRole) {

        static CircleResponse from(Membership membership) {
            CareCircle circle = membership.getCircle();
            return new CircleResponse(circle.getId(), circle.getRecipientName(), circle.getRecipientTimezone(),
                    membership.getRole());
        }
    }

    public record MemberResponse(Long userId, String name, String email, Role role, Integer escalationOrder) {

        static MemberResponse from(Membership membership) {
            return new MemberResponse(membership.getUser().getId(), membership.getUser().getName(),
                    membership.getUser().getEmail(), membership.getRole(), membership.getEscalationOrder());
        }
    }

    public record ChangeRoleRequest(@NotNull Role role) {
    }

    /** The complete escalation chain in order: userIds[0] is contacted first. */
    public record EscalationOrderRequest(@NotEmpty List<@NotNull Long> userIds) {
    }

    public record CreateInviteRequest(@NotBlank @Email @Size(max = 255) String email, @NotNull Role role) {
    }

    /** Returned once, when the invite is created: inviteUrl contains the secret token. */
    public record InviteCreatedResponse(Long id, String email, Role role, Instant expiresAt, String inviteUrl) {
    }

    /** A pending invite in the admin's list. The token isn't included: it was only shown once. */
    public record PendingInviteResponse(Long id, String email, Role role, Instant expiresAt) {
    }

    public enum InviteStatus { PENDING, ACCEPTED, EXPIRED }

    /** What someone sees when they open an invite link, before accepting. */
    public record InvitePreviewResponse(String recipientName, String invitedByName, String email, Role role,
                                        Instant expiresAt, InviteStatus status) {
    }
}
