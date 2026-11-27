package com.carecircle.circle;

/**
 * Things a member can do inside a care circle. Code checks permissions, not roles
 * ("can this user LOG_DOSES?" rather than "is this user a CAREGIVER or ADMIN?"), so the
 * role-to-permission table lives in one place: {@link Role}.
 */
public enum CirclePermission {
    VIEW_CIRCLE("view this circle"),
    LOG_DOSES("log doses"),
    WRITE_NOTES("write notes"),
    MANAGE_MEDICATIONS("manage medications"),
    MANAGE_MEMBERS("manage members and invites"),
    MANAGE_SETTINGS("change the circle's settings");

    private final String description;

    CirclePermission(String description) {
        this.description = description;
    }

    /** Human-readable, used in 403 messages: "You don't have permission to log doses". */
    public String description() {
        return description;
    }
}
