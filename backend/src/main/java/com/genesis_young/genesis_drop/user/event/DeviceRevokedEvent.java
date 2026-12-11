package com.genesis_young.genesis_drop.user.event;

/** Published when a device is revoked so live connections (WebSocket) can be closed. */
public record DeviceRevokedEvent(String deviceId) {
}
