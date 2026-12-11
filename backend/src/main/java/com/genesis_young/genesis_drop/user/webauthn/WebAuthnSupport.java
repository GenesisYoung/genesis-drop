package com.genesis_young.genesis_drop.user.webauthn;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import com.webauthn4j.util.Base64UrlUtil;

/** Shared WebAuthn plumbing: webauthn4j manager, converters, JSON helpers. */
@Component
public class WebAuthnSupport {
    /** Browser timeout for the passkey prompt. Hybrid (phone QR) needs time to scan. */
    public static final int CEREMONY_TIMEOUT_MS = 180_000;

    // Non-strict: attestation "none" is accepted and no AAGUID allow-list is applied.
    private final WebAuthnManager webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager();
    private final ObjectConverter objectConverter = new ObjectConverter();
    private final AttestedCredentialDataConverter attestedCredentialDataConverter =
            new AttestedCredentialDataConverter(objectConverter);

    public WebAuthnManager manager() {
        return webAuthnManager;
    }

    public AttestedCredentialDataConverter attestedCredentialDataConverter() {
        return attestedCredentialDataConverter;
    }

    /**
     * Only the origin the challenge was issued for is accepted (it is allow-listed by
     * {@link RpResolver}); the request origin is never added on the fly.
     */
    public ServerProperty serverProperty(ChallengeStore.PendingChallenge pending, String challengeB64) {
        Set<Origin> origins = new LinkedHashSet<>();
        origins.add(new Origin(pending.origin()));
        return new ServerProperty(origins, pending.rpId(), new DefaultChallenge(challengeB64));
    }

    public String extractChallenge(byte[] clientDataJSON) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> json = objectConverter.getJsonConverter()
                    .readValue(new String(clientDataJSON, StandardCharsets.UTF_8), Map.class);
            Object challenge = json.get("challenge");
            if (!(challenge instanceof String value) || value.isBlank()) {
                throw new IllegalArgumentException("clientDataJSON missing challenge");
            }
            return value;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Invalid clientDataJSON");
        }
    }

    /**
     * Credential descriptors for allowCredentials / excludeCredentials. Deliberately
     * without "transports": a stored transport list would make browsers skip
     * hybrid (phone QR) or a password manager for that credential.
     */
    public static List<Map<String, Object>> descriptors(List<PasskeyCredential> credentials) {
        return credentials.stream()
                .map(c -> Map.<String, Object>of("type", "public-key", "id", c.getCredentialId()))
                .toList();
    }

    public static byte[] decode(String base64Url) {
        try {
            return Base64UrlUtil.decode(base64Url);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid base64url value");
        }
    }

    public static byte[] userHandle(Long userId) {
        byte[] bytes = new byte[8];
        long value = userId;
        for (int i = 7; i >= 0; i--) {
            bytes[i] = (byte) (value & 0xff);
            value >>= 8;
        }
        return bytes;
    }
}
