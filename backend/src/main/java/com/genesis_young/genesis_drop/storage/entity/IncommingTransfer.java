package com.genesis_young.genesis_drop.storage.entity;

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
@Table(name = "incomming_transfers")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncommingTransfer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "from_device_id", nullable = false)
    private String fromDeviceId;
    @Column(name = "to_device_id", nullable = false)
    private String toDeviceId;
    @Column(name = "file_name", nullable = false)
    private String fileName;
    @Column(name = "file_size", nullable = false)
    private Long fileSize;
    @Column(name = "file_path", nullable = false)
    private String filePath;
    @Column(name = "content_type")
    private String contentType;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "delivered", nullable = false)
    @Builder.Default
    private boolean delivered = false;
}
