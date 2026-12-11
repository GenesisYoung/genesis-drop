package com.genesis_young.genesis_drop.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.user.entity.Device;

public interface DeviceRepository extends JpaRepository<Device, String> {

    List<Device> findByUserIdAndRevokedAtIsNullOrderByDeviceNameAsc(Long userId);

    Optional<Device> findByIdAndUserIdAndRevokedAtIsNull(String id, Long userId);

    long countByUserIdAndRevokedAtIsNull(Long userId);
}
