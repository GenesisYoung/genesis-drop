package com.genesis_young.genesis_drop.user.webauthn;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.CredentialResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionCredentialDto;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionOptionsResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishAssertionRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.PasskeyBoundResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.service.AuditService;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;
import com.genesis_young.genesis_drop.user.service.DeviceBindingService;
import com.genesis_young.genesis_drop.user.webauthn.ChallengeStore.PendingChallenge;
import com.genesis_young.genesis_drop.user.webauthn.ChallengeStore.Purpose;
import com.webauthn4j.authenticator.AuthenticatorImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * Passkey assertions: sign-in, "use an existing passkey" for a signed-in browser, and
 * the user-verifying confirmation required to approve a new device.
 */
@Service
public class PasskeyAuthenticationService {
    /** Same message for "no such user" and "user has no passkeys" so the endpoint cannot enumerate accounts. */
    public static final String PASSKEY_LOGIN_UNAVAILABLE =
            "Passkey sign-in is not available. Check the username or sign in with your password.";
    private static final String VERIFICATION_FAILED = "Passkey verification failed";

    /** Result of a verified assertion. */
    public record VerifiedAssertion(User user, PasskeyCredential credential, boolean userVerified) {
    }

    private final ChallengeStore challenges;
    private final WebAuthnSupport support;
    private final PasskeyCredentialRepository passkeyRepository;
    private final UserRepository userRepository;
    private final DeviceBindingService deviceBindingService;
    private final AuthenticationService authenticationService;
    private final AuditService auditService;

    public PasskeyAuthenticationService(
            ChallengeStore challenges,
            WebAuthnSupport support,
            PasskeyCredentialRepository passkeyRepository,
            UserRepository userRepository,
            DeviceBindingService deviceBindingService,
            AuthenticationService authenticationService,
            AuditService auditService) {
        this.challenges = challenges;
        this.support = support;
        this.passkeyRepository = passkeyRepository;
        this.userRepository = userRepository;
        this.deviceBindingService = deviceBindingService;
        this.authenticationService = authenticationService;
        this.auditService = auditService;
    }

    /** Options for a signed-in user ("Use an existing passkey"). */
    @Transactional(readOnly = true)
    public AssertionOptionsResponse beginForUser(AuthPrincipal principal, CeremonyContext ctx) {
        List<PasskeyCredential> credentials = passkeyRepository.findByUserIdOrderByCreatedAtAsc(principal.userId());
        if (credentials.isEmpty()) {
            throw new IllegalArgumentException("No passkeys registered for this account");
        }
        String challenge = challenges.issue(principal.userId(), Purpose.ASSERTION, ctx, null);
        return options(challenge, ctx, credentials, "preferred");
    }

    /**
     * Options for signing in. With a username the account's passkeys are listed; without
     * one, the browser offers any discoverable passkey for this site.
     */
    @Transactional(readOnly = true)
    public AssertionOptionsResponse beginLogin(String username, CeremonyContext ctx) {
        if (username == null || username.isBlank()) {
            String challenge = challenges.issue(null, Purpose.LOGIN, ctx, null);
            return options(challenge, ctx, List.of(), "preferred");
        }
        User user = userRepository.findByUsername(username.trim())
                .orElseThrow(() -> new AuthenticationException(PASSKEY_LOGIN_UNAVAILABLE));
        List<PasskeyCredential> credentials = passkeyRepository.findByUserIdOrderByCreatedAtAsc(user.getId());
        if (credentials.isEmpty()) {
            throw new AuthenticationException(PASSKEY_LOGIN_UNAVAILABLE);
        }
        String challenge = challenges.issue(user.getId(), Purpose.LOGIN, ctx, null);
        return options(challenge, ctx, credentials, "preferred");
    }

    /** Options for approving a pairing request: user verification is required. */
    @Transactional(readOnly = true)
    public AssertionOptionsResponse beginPairingApproval(Long userId, String pairingId, CeremonyContext ctx) {
        List<PasskeyCredential> credentials = passkeyRepository.findByUserIdOrderByCreatedAtAsc(userId);
        String challenge = challenges.issue(userId, Purpose.PAIRING_APPROVAL, ctx, pairingId);
        return options(challenge, ctx, credentials, "required");
    }

    /** "Use an existing passkey" on a signed-in browser; optionally binds/upgrades this browser. */
    @Transactional
    public PasskeyBoundResponse finishForUser(AuthPrincipal principal, FinishAssertionRequest request,
            ClientInfo client) {
        VerifiedAssertion verified = verify(request.credential(), Purpose.ASSERTION, principal.userId(), null, false);
        return bindAndRespond(verified, request, principal.deviceId(), client);
    }

    @Transactional
    public PasskeyBoundResponse finishLogin(FinishAssertionRequest request, ClientInfo client) {
        VerifiedAssertion verified = verify(request.credential(), Purpose.LOGIN, null, null, false);
        auditService.record(verified.user().getId(), AuditService.Type.LOGIN_PASSKEY,
                verified.credential().getLabel(), null, client);
        return bindAndRespond(verified, request, null, client);
    }

