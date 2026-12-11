package com.genesis_young.genesis_drop.user.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ExpiringStore;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceChallengeResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.security.DeviceKeys;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * Proof of possession of a device key.
 *
 * <ol>
 * <li>{@code POST /api/devices/challenge {deviceId}} returns a random challenge (2 min, single use)
 * bound to the caller's user and that device.</li>
 * <li>The browser signs {@link #proofMessage} with its non-extractable key and sends
 * {@code X-Device-Proof: <deviceId>.<challenge>.<signature>}.</li>
 * </ol>
 *
 * A copied device id (e.g. from localStorage) is useless without the private key,
 * which cannot be exported from IndexedDB.
 */
@Service
public class DeviceProofService {
    public static final Duration CHALLENGE_TTL = Duration.ofMinutes(2);
    private static final String PROOF_PREFIX = "genesis-drop/device-proof/v1";

    private record PendingProof(Long userId, String deviceId) {
    }

    private final DeviceRepository deviceRepository;
    private final SecureRandom random = new SecureRandom();
    private final ExpiringStore<PendingProof> challenges = new ExpiringStore<>(CHALLENGE_TTL, 50_000);

    public DeviceProofService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public static String proofMessage(String deviceId, String challenge) {
        return PROOF_PREFIX + "\n" + deviceId + "\n" + challenge;
    }

    @Transactional(readOnly = true)
    public DeviceChallengeResponse issueChallenge(AuthPrincipal principal, String deviceId) {
        if (principal.isDeviceBound() && !principal.deviceId().equals(deviceId)) {
            throw new AuthenticationException("Token is bound to a different device");
        }
        Device device = activeKeyedDevice(principal.userId(), deviceId);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String challenge = Base64UrlUtil.encodeToString(bytes);
        challenges.put(challenge, new PendingProof(principal.userId(), device.getId()));
        return new DeviceChallengeResponse(device.getId(), challenge, Instant.now().plus(CHALLENGE_TTL));
    }

    /** Verifies an X-Device-Proof header and returns the proven device id. */
    @Transactional(readOnly = true)
    public String verify(AuthPrincipal principal, String header) {
        if (header == null || header.isBlank()) {
            throw new AuthenticationException("Device proof required");
        }
        String[] parts = header.trim().split("\\.");
        if (parts.length != 3) {
            throw new AuthenticationException("Malformed device proof");
        }
        String deviceId = parts[0];
        String challenge = parts[1];
        String signature = parts[2];
        PendingProof pending = challenges.consume(challenge)
                .orElseThrow(() -> new AuthenticationException("Device proof expired or already used"));
        if (!pending.userId().equals(principal.userId()) || !pending.deviceId().equals(deviceId)) {
            throw new AuthenticationException("Device proof does not match this session");
        }
        if (principal.isDeviceBound() && !principal.deviceId().equals(deviceId)) {
            throw new AuthenticationException("Token is bound to a different device");
        }
        Device device = activeKeyedDevice(principal.userId(), deviceId);
        if (!DeviceKeys.verify(device.getPublicKey(), proofMessage(deviceId, challenge), signature)) {
            throw new AuthenticationException("Device proof signature is invalid");
        }
        return deviceId;
    }

    private Device activeKeyedDevice(Long userId, String deviceId) {
        Device device = deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(deviceId, userId)
                .orElseThrow(() -> new AuthenticationException("Device not found or revoked"));
        if (!device.hasKey()) {
            throw new AuthenticationException("This device has no device key yet; sign in with a passkey to upgrade it");
        }
        return device;
    }
}
