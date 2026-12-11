package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.genesis_young.genesis_drop.user.dto.DeviceKeyRequest;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.security.DeviceKeys;

/**
 * Turns a browser into a {@link Device} with a device key. Every binding path
 * (passkey ceremony, approval from another device, recovery code) ends here, so all
 * devices look the same afterwards.
 */
@Service
public class DeviceBindingService {
    private final DeviceRepository deviceRepository;
    private final SecurityProperties properties;
    private final AuditService auditService;

    public DeviceBindingService(DeviceRepository deviceRepository, SecurityProperties properties,
            AuditService auditService) {
        this.deviceRepository = deviceRepository;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Transactional
    public Device bindNew(User user, DeviceKeyRequest key, String boundVia, ClientInfo client) {
        String publicKey = DeviceKeys.requireValidPublicKey(key.publicKey(), key.keyAlg());
        Instant now = Instant.now();
        Device device = deviceRepository.save(Device.builder()
                .deviceName(name(key.deviceName()))
                .deviceType(type(key.deviceType()))
                .active(false)
                .userId(user.getId())
                .lastSeenAt(now)
                .createdAt(now)
                .publicKey(publicKey)
                .keyAlg(DeviceKeys.ALG_ES256)
                .boundVia(boundVia)
                .build());
        AuditService.Type type = Device.BOUND_VIA_APPROVAL.equals(boundVia)
                ? AuditService.Type.DEVICE_APPROVED
                : AuditService.Type.DEVICE_BOUND;
        auditService.record(user.getId(), type, device.getDeviceName() + " via " + boundVia, device.getId(), client);
        return device;
    }

    /**
     * After a successful passkey assertion: if the browser still carries the id of a
     * legacy (key-less) device and the asserted passkey is the one that device was
     * created with, attach the key to that device so it keeps its id. Otherwise
     * create a new device. The passkey proves the user; it no longer decides the device.
     */
    @Transactional
    public Device bindAfterPasskey(User user, PasskeyCredential credential, DeviceKeyRequest key,
            String legacyDeviceId, ClientInfo client) {
        if (properties.legacyDeviceUpgrade() && legacyDeviceId != null && !legacyDeviceId.isBlank()
                && legacyDeviceId.equals(credential.getDeviceId())) {
            Device legacy = deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(legacyDeviceId, user.getId())
                    .filter(d -> !d.hasKey())
                    .orElse(null);
            if (legacy != null) {
                legacy.setPublicKey(DeviceKeys.requireValidPublicKey(key.publicKey(), key.keyAlg()));
                legacy.setKeyAlg(DeviceKeys.ALG_ES256);
                legacy.setBoundVia(Device.BOUND_VIA_PASSKEY);
                legacy.setLastSeenAt(Instant.now());
                deviceRepository.save(legacy);
                auditService.record(user.getId(), AuditService.Type.DEVICE_UPGRADED,
                        legacy.getDeviceName() + " received a device key", legacy.getId(), client);
                return legacy;
            }
        }
        return bindNew(user, key, Device.BOUND_VIA_PASSKEY, client);
    }

    private static String name(String requested) {
        if (requested == null || requested.isBlank()) {
            return "Web browser";
        }
        String trimmed = requested.trim();
        return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
    }

    private static int type(Integer requested) {
        return requested == null || requested < 0 || requested > 3 ? 1 : requested;
    }
}