    private PasskeyBoundResponse bindAndRespond(VerifiedAssertion verified, FinishAssertionRequest request,
            String currentDeviceId, ClientInfo client) {
        Device device = null;
        if (request.device() != null) {
            device = deviceBindingService.bindAfterPasskey(verified.user(), verified.credential(), request.device(),
                    request.legacyDeviceId(), client);
            if (verified.credential().getDeviceId() == null) {
                verified.credential().setDeviceId(device.getId());
                passkeyRepository.save(verified.credential());
            }
        }
        String tokenDeviceId = device != null ? device.getId() : currentDeviceId;
        AuthResponse auth = authenticationService.toAuthResponse(verified.user(), tokenDeviceId, AuthMethod.PASSKEY);
        return new PasskeyBoundResponse(
                device == null ? null : DeviceResponse.from(device),
                auth,
                CredentialResponse.from(verified.credential(), null));
    }

    /**
     * Verifies an assertion against a challenge issued for {@code purpose}.
     *
     * @param expectedUserId if set, the passkey must belong to this user
     * @param subject if set, the challenge must have been issued for this subject (pairing id)
     * @param requireUserVerification the authenticator must report UV (PIN/biometric)
     */
    @Transactional
    @SuppressWarnings("deprecation") // AuthenticatorImpl: still the simplest fit for our stored data in 0.29.x
    public VerifiedAssertion verify(AssertionCredentialDto credential, Purpose purpose, Long expectedUserId,
            String subject, boolean requireUserVerification) {
        byte[] credentialIdBytes = WebAuthnSupport.decode(credential.rawId());
        byte[] clientDataJSON = WebAuthnSupport.decode(credential.response().clientDataJSON());
        byte[] authenticatorData = WebAuthnSupport.decode(credential.response().authenticatorData());
        byte[] signature = WebAuthnSupport.decode(credential.response().signature());
        String userHandleB64 = credential.response().userHandle();
        byte[] userHandle = userHandleB64 == null || userHandleB64.isBlank()
                ? null
                : WebAuthnSupport.decode(userHandleB64);

        String challenge = support.extractChallenge(clientDataJSON);
        PendingChallenge pending = challenges.consume(challenge, purpose);
        if (subject != null && !subject.equals(pending.subject())) {
            throw new IllegalArgumentException("Challenge mismatch");
        }

        PasskeyCredential stored = passkeyRepository.findById(Base64UrlUtil.encodeToString(credentialIdBytes))
                .orElseThrow(() -> new AuthenticationException(VERIFICATION_FAILED));
        if (pending.userId() != null && !pending.userId().equals(stored.getUserId())) {
            throw new AuthenticationException(VERIFICATION_FAILED);
        }
        if (expectedUserId != null && !expectedUserId.equals(stored.getUserId())) {
            throw new AuthenticationException(VERIFICATION_FAILED);
        }
        if (userHandle != null && !Arrays.equals(userHandle, WebAuthnSupport.userHandle(stored.getUserId()))) {
            throw new AuthenticationException(VERIFICATION_FAILED);
        }
        User user = userRepository.findById(stored.getUserId())
                .orElseThrow(() -> new AuthenticationException(VERIFICATION_FAILED));

        AttestedCredentialData acd = support.attestedCredentialDataConverter().convert(stored.getAttestedCredentialData());
        AuthenticatorImpl authenticator = new AuthenticatorImpl(acd, null, stored.getSignatureCount());
        AuthenticationData data = support.manager().verify(
                new AuthenticationRequest(credentialIdBytes, userHandle, authenticatorData, clientDataJSON, signature),
                // userPresenceRequired=true; UV only where demanded (pairing approval).
                new AuthenticationParameters(support.serverProperty(pending, challenge), authenticator, null,
                        requireUserVerification, true));

        // Synced passkeys (iCloud Keychain, Google Password Manager, Bitwarden, ...)
        // always report a counter of 0. webauthn4j only enforces a strictly increasing
        // counter when the stored or presented value is > 0, so 0/0 passes, while a
        // rollback of a positive counter is rejected. Never move the stored value back.
        var authData = data.getAuthenticatorData();
        stored.setSignatureCount(Math.max(stored.getSignatureCount(), authData.getSignCount()));
        stored.setLastUsedAt(Instant.now());
        stored.setBackupState(authData.isFlagBS());
        if (stored.getBackupEligible() == null) {
            stored.setBackupEligible(authData.isFlagBE());
        }
        passkeyRepository.save(stored);
        return new VerifiedAssertion(user, stored, authData.isFlagUV());
    }

    private static AssertionOptionsResponse options(String challenge, CeremonyContext ctx,
            List<PasskeyCredential> credentials, String userVerification) {
        Map<String, Object> publicKey = new LinkedHashMap<>();
        publicKey.put("challenge", challenge);
        publicKey.put("timeout", WebAuthnSupport.CEREMONY_TIMEOUT_MS);
        publicKey.put("rpId", ctx.rpId());
        if (!credentials.isEmpty()) {
            publicKey.put("allowCredentials", WebAuthnSupport.descriptors(credentials));
        }
        publicKey.put("userVerification", userVerification);
        return new AssertionOptionsResponse(challenge, publicKey);
    }
}
