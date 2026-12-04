package com.genesis_young.genesis_drop.transfer.dto;

import java.time.Instant;

import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.transfer.entity.TransferRecord;
import com.genesis_young.genesis_drop.transfer.entity.TransferStatus;

public record TransferResponse(
        Long id,
        String fileName,
        Long fileSize,
        String sourceDeviceId,
        String targetDeviceId,
        TransferStatus status,
        String deliveryMode,
        Long incomingTransferId,
        Instant startTime,
        Instant endTime,
        Instant expiresAt) {

    public static TransferResponse from(TransferRecord record, Instant expiresAt) {
        return new TransferResponse(
                record.getId(),
                record.getFileName(),
                record.getFileSize(),
                record.getSourceDeviceId(),
                record.getTargetDeviceId(),
                record.getTransferStatus(),
                record.getDeliveryMode(),
                record.getIncomingTransferId(),
                record.getStartTime(),
                record.getEndTime(),
                expiresAt);
    }

    public static TransferResponse pending(IncommingTransfer incoming) {
        return new TransferResponse(
                incoming.getId(),
                incoming.getFileName(),
                incoming.getFileSize(),
                incoming.getFromDeviceId(),
                incoming.getToDeviceId(),
                TransferStatus.PENDING,
                "staged",
                incoming.getId(),
                incoming.getCreatedAt(),
                null,
                incoming.getExpiresAt());
    }
}
