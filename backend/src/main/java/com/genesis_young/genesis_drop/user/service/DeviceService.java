package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;

@Service
public class DeviceService {
    private final DeviceRepository deviceRepository;
    private final PasskeyCredentialRepository passkeyCredentialRepository;

    public DeviceService(
            DeviceRepository deviceRepository,
            PasskeyCredentialRepository passkeyCredentialRepository) {
        this.deviceRepository = deviceRepository;
        this.passkeyCredentialRepository = passkeyCredentialRepository;
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> listForUser(Long userId) {
        return deviceRepository.findByUserIdOrderByDeviceNameAsc(userId).stream()
                .map(DeviceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Device requireOwnedDevice(String deviceId, Long userId) {
        return deviceRepository.findByIdAndUserId(deviceId, userId)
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
    public void deleteOwnedDevice(String deviceId, Long userId) {
        Device device = requireOwnedDevice(deviceId, userId);
        passkeyCredentialRepository.deleteByDeviceId(deviceId);
        deviceRepository.delete(device);
    }
}
