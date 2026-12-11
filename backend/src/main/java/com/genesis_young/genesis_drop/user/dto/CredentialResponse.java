package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;

/**
 * A passkey as shown in Security settings.
 *
 * @param syncState "synced" (backup state set), "syncable" (backup eligible), "device-bound", or "unknown"
 *        for passkeys registered before this was recorded
 */
public record CredentialResponse(
        String id,
        String label,
        Instant createdAt,
        Instant lastUsedAt,
        Boolean backupEligible,
        Boolean backupState,
        String syncState,
        Boolean userVerified,
        List<String> transports,
        String deviceId,
        String deviceName) {

    public static CredentialResponse from(PasskeyCredential c, String deviceName) {
        String syncState;
        if (c.getBackupEligible() == null) {
            syncState = "unknown";
        } else if (Boolean.TRUE.equals(c.getBackupState())) {
            syncState = "synced";
        } else if (Boolean.TRUE.equals(c.getBackupEligible())) {
            syncState = "syncable";
        } else {
            syncState = "device-bound";
        }
        List<String> transports = c.getTransports() == null || c.getTransports().isBlank()
                ? List.of()
                : Arrays.stream(c.getTransports().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new CredentialResponse(
                c.getCredentialId(),
                c.getLabel(),
                c.getCreatedAt(),
                c.getLastUsedAt(),
                c.getBackupEligible(),
                c.getBackupState(),
                syncState,
                c.getUvInitialized(),
                transports,
                c.getDeviceId(),
                deviceName);
    }
}
