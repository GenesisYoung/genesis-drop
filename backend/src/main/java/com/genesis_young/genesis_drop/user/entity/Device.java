package com.genesis_young.genesis_drop.user.entity;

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

/**
 * One browser profile. Its identity is the device key: a non-extractable P-256 key
 * the browser keeps in IndexedDB. Only the public key is stored here; the browser
 * proves possession by signing server challenges ({@code DeviceProofService}).
 */
@Entity
@Table(name = "device_tb")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Device {
    /** How the device was bound. */
    public static final String BOUND_VIA_PASSKEY = "passkey";
    public static final String BOUND_VIA_APPROVAL = "approval";
    public static final String BOUND_VIA_RECOVERY = "recovery";
    /** Bound by the old passkey-only flow; has no device key until upgraded. */
    public static final String BOUND_VIA_LEGACY = "legacy";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private String id;
    @Column(name = "device_name", nullable = false)
    private String deviceName;
    /** 0=unknown, 1=desktop, 2=mobile, 3=tablet */
    @Column(name = "device_type", nullable = false)
    private int deviceType;
    @Column(name = "is_active", nullable = false)
    private boolean active;
    @Column(name = "home_path")
    private String homePath;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    /** Base64URL SubjectPublicKeyInfo of the device key; null for legacy devices. */
    @Column(name = "public_key", length = 512)
    private String publicKey;
    /** Currently always "ES256" (ECDSA P-256 / SHA-256). */
    @Column(name = "key_alg", length = 16)
    private String keyAlg;
    @Column(name = "bound_via", length = 16, nullable = false)
    @Builder.Default
    private String boundVia = BOUND_VIA_LEGACY;
    @Column(name = "created_at")
    private Instant createdAt;
    @Column(name = "revoked_at")
    private Instant revokedAt;

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean hasKey() {
        return publicKey != null && !publicKey.isBlank();
    }
}
