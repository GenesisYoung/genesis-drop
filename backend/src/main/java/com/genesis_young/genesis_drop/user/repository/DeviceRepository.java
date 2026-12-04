package com.genesis_young.genesis_drop.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.user.entity.Device;

public interface DeviceRepository extends JpaRepository<Device, String> {

    List<Device> findByUserIdOrderByDeviceNameAsc(Long userId);

    Optional<Device> findByIdAndUserId(String id, Long userId);
}
