package com.genesis_young.genesis_drop.user.security;

import com.genesis_young.genesis_drop.user.entity.User;

/**
 * The authenticated caller.
 *
 * @param deviceId the bound device (JWT "did"), or null before this browser is bound
 */
public record AuthPrincipal(User user, String deviceId, AuthMethod method) {

    public Long userId() {
        return user.getId();
    }

    public boolean isDeviceBound() {
        return deviceId != null;
    }
}
