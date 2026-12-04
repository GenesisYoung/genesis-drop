package com.genesis_young.genesis_drop.transfer.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class TransferRetentionJob {

    private final TransferService transferService;

    @Scheduled(fixedDelayString = "${genesis-drop.transfer.cleanup-interval-ms:900000}")
    public void purgeExpiredTransfers() {
        int removed = transferService.purgeExpired();
        if (removed > 0) {
            log.info("Purged {} expired staged transfer(s)", removed);
        }
    }
}
