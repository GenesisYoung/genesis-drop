package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class DeviceDtos {
    private DeviceDtos() {
    }

    public record RenameDeviceRequest(@NotBlank @Size(max = 100) String deviceName) {
    }

    public record DeviceChallengeRequest(@NotBlank @Size(max = 255) String deviceId) {
    }

    /** Sign {@code "genesis-drop/device-proof/v1\n" + deviceId + "\n" + challenge} with the device key. */
    public record DeviceChallengeResponse(String deviceId, String challenge, Instant expiresAt) {
    }

    public record DeviceSessionResponse(DeviceResponse device, AuthResponse auth) {
    }
}
