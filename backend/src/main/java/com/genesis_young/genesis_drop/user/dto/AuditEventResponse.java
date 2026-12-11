package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

import com.genesis_young.genesis_drop.user.entity.AuditEvent;

public record AuditEventResponse(
        String type,
        String detail,
        String deviceId,
        String ipAddress,
        String userAgent,
        Instant createdAt) {

    public static AuditEventResponse from(AuditEvent event) {
        return new AuditEventResponse(
                event.getEventType(),
                event.getDetail(),
                event.getDeviceId(),
                event.getIpAddress(),
                event.getUserAgent(),
                event.getCreatedAt());
    }
}
