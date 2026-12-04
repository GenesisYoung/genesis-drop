package com.genesis_young.genesis_drop.user.dto;

import com.genesis_young.genesis_drop.user.entity.User;

/** Public view of a user; never exposes the password hash. */
public record UserResponse(Long id, String username, boolean hasPasskey) {

    public static UserResponse from(User user, boolean hasPasskey) {
        return new UserResponse(user.getId(), user.getUsername(), hasPasskey);
    }
}
