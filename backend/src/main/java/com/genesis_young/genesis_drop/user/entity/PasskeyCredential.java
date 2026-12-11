package com.genesis_young.genesis_drop.user.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A WebAuthn credential (passkey). It authenticates the user; it does not identify
 * a device, because a synced passkey works from many machines. An account may have
 * many credentials, and a device may be linked to many (or none).
 */
@Entity
@Table(name = "passkey_credential_tb")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PasskeyCredential {
    /** Base64URL credential id from WebAuthn. */
    @Id
    @Column(name = "credential_id", length = 512)
    private String credentialId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /**
     * The device the passkey was registered from (informational). Nullable and not
     * unique: one device may hold several passkeys and a passkey may outlive its device.
     */
    @Column(name = "device_id")
    private String deviceId;

    /** Serialized AttestedCredentialData (includes COSE public key). */
    @Lob
    @Column(name = "attested_credential_data", nullable = false, length = 65535)
    private byte[] attestedCredentialData;

    @Column(name = "signature_count", nullable = false)
    private long signatureCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** User-editable name, e.g. "iPhone" or "Bitwarden". */
    @Column(name = "label", length = 100)
    private String label;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    /** BE flag: the credential may be synced (multi-device). Null for credentials created before this was recorded. */
    @Column(name = "backup_eligible")
    private Boolean backupEligible;

    /** BS flag, last seen value: the credential is currently backed up / synced. */
    @Column(name = "backup_state")
    private Boolean backupState;

    /** UV flag at registration. */
    @Column(name = "uv_initialized")
    private Boolean uvInitialized;

    @Column(name = "aaguid", length = 36)
    private String aaguid;

    /** Comma-separated transports reported by the browser. Informational only; never sent back as a restriction. */
    @Column(name = "transports")
    private String transports;
}
