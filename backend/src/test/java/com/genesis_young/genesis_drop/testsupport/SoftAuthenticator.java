package com.genesis_young.genesis_drop.testsupport;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.Map;

import com.webauthn4j.converter.AttestationObjectConverter;
import com.webauthn4j.converter.AuthenticatorDataConverter;
import com.webauthn4j.converter.CollectedClientDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.authenticator.EC2COSEKey;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.data.client.ClientDataType;
import com.webauthn4j.data.client.CollectedClientData;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.data.extension.authenticator.AuthenticationExtensionAuthenticatorOutput;
import com.webauthn4j.data.extension.authenticator.RegistrationExtensionAuthenticatorOutput;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * A minimal software WebAuthn authenticator (ES256, "none" attestation) for tests.
 * It produces the same JSON shape the browser sends ({@code lib/webauthn.ts}), and
 * lets a test control the signature counter and the UV / BE / BS flags, which a real
 * platform authenticator cannot.
 */
public final class SoftAuthenticator {
    private static final ObjectConverter CONVERTER = new ObjectConverter();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final KeyPair keyPair;
    private final byte[] credentialId;
    private final AAGUID aaguid;
    private long counter;
    private boolean userVerified = true;
    private boolean backupEligible;
    private boolean backupState;
    private boolean counterIncrements = true;

    public SoftAuthenticator() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            this.keyPair = generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        this.credentialId = new byte[32];
        RANDOM.nextBytes(credentialId);
        this.aaguid = new AAGUID("adce0002-35bc-c60a-648b-0b25f1f05503");
    }

    private SoftAuthenticator(KeyPair keyPair, byte[] credentialId, long counter) {
        this.keyPair = keyPair;
        this.credentialId = credentialId;
        this.counter = counter;
        this.aaguid = new AAGUID("adce0002-35bc-c60a-648b-0b25f1f05503");
    }

    /** Serialize key material so a later test run (e.g. after a DB migration) can sign as this authenticator. */
    public String export() {
        return String.join(":",
                Base64UrlUtil.encodeToString(keyPair.getPublic().getEncoded()),
                Base64UrlUtil.encodeToString(keyPair.getPrivate().getEncoded()),
                credentialIdB64(),
                Long.toString(counter));
    }

    public static SoftAuthenticator restore(String exported) {
        String[] parts = exported.trim().split(":");
        try {
            java.security.KeyFactory factory = java.security.KeyFactory.getInstance("EC");
            KeyPair pair = new KeyPair(
                    factory.generatePublic(new java.security.spec.X509EncodedKeySpec(Base64UrlUtil.decode(parts[0]))),
                    factory.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(Base64UrlUtil.decode(parts[1]))));
            return new SoftAuthenticator(pair, Base64UrlUtil.decode(parts[2]), Long.parseLong(parts[3]));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Behave like a synced passkey: counter always 0, backup eligible and backed up. */
    public SoftAuthenticator synced() {
        this.counterIncrements = false;
        this.counter = 0;
        this.backupEligible = true;
        this.backupState = true;
        return this;
    }

    public SoftAuthenticator userVerified(boolean value) {
        this.userVerified = value;
        return this;
    }

    public SoftAuthenticator counter(long value) {
        this.counter = value;
        return this;
    }

    /** The bytes the pre-refactor code stored in passkey_credential_tb.attested_credential_data. */
    public byte[] attestedCredentialData() {
        EC2COSEKey coseKey = EC2COSEKey.create(keyPair, COSEAlgorithmIdentifier.ES256);
        return new com.webauthn4j.converter.AttestedCredentialDataConverter(CONVERTER)
                .convert(new AttestedCredentialData(aaguid, credentialId, coseKey));
    }

    public String credentialIdB64() {
        return Base64UrlUtil.encodeToString(credentialId);
    }

    /** Browser-shaped JSON for {@code navigator.credentials.create()}. */
    public Map<String, Object> register(String challengeB64, String origin, String rpId) {
        byte[] clientDataJSON = clientData(ClientDataType.WEBAUTHN_CREATE, challengeB64, origin);
        EC2COSEKey coseKey = EC2COSEKey.create(keyPair, COSEAlgorithmIdentifier.ES256);
        AttestedCredentialData acd = new AttestedCredentialData(aaguid, credentialId, coseKey);
        AuthenticatorData<RegistrationExtensionAuthenticatorOutput> authData = new AuthenticatorData<>(
                sha256(rpId.getBytes(StandardCharsets.UTF_8)),
                flags(true),
                counter,
                acd);
        byte[] attestationObject = new AttestationObjectConverter(CONVERTER)
                .convertToBytes(new AttestationObject(authData, new NoneAttestationStatement()));
        return Map.of(
                "id", credentialIdB64(),
                "rawId", credentialIdB64(),
                "type", "public-key",
                "response", Map.of(
                        "clientDataJSON", Base64UrlUtil.encodeToString(clientDataJSON),
                        "attestationObject", Base64UrlUtil.encodeToString(attestationObject),
                        "transports", java.util.List.of("hybrid", "internal")));
    }

    /** Browser-shaped JSON for {@code navigator.credentials.get()}. */
    public Map<String, Object> assertion(String challengeB64, String origin, String rpId) {
        if (counterIncrements) {
            counter++;
        }
        return assertionWithCounter(challengeB64, origin, rpId, counter);
    }

    public Map<String, Object> assertionWithCounter(String challengeB64, String origin, String rpId, long signCount) {
        byte[] clientDataJSON = clientData(ClientDataType.WEBAUTHN_GET, challengeB64, origin);
        AuthenticatorData<AuthenticationExtensionAuthenticatorOutput> authData = new AuthenticatorData<>(
                sha256(rpId.getBytes(StandardCharsets.UTF_8)),
                flags(false),
                signCount,
                (AttestedCredentialData) null);
        byte[] authenticatorData = new AuthenticatorDataConverter(CONVERTER).convert(authData);
        byte[] signedData = concat(authenticatorData, sha256(clientDataJSON));
        byte[] signature;
        try {
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(keyPair.getPrivate());
            signer.update(signedData);
            signature = signer.sign();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        return Map.of(
                "id", credentialIdB64(),
                "rawId", credentialIdB64(),
                "type", "public-key",
                "response", Map.of(
                        "clientDataJSON", Base64UrlUtil.encodeToString(clientDataJSON),
                        "authenticatorData", Base64UrlUtil.encodeToString(authenticatorData),
                        "signature", Base64UrlUtil.encodeToString(signature)));
    }

    private byte flags(boolean attested) {
        int flags = AuthenticatorData.BIT_UP;
        if (userVerified) {
            flags |= AuthenticatorData.BIT_UV;
        }
        if (backupEligible) {
            flags |= AuthenticatorData.BIT_BE;
        }
        if (backupState) {
            flags |= AuthenticatorData.BIT_BS;
        }
        if (attested) {
            flags |= AuthenticatorData.BIT_AT;
        }
        return (byte) flags;
    }

    private static byte[] clientData(ClientDataType type, String challengeB64, String origin) {
        CollectedClientData data = new CollectedClientData(
                type, new DefaultChallenge(challengeB64), new Origin(origin), null);
        return new CollectedClientDataConverter(CONVERTER).convertToBytes(data);
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
