package com.genesis_young.genesis_drop.user.service;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.config.WebAuthnProperties;
import com.genesis_young.genesis_drop.user.dto.AuthResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionOptionsResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishAssertionRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.FinishRegistrationRequest;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.PasskeyBoundResponse;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.RegistrationOptionsResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.authenticator.AuthenticatorImpl;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import com.webauthn4j.util.Base64UrlUtil;

@Service
public class PasskeyService {
    private static final long CHALLENGE_TTL_MS = 5 * 60 * 1000L;

    private final WebAuthnProperties properties;
    private final PasskeyCredentialRepository passkeyRepository;
    private final DeviceRepository deviceRepository;
    private final UserRepository userRepository;
    private final AuthenticationService authenticationService;
    private final WebAuthnManager webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager();
    private final ObjectConverter objectConverter = new ObjectConverter();
    private final AttestedCredentialDataConverter attestedCredentialDataConverter =
            new AttestedCredentialDataConverter(objectConverter);
    private final SecureRandom secureRandom = new SecureRandom();
    private final ConcurrentHashMap<String, PendingChallenge> challenges = new ConcurrentHashMap<>();

    private record PendingChallenge(
            Long userId,
            String type,
            String rpId,
            String origin,
            Instant expiresAt) {
    }

    public PasskeyService(
            WebAuthnProperties properties,
            PasskeyCredentialRepository passkeyRepository,
            DeviceRepository deviceRepository,
            UserRepository userRepository,
            AuthenticationService authenticationService) {
        this.properties = properties;
        this.passkeyRepository = passkeyRepository;
        this.deviceRepository = deviceRepository;
        this.userRepository = userRepository;
        this.authenticationService = authenticationService;
    }

