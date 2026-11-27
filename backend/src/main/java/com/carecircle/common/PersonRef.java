package com.carecircle.common;

import com.carecircle.auth.User;

/** A person as shown inside other responses: "assigned to Omar", "given by Sara". */
public record PersonRef(Long userId, String name) {

    /** Null-safe: an unassigned schedule or an un-given dose has no person. */
    public static PersonRef of(User user) {
        return user == null ? null : new PersonRef(user.getId(), user.getName());
    }
}
