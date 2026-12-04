package com.genesis_young.genesis_drop.user.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "device_tb")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Device {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String id;
    @Column(name = "device_name", nullable = false)
    private String deviceName;
    /** 0=unknown, 1=desktop, 2=mobile, 3=tablet */
    @Column(name = "device_type", nullable = false)
    private int deviceType;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "home_path")
    private String homePath;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "last_seen_at")
    private Instant lastSeenAt;
}
