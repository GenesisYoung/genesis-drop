package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

/**
 * @param deviceRequired this browser still has to be bound to a device (passkey,
 *        approval or recovery code) before it can send or receive files
 * @param passkeyRequired same value as {@code deviceRequired}; kept for older clients
 * @param deviceId the bound device, when the token carries one
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        UserResponse user,
        boolean passkeyRequired,
        boolean deviceRequired,
        String deviceId) {

    public static AuthResponse bearer(String token, Instant expiresAt, UserResponse user, String deviceId) {
        boolean deviceRequired = deviceId == null;
        return new AuthResponse(token, "Bearer", expiresAt, user, deviceRequired, deviceRequired, deviceId);
    }
}
