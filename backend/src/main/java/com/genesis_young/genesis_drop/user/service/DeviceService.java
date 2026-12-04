package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.user.dto.DeviceRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;

@Service
public class DeviceService {
    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    @Transactional
    public DeviceResponse register(Long userId, DeviceRequest request) {
        Device device = Device.builder()
                .deviceName(request.deviceName().trim())
                .deviceType(request.deviceType() == null ? 0 : request.deviceType())
                .active(false)
                .homePath(request.homePath())
                .userId(userId)
                .lastSeenAt(Instant.now())
                .build();
        return DeviceResponse.from(deviceRepository.save(device));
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
        deviceRepository.delete(device);
    }

    /** Legacy helper kept for existing call sites. */
    public void deleteDeviceById(String deviceId) {
        deviceRepository.deleteById(deviceId);
    }

    public String newDevice(String deviceName, int deviceType, boolean isActive, String homePath, Long userId) {
        Device device = Device.builder()
                .deviceName(deviceName)
                .deviceType(deviceType)
                .active(isActive)
                .homePath(homePath)
                .userId(userId)
                .lastSeenAt(Instant.now())
                .build();
        deviceRepository.save(device);
        return device.getId();
    }
}
