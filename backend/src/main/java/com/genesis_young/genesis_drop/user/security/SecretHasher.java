package com.genesis_young.genesis_drop.user.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.webauthn4j.util.Base64UrlUtil;

import io.jsonwebtoken.io.Decoders;

/**
 * Keyed hash (HMAC-SHA256) for short-lived, high-entropy secrets such as pairing
 * codes and pairing poll tokens. A keyed hash (rather than BCrypt) lets the server
 * look a code up by its hash; the key means a database dump alone is not enough
 * to test guesses offline. The key is derived from JWT_SECRET with a domain label.
 */
@Component
public class SecretHasher {
    private final byte[] key;

    public SecretHasher(AuthProperties properties) {
        byte[] secret = Decoders.BASE64.decode(properties.jwtSecret());
        this.key = hmac(secret, "genesis-drop/secret-hasher/v1");
    }

    public String hash(String value) {
        return Base64UrlUtil.encodeToString(hmac(key, value));
    }

    public boolean matches(String value, String expectedHash) {
        if (value == null || expectedHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                hash(value).getBytes(StandardCharsets.US_ASCII),
                expectedHash.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] hmac(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
