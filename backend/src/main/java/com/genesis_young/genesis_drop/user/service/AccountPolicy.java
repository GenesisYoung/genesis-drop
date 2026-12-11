package com.genesis_young.genesis_drop.user.service;

import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.genesis_young.genesis_drop.user.exception.ForbiddenException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.RecoveryCodeRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;

/**
 * Rules that keep an account recoverable and decide who may enroll new factors.
 */
@Component
public class AccountPolicy {
    private final SecurityProperties properties;
    private final PasskeyCredentialRepository credentials;
    private final DeviceRepository devices;
    private final RecoveryCodeRepository recoveryCodes;

    public AccountPolicy(
            SecurityProperties properties,
            PasskeyCredentialRepository credentials,
            DeviceRepository devices,
            RecoveryCodeRepository recoveryCodes) {
        this.properties = properties;
        this.credentials = credentials;
        this.devices = devices;
        this.recoveryCodes = recoveryCodes;
    }

    public boolean allowPasswordEnrollment() {
        return properties.allowPasswordEnrollment();
    }

    public long remainingRecoveryCodes(Long userId) {
        return recoveryCodes.countByUserIdAndUsedAtIsNull(userId);
    }

    /**
     * May this session register a new passkey? A bound device or a passkey-verified
     * session always may. A password-only session may when ALLOW_PASSWORD_ENROLLMENT is
     * on (the default, and the previous behaviour), or when the account has nothing
     * enrolled yet (otherwise a new account could never get started).
     */
    public void assertMayRegisterPasskey(AuthPrincipal principal) {
        if (principal.isDeviceBound() || principal.method() != AuthMethod.PASSWORD) {
            return;
        }
        if (properties.allowPasswordEnrollment()) {
            return;
        }
        Long userId = principal.userId();
        if (credentials.countByUserId(userId) == 0 && devices.countByUserIdAndRevokedAtIsNull(userId) == 0) {
            return;
        }
        throw new ForbiddenException("Passkeys can't be added from a password-only sign-in on this account. "
                + "Use an existing passkey, approve this browser from a signed-in device, or use a recovery code.");
    }

    /** The last passkey may only be revoked while unused recovery codes exist. */
    public void assertMayRevokeCredential(Long userId) {
        if (credentials.countByUserId(userId) <= 1 && remainingRecoveryCodes(userId) == 0) {
            throw new IllegalStateException("This is your last passkey. Generate recovery codes first, "
                    + "or add another passkey, so you can't get locked out.");
        }
    }

    /**
     * The last device may only be revoked while the account can still enroll a new
     * one: via recovery codes, or via password login when password enrollment is allowed.
     */
    public void assertMayRevokeDevice(Long userId) {
        if (devices.countByUserIdAndRevokedAtIsNull(userId) <= 1
                && remainingRecoveryCodes(userId) == 0
                && !properties.allowPasswordEnrollment()) {
            throw new IllegalStateException("This is your last device. Generate recovery codes first so you can "
                    + "enroll a new device later.");
        }
    }
}
