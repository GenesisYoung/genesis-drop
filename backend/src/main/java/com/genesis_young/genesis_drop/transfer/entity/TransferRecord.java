package com.genesis_young.genesis_drop.transfer.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "transfer_record_tb")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "file_name", nullable = false)
    private String fileName;
    @Column(name = "file_size", nullable = false)
    private Long fileSize;
    @Column(name = "source_device_id", nullable = false)
    private String sourceDeviceId;
    @Column(name = "target_device_id", nullable = false)
    private String targetDeviceId;
    @Enumerated(EnumType.STRING)
    @Column(name = "transfer_status", nullable = false)
    private TransferStatus transferStatus;
    /** realtime | staged */
    @Column(name = "delivery_mode", nullable = false)
    private String deliveryMode;
    @Column(name = "incoming_transfer_id")
    private Long incomingTransferId;
    @Column(name = "start_time", nullable = false)
    private Instant startTime;
    @Column(name = "end_time")
    private Instant endTime;
}
