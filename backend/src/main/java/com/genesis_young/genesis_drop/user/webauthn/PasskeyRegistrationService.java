package com.genesis_young.genesis_drop.user.webauthn;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.config.WebAuthnProperties;
import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.CredentialResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishRegistrationRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.PasskeyBoundResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.RegistrationOptionsResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.service.AccountPolicy;
import com.genesis_young.genesis_drop.user.service.AuditService;
import com.genesis_young.genesis_drop.user.service.AuthenticationService;
import com.genesis_young.genesis_drop.user.service.DeviceBindingService;
import com.genesis_young.genesis_drop.user.webauthn.ChallengeStore.PendingChallenge;
import com.genesis_young.genesis_drop.user.webauthn.ChallengeStore.Purpose;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.extension.authenticator.RegistrationExtensionAuthenticatorOutput;
import com.webauthn4j.util.Base64UrlUtil;

/** Passkey registration ("create a passkey"). Any authenticator type is accepted. */
@Service
public class PasskeyRegistrationService {
    private final WebAuthnProperties properties;
    private final ChallengeStore challenges;
    private final WebAuthnSupport support;
    private final PasskeyCredentialRepository passkeyRepository;
    private final AccountPolicy accountPolicy;
    private final DeviceBindingService deviceBindingService;
    private final AuthenticationService authenticationService;
    private final AuditService auditService;

