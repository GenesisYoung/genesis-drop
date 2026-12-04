package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

public record AuthResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        UserResponse user,
        boolean passkeyRequired,
        String deviceId) {

    public static AuthResponse bearer(String token, Instant expiresAt, UserResponse user, boolean passkeyRequired,
            String deviceId) {
        return new AuthResponse(token, "Bearer", expiresAt, user, passkeyRequired, deviceId);
    }
}
