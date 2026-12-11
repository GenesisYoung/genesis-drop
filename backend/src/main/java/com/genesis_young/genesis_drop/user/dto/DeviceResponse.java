package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

import com.genesis_young.genesis_drop.user.entity.Device;

/**
 * @param boundVia passkey | approval | recovery | legacy
 * @param hasKey false for legacy devices that have not been upgraded yet
 */
public record DeviceResponse(
        String id,
        String deviceName,
        int deviceType,
        boolean online,
        String homePath,
        Instant lastSeenAt,
        Instant createdAt,
        String boundVia,
        boolean hasKey) {

    public static DeviceResponse from(Device device) {
        return new DeviceResponse(
                device.getId(),
                device.getDeviceName(),
                device.getDeviceType(),
                device.isActive(),
                device.getHomePath(),
                device.getLastSeenAt(),
                device.getCreatedAt(),
                device.getBoundVia(),
                device.hasKey());
    }
}
