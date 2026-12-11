package com.genesis_young.genesis_drop.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A browser's device public key (Base64URL SPKI, ECDSA P-256) plus how it describes itself.
 * The private key never leaves the browser.
 */
public record DeviceKeyRequest(
        @NotBlank @Size(max = 512) String publicKey,
        @Size(max = 16) String keyAlg,
        @Size(max = 100) String deviceName,
        Integer deviceType) {
}
