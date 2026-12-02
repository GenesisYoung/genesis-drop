package com.genesis_young.genesis_drop.transfer.entity;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Data;

@Table(name = "transfer_record_tb")
@Data
@Builder
public class TransferRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "user_id")
    private Long userId;
    @Column(name = "file_id")
    private Long fileId;
    @Column(name = "source_device_id")
    private Long sourceDeviceId;
    @Column(name = "target_device_id")
    private Long targetDeviceId;
    @Column(name = "transfer_status")
    private TransferStatus transferStatus;
    @Column(name = "start_time")
    private Long startTime;
    @Column(name = "end_time")
    private Long endTime;
}
