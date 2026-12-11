package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.dto.AuditEventResponse;
import com.genesis_young.genesis_drop.user.entity.AuditEvent;
import com.genesis_young.genesis_drop.user.repository.AuditEventRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Security audit log (audit_event_tb). Events are written in the caller's
 * transaction, so a change that rolls back is not logged as done.
 */
@Service
@Slf4j
public class AuditService {

    public enum Type {
        LOGIN_PASSWORD,
        LOGIN_PASSKEY,
        CREDENTIAL_ADDED,
        CREDENTIAL_RENAMED,
        CREDENTIAL_REVOKED,
        DEVICE_BOUND,
        DEVICE_UPGRADED,
        DEVICE_APPROVED,
        DEVICE_RENAMED,
        DEVICE_REVOKED,
        PAIRING_DENIED,
        RECOVERY_CODES_GENERATED,
        RECOVERY_CODE_USED
    }

    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void record(Long userId, Type type, String detail, String deviceId, ClientInfo client) {
        ClientInfo info = client == null ? ClientInfo.none() : client;
        repository.save(AuditEvent.builder()
                .userId(userId)
                .eventType(type.name())
                .detail(detail == null ? null : (detail.length() > 500 ? detail.substring(0, 500) : detail))
                .deviceId(deviceId)
                .ipAddress(info.ipAddress())
                .userAgent(info.userAgent())
                .createdAt(Instant.now())
                .build());
        log.info("audit user={} type={} device={} detail={}", userId, type, deviceId, detail);
    }

    @Transactional(readOnly = true)
    public List<AuditEventResponse> recent(Long userId) {
        return repository.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(AuditEventResponse::from)
                .toList();
    }
}
