package com.genesis_young.genesis_drop.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Account-security switches (genesis-drop.security.*).
 *
 * @param allowPasswordEnrollment a password-only session may add a passkey / bind a
 *        device even when the account already has passkeys or devices
 *        (ALLOW_PASSWORD_ENROLLMENT). Accounts with nothing enrolled can always enroll.
 * @param legacyDeviceUpgrade devices bound before device keys existed are upgraded in
 *        place (keeping their id) after a passkey assertion with their credential
 *        (LEGACY_DEVICE_UPGRADE). Turn off to force such browsers to bind as new devices.
 * @param pairingAllowAnonymous a browser that has not signed in may request approval;
 *        the approving account then owns the device (PAIRING_ALLOW_ANONYMOUS).
 * @param pairingTtl how long a pairing code is valid.
 * @param recoveryCodeCount codes generated per batch.
 * @param rateLimitEnabled in-memory rate limiting on login, pairing and recovery.
 */
@ConfigurationProperties(prefix = "genesis-drop.security")
public record SecurityProperties(
        @DefaultValue("true") boolean allowPasswordEnrollment,
        @DefaultValue("true") boolean legacyDeviceUpgrade,
        @DefaultValue("false") boolean pairingAllowAnonymous,
        @DefaultValue("5m") Duration pairingTtl,
        @DefaultValue("10") int recoveryCodeCount,
        @DefaultValue("true") boolean rateLimitEnabled) {
}
