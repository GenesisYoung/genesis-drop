package com.genesis_young.genesis_drop.transfer.service;

import java.time.Instant;
import java.util.List;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.storage.entity.IncommingTransfer;
import com.genesis_young.genesis_drop.storage.repository.ImcommingTransferRepository;

/**
 * Breaks the SocketService ↔ TransferService cycle when notifying a device of
 * staged files after reconnect.
 */
@Component
public class TransferDeliveryNotifier {

    private final ImcommingTransferRepository incomingTransferRepository;
    private final SocketService socketService;

    public TransferDeliveryNotifier(
            ImcommingTransferRepository incomingTransferRepository,
            @Lazy SocketService socketService) {
        this.incomingTransferRepository = incomingTransferRepository;
        this.socketService = socketService;
    }

    public void notifyPendingTransfers(String deviceId) {
        List<IncommingTransfer> pending = incomingTransferRepository
                .findByToDeviceIdAndDeliveredFalseAndExpiresAtAfter(deviceId, Instant.now());
        if (!pending.isEmpty()) {
            socketService.sendPendingTransfers(deviceId, pending);
        }
    }
}