    public PasskeyRegistrationService(
            WebAuthnProperties properties,
            ChallengeStore challenges,
            WebAuthnSupport support,
            PasskeyCredentialRepository passkeyRepository,
            AccountPolicy accountPolicy,
            DeviceBindingService deviceBindingService,
            AuthenticationService authenticationService,
            AuditService auditService) {
        this.properties = properties;
        this.challenges = challenges;
        this.support = support;
        this.passkeyRepository = passkeyRepository;
        this.accountPolicy = accountPolicy;
        this.deviceBindingService = deviceBindingService;
        this.authenticationService = authenticationService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public RegistrationOptionsResponse beginRegistration(AuthPrincipal principal, CeremonyContext ctx) {
        accountPolicy.assertMayRegisterPasskey(principal);
        User user = principal.user();
        String challenge = challenges.issue(user.getId(), Purpose.REGISTRATION, ctx, null);

        Map<String, Object> publicKey = new LinkedHashMap<>();
        publicKey.put("challenge", challenge);
        publicKey.put("rp", Map.of("name", properties.rpName(), "id", ctx.rpId()));
        publicKey.put("user", Map.of(
                "id", Base64UrlUtil.encodeToString(WebAuthnSupport.userHandle(user.getId())),
                "name", user.getUsername(),
                "displayName", user.getUsername()));
        publicKey.put("pubKeyCredParams", List.of(
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.ES256.getValue()),
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.RS256.getValue())));
        publicKey.put("timeout", WebAuthnSupport.CEREMONY_TIMEOUT_MS);
        publicKey.put("attestation", "none");
        // authenticatorAttachment is deliberately unset (not "platform", not
        // "cross-platform"): Linux has no platform authenticator, and phones via QR
        // (hybrid), security keys and password managers must all be offered. No
        // "hints" either, for the same reason.
        publicKey.put("authenticatorSelection", Map.of(
                "residentKey", "preferred",
                "requireResidentKey", false,
                "userVerification", "preferred"));
        List<PasskeyCredential> existing = passkeyRepository.findByUserIdOrderByCreatedAtAsc(user.getId());
        if (!existing.isEmpty()) {
            publicKey.put("excludeCredentials", WebAuthnSupport.descriptors(existing));
        }
        return new RegistrationOptionsResponse(challenge, publicKey);
    }

    /**
     * Stores the new passkey. If the request carries a device key, this browser is also
     * bound as a new device; otherwise the passkey is linked to the session's current
     * device (if any). Adding a passkey and binding a device are independent.
     */
    @Transactional
    public PasskeyBoundResponse finishRegistration(AuthPrincipal principal, FinishRegistrationRequest request,
            ClientInfo client) {
        accountPolicy.assertMayRegisterPasskey(principal);
        User user = principal.user();
        byte[] clientDataJSON = WebAuthnSupport.decode(request.credential().response().clientDataJSON());
        byte[] attestationObject = WebAuthnSupport.decode(request.credential().response().attestationObject());
        String challenge = support.extractChallenge(clientDataJSON);
        PendingChallenge pending = challenges.consume(challenge, Purpose.REGISTRATION);
        if (!user.getId().equals(pending.userId())) {
            throw new IllegalArgumentException("Challenge mismatch");
        }

        RegistrationData data = support.manager().verify(
                new RegistrationRequest(attestationObject, clientDataJSON),
                // userVerificationRequired=false (UV "preferred"), userPresenceRequired=true
                new RegistrationParameters(support.serverProperty(pending, challenge), false, true));
        AuthenticatorData<RegistrationExtensionAuthenticatorOutput> authData =
                data.getAttestationObject().getAuthenticatorData();
        AttestedCredentialData acd = authData.getAttestedCredentialData();
        if (acd == null) {
            throw new IllegalArgumentException("Attestation missing credential data");
        }
        String credentialId = Base64UrlUtil.encodeToString(acd.getCredentialId());
        if (passkeyRepository.existsById(credentialId)) {
            throw new IllegalStateException("This passkey is already registered");
        }

        Device device = null;
        AuthMethod method = principal.method();
        if (request.device() != null) {
            device = deviceBindingService.bindNew(user, withDefaults(request), Device.BOUND_VIA_PASSKEY, client);
            method = AuthMethod.PASSKEY;
        }
        String linkedDeviceId = device != null ? device.getId() : principal.deviceId();

        Instant now = Instant.now();
        PasskeyCredential credential = passkeyRepository.save(PasskeyCredential.builder()
                .credentialId(credentialId)
                .userId(user.getId())
                .deviceId(linkedDeviceId)
                .attestedCredentialData(support.attestedCredentialDataConverter().convert(acd))
                .signatureCount(authData.getSignCount())
                .createdAt(now)
                .lastUsedAt(now)
                .label(label(request))
                .backupEligible(authData.isFlagBE())
                .backupState(authData.isFlagBS())
                .uvInitialized(authData.isFlagUV())
                .aaguid(acd.getAaguid() == null ? null : acd.getAaguid().toString())
                .transports(transports(request))
                .build());
        auditService.record(user.getId(), AuditService.Type.CREDENTIAL_ADDED, credential.getLabel(),
                linkedDeviceId, client);

        String tokenDeviceId = device != null ? device.getId() : principal.deviceId();
        AuthResponse auth = authenticationService.toAuthResponse(user, tokenDeviceId, method);
        return new PasskeyBoundResponse(
                device == null ? null : DeviceResponse.from(device),
                auth,
                CredentialResponse.from(credential, device == null ? null : device.getDeviceName()));
    }

    private static com.genesis_young.genesis_drop.user.dto.DeviceKeyRequest withDefaults(FinishRegistrationRequest r) {
        var d = r.device();
        return new com.genesis_young.genesis_drop.user.dto.DeviceKeyRequest(
                d.publicKey(),
                d.keyAlg(),
                d.deviceName() != null ? d.deviceName() : r.deviceName(),
                d.deviceType() != null ? d.deviceType() : r.deviceType());
    }

    private static String label(FinishRegistrationRequest request) {
        String label = request.label();
        if (label == null || label.isBlank()) {
            label = request.deviceName();
        }
        if (label == null || label.isBlank()) {
            label = "Passkey";
        }
        label = label.trim();
        return label.length() > 100 ? label.substring(0, 100) : label;
    }

    private static String transports(FinishRegistrationRequest request) {
        List<String> transports = request.credential().response().transports();
        if (transports == null || transports.isEmpty()) {
            return null;
        }
        String joined = transports.stream()
                .filter(t -> t != null && t.matches("[a-z-]{1,20}"))
                .distinct()
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : (joined.length() > 255 ? joined.substring(0, 255) : joined);
    }
}
