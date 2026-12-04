package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

import com.genesis_young.genesis_drop.user.entity.Device;

public record DeviceResponse(
        String id,
        String deviceName,
        int deviceType,
        boolean online,
        String homePath,
        Instant lastSeenAt) {

    public static DeviceResponse from(Device device) {
        return new DeviceResponse(
                device.getId(),
                device.getDeviceName(),
                device.getDeviceType(),
                device.isActive(),
                device.getHomePath(),
                device.getLastSeenAt());
    }
}
