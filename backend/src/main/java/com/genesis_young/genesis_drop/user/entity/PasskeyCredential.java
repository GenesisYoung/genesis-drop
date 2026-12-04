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

    /** Exactly one device per passkey. */
    @Column(name = "device_id", nullable = false, unique = true)
    private String deviceId;

    /** Serialized AttestedCredentialData (includes COSE public key). */
    @Lob
    @Column(name = "attested_credential_data", nullable = false)
    private byte[] attestedCredentialData;

    @Column(name = "signature_count", nullable = false)
    private long signatureCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
