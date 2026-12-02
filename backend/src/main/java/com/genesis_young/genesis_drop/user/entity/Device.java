package com.genesis_young.genesis_drop.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Data;

@Table(name = "device_tb")
@Data
@Builder
public class Device {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String id;
    @Column(name = "device_name")
    private String deviceName;
    @Column(name = "device_type")
    private int deviceType;
    @Column(name = "is_active")
    private boolean isActive;
    @Column(name = "home_path")
    private String homePath;
    @Column(name = "user_id")
    private Long userId;
}
