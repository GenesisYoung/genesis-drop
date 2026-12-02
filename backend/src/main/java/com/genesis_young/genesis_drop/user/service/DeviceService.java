package com.genesis_young.genesis_drop.user.service;

import org.springframework.stereotype.Service;

import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;

@Service
public class DeviceService {
    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public void deleteDeviceById(String deviceId) {
        deviceRepository.deleteById(deviceId);
    }

    public String newDevice(String deviceName, int deviceType, boolean isActive, String homePath, Long userId) {
        Device device = Device.builder()
                .deviceName(deviceName)
                .deviceType(deviceType)
                .isActive(isActive)
                .homePath(homePath)
                .userId(userId)
                .build();
        deviceRepository.save(device);
        return device.getId();
    }
}
