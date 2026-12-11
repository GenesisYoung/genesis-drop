package com.genesis_young.genesis_drop.user.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A new browser asking an already signed-in device to approve it. */
@Entity
@Table(name = "pairing_request_tb")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PairingRequest {
    public enum Status {
        PENDING, APPROVED, DENIED, CLAIMED, EXPIRED
    }

    @Id
    @Column(name = "id", length = 36)
    private String id;
    /** HMAC-SHA256 of the normalized code; the code itself is never stored. */
    @Column(name = "code_hash", length = 64, nullable = false, unique = true)
    private String codeHash;
    /** HMAC-SHA256 of the secret only the requesting browser knows (needed to claim). */
    @Column(name = "poll_secret_hash", length = 64, nullable = false)
    private String pollSecretHash;
    /** Set when the requesting browser was signed in; approval must then come from the same account. */
    @Column(name = "user_id")
    private Long userId;
    @Column(name = "public_key", length = 512, nullable = false)
    private String publicKey;
    @Column(name = "key_alg", length = 16, nullable = false)
    private String keyAlg;
    @Column(name = "device_name", length = 100, nullable = false)
    private String deviceName;
    @Column(name = "device_type", nullable = false)
    private int deviceType;
    @Column(name = "user_agent")
    private String userAgent;
    @Column(name = "ip_address", length = 64)
    private String ipAddress;
    @Column(name = "status", length = 16, nullable = false)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // plain VARCHAR, not a native MySQL ENUM
    private Status status;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "approved_at")
    private Instant approvedAt;
    @Column(name = "approved_by_device_id")
    private String approvedByDeviceId;
    /** The device created on approval. */
    @Column(name = "device_id")
    private String deviceId;
    @Column(name = "claimed_at")
    private Instant claimedAt;

    public boolean isExpired(Instant now) {
        return expiresAt.isBefore(now);
    }
}
