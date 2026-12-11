package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.event.DeviceRevokedEvent;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;

@Service
public class DeviceService {
    private final DeviceRepository deviceRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;
    private final AccountPolicy accountPolicy;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;

    public DeviceService(
            DeviceRepository deviceRepository,
            PasskeyCredentialRepository passkeyCredentialRepository,
            AccountPolicy accountPolicy,
            AuditService auditService,
            ApplicationEventPublisher events) {
        this.deviceRepository = deviceRepository;
        this.passkeyCredentialRepository = passkeyCredentialRepository;
        this.accountPolicy = accountPolicy;
        this.auditService = auditService;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> listForUser(Long userId) {
        return deviceRepository.findByUserIdAndRevokedAtIsNullOrderByDeviceNameAsc(userId).stream()
                .map(DeviceResponse::from)
                .toList();
    }

    /** A device of this user that has not been revoked. */
    @Transactional(readOnly = true)
    public Device requireOwnedDevice(String deviceId, Long userId) {
        if (deviceId == null) {
            throw new AuthenticationException("Device not found for this account");
        }
        return deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(deviceId, userId)
                .orElseThrow(() -> new AuthenticationException("Device not found for this account"));
    }

    @Transactional
    public void setOnline(String deviceId, boolean online) {
        deviceRepository.findById(deviceId).ifPresent(device -> {
            device.setActive(online);
            device.setLastSeenAt(Instant.now());
            deviceRepository.save(device);
        });
    }

    @Transactional
    public DeviceResponse rename(Long userId, String deviceId, String name, ClientInfo client) {
        Device device = requireOwnedDevice(deviceId, userId);
        String old = device.getDeviceName();
        device.setDeviceName(name.trim());
        deviceRepository.save(device);
        auditService.record(userId, AuditService.Type.DEVICE_RENAMED, old + " -> " + device.getDeviceName(),
                deviceId, client);
        return DeviceResponse.from(device);
    }

    /**
     * Revokes a device: its key stops working, tokens bound to it are rejected and its
     * socket is closed. The row is kept (revoked_at) so transfer history still makes sense.
     * Passkeys registered from it are account-level and stay valid unless
     * {@code revokeCredentials} is set; they are only unlinked.
     */
    @Transactional
    public void revoke(Long userId, String deviceId, boolean revokeCredentials, ClientInfo client) {
        Device device = requireOwnedDevice(deviceId, userId);
        accountPolicy.assertMayRevokeDevice(userId);
        List<PasskeyCredential> linked = passkeyCredentialRepository.findByDeviceId(deviceId);
        if (revokeCredentials) {
            for (PasskeyCredential credential : linked) {
                accountPolicy.assertMayRevokeCredential(userId);
                passkeyCredentialRepository.delete(credential);
                passkeyCredentialRepository.flush();
                auditService.record(userId, AuditService.Type.CREDENTIAL_REVOKED,
                        label(credential) + " (with device)", deviceId, client);
            }
        } else {
            passkeyCredentialRepository.unlinkDevice(deviceId);
        }
        device.setRevokedAt(Instant.now());
        device.setActive(false);
        deviceRepository.save(device);
        auditService.record(userId, AuditService.Type.DEVICE_REVOKED, device.getDeviceName(), deviceId, client);
        events.publishEvent(new DeviceRevokedEvent(deviceId));
    }

    private static String label(PasskeyCredential credential) {
        return credential.getLabel() != null ? credential.getLabel() : "passkey";
    }
}
