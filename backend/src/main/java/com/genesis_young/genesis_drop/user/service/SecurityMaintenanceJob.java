package com.genesis_young.genesis_drop.user.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/** Deletes pairing requests that expired more than a day ago. */
@Component
@Slf4j
public class SecurityMaintenanceJob {
    private final PairingService pairingService;

    public SecurityMaintenanceJob(PairingService pairingService) {
        this.pairingService = pairingService;
    }

    @Scheduled(fixedDelayString = "${genesis-drop.security.cleanup-interval-ms:3600000}")
    public void purge() {
        int removed = pairingService.purgeExpired();
        if (removed > 0) {
            log.info("Purged {} old pairing request(s)", removed);
        }
    }
}