    public RegistrationOptionsResponse beginRegistration(User user, String requestOrigin) {
        CeremonyContext ctx = resolveContext(requestOrigin);
        byte[] challenge = randomBytes(32);
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        challenges.put(challengeB64, new PendingChallenge(
                user.getId(),
                "registration",
                ctx.rpId(),
                ctx.origin(),
                Instant.now().plusMillis(CHALLENGE_TTL_MS)));

        Map<String, Object> publicKey = new LinkedHashMap<>();
        publicKey.put("challenge", challengeB64);
        publicKey.put("rp", Map.of("name", properties.rpName(), "id", ctx.rpId()));
        publicKey.put("user", Map.of(
                "id", Base64UrlUtil.encodeToString(longToBytes(user.getId())),
                "name", user.getUsername(),
                "displayName", user.getUsername()));
        publicKey.put("pubKeyCredParams", List.of(
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.ES256.getValue()),
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.RS256.getValue())));
        publicKey.put("timeout", 60_000);
        publicKey.put("attestation", "none");
        // authenticatorAttachment is deliberately left unset: forcing "platform" made
        // registration impossible on Linux (no platform authenticator) and blocked
        // phones via QR (hybrid), security keys and password managers.
        publicKey.put("authenticatorSelection", Map.of(
                "residentKey", "preferred",
                "requireResidentKey", false,
                "userVerification", "preferred"));
        List<Map<String, Object>> exclude = passkeyRepository.findByUserId(user.getId()).stream()
                .map(c -> Map.<String, Object>of("type", "public-key", "id", c.getCredentialId()))
                .toList();
        if (!exclude.isEmpty()) {
            publicKey.put("excludeCredentials", exclude);
        }
        return new RegistrationOptionsResponse(challengeB64, publicKey);
    }

    @Transactional
    public PasskeyBoundResponse finishRegistration(User user, FinishRegistrationRequest request) {
        byte[] clientDataJSON = Base64UrlUtil.decode(request.credential().response().clientDataJSON());
        byte[] attestationObject = Base64UrlUtil.decode(request.credential().response().attestationObject());
        String challengeB64 = extractChallenge(clientDataJSON);
        PendingChallenge pending = consumeChallenge(challengeB64, user.getId(), "registration");

        ServerProperty serverProperty = serverProperty(pending, challengeB64);
        RegistrationRequest registrationRequest = new RegistrationRequest(attestationObject, clientDataJSON);
        RegistrationParameters registrationParameters = new RegistrationParameters(serverProperty, false, true);
        RegistrationData registrationData = webAuthnManager.verify(registrationRequest, registrationParameters);

        AttestedCredentialData acd = registrationData.getAttestationObject()
                .getAuthenticatorData()
                .getAttestedCredentialData();
        if (acd == null) {
            throw new IllegalArgumentException("Attestation missing credential data");
        }

        String credentialId = Base64UrlUtil.encodeToString(acd.getCredentialId());
        if (passkeyRepository.existsById(credentialId)) {
            throw new IllegalArgumentException("This passkey is already registered");
        }

        String deviceName = request.deviceName() == null || request.deviceName().isBlank()
                ? "Passkey device"
                : request.deviceName().trim();
        int deviceType = request.deviceType() == null ? 1 : request.deviceType();

        Device device = Device.builder()
                .deviceName(deviceName)
                .deviceType(deviceType)
                .active(false)
                .userId(user.getId())
                .lastSeenAt(Instant.now())
                .build();
        device = deviceRepository.save(device);

        PasskeyCredential credential = PasskeyCredential.builder()
                .credentialId(credentialId)
                .userId(user.getId())
                .deviceId(device.getId())
                .attestedCredentialData(attestedCredentialDataConverter.convert(acd))
                .signatureCount(registrationData.getAttestationObject().getAuthenticatorData().getSignCount())
                .createdAt(Instant.now())
                .build();
        passkeyRepository.save(credential);

        AuthResponse auth = authenticationService.toAuthResponse(user, false, device.getId());
        return new PasskeyBoundResponse(DeviceResponse.from(device), auth);
    }

    public AssertionOptionsResponse beginAssertion(User user, String requestOrigin) {
        List<PasskeyCredential> credentials = passkeyRepository.findByUserId(user.getId());
        if (credentials.isEmpty()) {
            throw new IllegalArgumentException("No passkeys registered for this account");
        }
        return buildAssertionOptions(user.getId(), credentials, requestOrigin);
    }

    /** Same message for "no such user" and "user has no passkeys" so the endpoint cannot enumerate accounts. */
    static final String PASSKEY_LOGIN_UNAVAILABLE = "Passkey sign-in is not available. Check the username or sign in with your password.";

    @Transactional(readOnly = true)
    public AssertionOptionsResponse beginAssertionForUsername(String username, String requestOrigin) {
        User user = userRepository.findByUsername(username.trim())
                .orElseThrow(() -> new AuthenticationException(PASSKEY_LOGIN_UNAVAILABLE));
        List<PasskeyCredential> credentials = passkeyRepository.findByUserId(user.getId());
        if (credentials.isEmpty()) {
            throw new AuthenticationException(PASSKEY_LOGIN_UNAVAILABLE);
        }
        return buildAssertionOptions(user.getId(), credentials, requestOrigin);
    }

    @Transactional
    public PasskeyBoundResponse finishAssertion(User expectedUser, FinishAssertionRequest request) {
        return verifyAssertion(expectedUser, request, true);
    }

    @Transactional
    public PasskeyBoundResponse finishAssertionLogin(FinishAssertionRequest request) {
        String credentialId = request.credential().id();
        PasskeyCredential stored = passkeyRepository.findById(credentialId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown passkey"));
        User user = userRepository.findById(stored.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("User not found for passkey"));
        return verifyAssertion(user, request, false);
    }

    private AssertionOptionsResponse buildAssertionOptions(
            Long userId,
            List<PasskeyCredential> credentials,
            String requestOrigin) {
        CeremonyContext ctx = resolveContext(requestOrigin);
        byte[] challenge = randomBytes(32);
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        challenges.put(challengeB64, new PendingChallenge(
                userId,
                "assertion",
                ctx.rpId(),
                ctx.origin(),
                Instant.now().plusMillis(CHALLENGE_TTL_MS)));

        List<Map<String, Object>> allow = credentials.stream()
                .map(c -> Map.<String, Object>of("type", "public-key", "id", c.getCredentialId()))
                .collect(Collectors.toCollection(ArrayList::new));

        Map<String, Object> publicKey = new LinkedHashMap<>();
        publicKey.put("challenge", challengeB64);
        publicKey.put("timeout", 60_000);
        publicKey.put("rpId", ctx.rpId());
        publicKey.put("allowCredentials", allow);
        publicKey.put("userVerification", "preferred");
        return new AssertionOptionsResponse(challengeB64, publicKey);
    }

    private PasskeyBoundResponse verifyAssertion(User user, FinishAssertionRequest request, boolean requireUserMatch) {
        byte[] credentialIdBytes = Base64UrlUtil.decode(request.credential().rawId());
        byte[] clientDataJSON = Base64UrlUtil.decode(request.credential().response().clientDataJSON());
        byte[] authenticatorData = Base64UrlUtil.decode(request.credential().response().authenticatorData());
        byte[] signature = Base64UrlUtil.decode(request.credential().response().signature());
        byte[] userHandle = request.credential().response().userHandle() == null
                || request.credential().response().userHandle().isBlank()
                        ? null
                        : Base64UrlUtil.decode(request.credential().response().userHandle());

        String challengeB64 = extractChallenge(clientDataJSON);
        PendingChallenge pending = consumeChallenge(challengeB64, user.getId(), "assertion");

        String credentialId = Base64UrlUtil.encodeToString(credentialIdBytes);
        PasskeyCredential stored = passkeyRepository.findById(credentialId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown passkey"));
        if (requireUserMatch && !stored.getUserId().equals(user.getId())) {
            throw new IllegalArgumentException("Passkey does not belong to this account");
        }

        AttestedCredentialData acd = attestedCredentialDataConverter.convert(stored.getAttestedCredentialData());
        AuthenticatorImpl authenticator = new AuthenticatorImpl(acd, null, stored.getSignatureCount());

        ServerProperty serverProperty = serverProperty(pending, challengeB64);
        AuthenticationRequest authenticationRequest =
                new AuthenticationRequest(credentialIdBytes, userHandle, authenticatorData, clientDataJSON, signature);
        AuthenticationParameters authenticationParameters =
                new AuthenticationParameters(serverProperty, authenticator, null, false, true);
        AuthenticationData authenticationData =
                webAuthnManager.verify(authenticationRequest, authenticationParameters);

        // Synced passkeys (iCloud Keychain, Google Password Manager, Bitwarden, ...)
        // always report a counter of 0. webauthn4j only enforces a strictly
        // increasing counter when the stored or presented value is > 0, so 0/0
        // passes. Never move the stored counter backwards.
        long presented = authenticationData.getAuthenticatorData().getSignCount();
        stored.setSignatureCount(Math.max(stored.getSignatureCount(), presented));
        passkeyRepository.save(stored);

        Device device = deviceRepository.findById(stored.getDeviceId())
                .orElseThrow(() -> new IllegalArgumentException("Device missing for passkey"));
        AuthResponse auth = authenticationService.toAuthResponse(user, false, device.getId());
        return new PasskeyBoundResponse(DeviceResponse.from(device), auth);
    }

    private ServerProperty serverProperty(PendingChallenge pending, String challengeB64) {
        Set<String> originStrings = new LinkedHashSet<>(properties.originSet());
        if (pending.origin() != null && !pending.origin().isBlank()) {
            originStrings.add(pending.origin());
        }
        if (originStrings.isEmpty()) {
            originStrings.add("http://localhost:3000");
        }
        Set<Origin> origins = originStrings.stream().map(Origin::new).collect(Collectors.toCollection(LinkedHashSet::new));
        return new ServerProperty(origins, pending.rpId(), new DefaultChallenge(challengeB64));
    }

    public record CeremonyContext(String rpId, String origin) {
    }

    /**
     * Prefer the browser Origin host so production tunnels/domains work without
     * forcing WEBAUTHN_RP_ID. Explicit non-localhost rp-id still wins.
     */
    public CeremonyContext resolveContext(String requestOrigin) {
        String origin = normalizeOrigin(requestOrigin);
        String host = hostFromOrigin(origin);
        String configured = properties.rpId() == null ? "" : properties.rpId().trim();
        boolean useRequestHost = configured.isEmpty()
                || "auto".equalsIgnoreCase(configured)
                || ("localhost".equalsIgnoreCase(configured)
                        && host != null
                        && !"localhost".equalsIgnoreCase(host)
                        && !"127.0.0.1".equals(host));
        String rpId = useRequestHost
                ? (host != null ? host : "localhost")
                : configured;
        String resolvedOrigin = origin != null
                ? origin
                : ("localhost".equals(rpId) || "127.0.0.1".equals(rpId)
                        ? "http://localhost:3000"
                        : "https://" + rpId);
        return new CeremonyContext(rpId, resolvedOrigin);
    }

    private static String normalizeOrigin(String requestOrigin) {
        if (requestOrigin == null || requestOrigin.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(requestOrigin.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            StringBuilder origin = new StringBuilder()
                    .append(uri.getScheme())
                    .append("://")
                    .append(uri.getHost());
            if (uri.getPort() > 0
                    && !(uri.getPort() == 443 && "https".equalsIgnoreCase(uri.getScheme()))
                    && !(uri.getPort() == 80 && "http".equalsIgnoreCase(uri.getScheme()))) {
                origin.append(':').append(uri.getPort());
            }
            return origin.toString();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String hostFromOrigin(String origin) {
        if (origin == null) {
            return null;
        }
        try {
            return URI.create(origin).getHost();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private PendingChallenge consumeChallenge(String challengeB64, Long userId, String type) {
        PendingChallenge pending = challenges.remove(challengeB64);
        if (pending == null || pending.expiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Challenge expired or unknown");
        }
        if (!pending.userId().equals(userId) || !pending.type().equals(type)) {
            throw new IllegalArgumentException("Challenge mismatch");
        }
        return pending;
    }

    private String extractChallenge(byte[] clientDataJSON) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> json = objectConverter.getJsonConverter()
                    .readValue(new String(clientDataJSON, java.nio.charset.StandardCharsets.UTF_8), Map.class);
            Object challenge = json.get("challenge");
            if (!(challenge instanceof String challengeStr) || challengeStr.isBlank()) {
                throw new IllegalArgumentException("clientDataJSON missing challenge");
            }
            return challengeStr;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Invalid clientDataJSON", ex);
        }
    }

    private byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        secureRandom.nextBytes(bytes);
        return bytes;
    }

    private static byte[] longToBytes(long value) {
        byte[] bytes = new byte[8];
        for (int i = 7; i >= 0; i--) {
            bytes[i] = (byte) (value & 0xff);
            value >>= 8;
        }
        return bytes;
    }
}
