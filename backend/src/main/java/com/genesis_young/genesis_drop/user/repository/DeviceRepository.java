package com.genesis_young.genesis_drop.user.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.genesis_young.genesis_drop.user.entity.Device;

public interface DeviceRepository extends JpaRepository<Device, String> {

}
