package com.genesis_young.genesis_drop.testsupport;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.LinkedHashMap;
import java.util.Map;

import com.webauthn4j.util.Base64UrlUtil;

/**
 * What the browser does in lib/deviceKey.ts: an ECDSA P-256 key, public key exported
 * as SPKI, signatures in IEEE P1363 format (WebCrypto's encoding).
 */
public final class SoftDeviceKey {
    private final KeyPair keyPair;

    public SoftDeviceKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            this.keyPair = generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public String publicKey() {
        return Base64UrlUtil.encodeToString(keyPair.getPublic().getEncoded());
    }

    public String sign(String message) {
        try {
            Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
            signer.initSign(keyPair.getPrivate());
            signer.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64UrlUtil.encodeToString(signer.sign());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** The "device" object the SPA sends when binding. */
    public Map<String, Object> request(String name) {
        Map<String, Object> device = new LinkedHashMap<>();
        device.put("publicKey", publicKey());
        device.put("keyAlg", "ES256");
        device.put("deviceName", name);
        device.put("deviceType", 1);
        return device;
    }
}
