package com.genesis_young.genesis_drop.user.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.genesis_young.genesis_drop.user.dto.DeviceKeyRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ApprovePairingRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ApprovePairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ClaimPairingRequest;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.ClaimPairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.CreatePairingResponse;
import com.genesis_young.genesis_drop.user.dto.PairingDtos.PairingLookupResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PairingRequest;
import com.genesis_young.genesis_drop.user.entity.PairingRequest.Status;
import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.exception.ForbiddenException;
import com.genesis_young.genesis_drop.user.exception.NotFoundException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PairingRequestRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;
import com.genesis_young.genesis_drop.user.security.DeviceKeys;
import com.genesis_young.genesis_drop.user.security.SecretHasher;
import com.genesis_young.genesis_drop.user.webauthn.CeremonyContext;
import com.genesis_young.genesis_drop.user.webauthn.ChallengeStore.Purpose;
import com.genesis_young.genesis_drop.user.webauthn.PasskeyAuthenticationService;
import com.genesis_young.genesis_drop.user.webauthn.PasskeyAuthenticationService.VerifiedAssertion;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * "Approve from another signed-in device".
 *
 * <ol>
 * <li>The new browser creates its device key and calls {@link #create}: it gets a short
 * code (8 Crockford-Base32 chars, 40 bits, 5 min, single use, stored as a keyed hash), a
 * QR link and a secret poll token.</li>
 * <li>A signed-in, bound device looks the code up ({@link #lookup}), sees the device
 * name, browser and IP, and approves with a fresh user-verifying passkey assertion,
 * or the account password if the account has no passkeys ({@link #approve}).</li>
 * <li>The new browser polls {@link #claim} with the poll token and a signature from
 * its device key, and receives its device id and a device-bound token.</li>
 * </ol>
 */
@Service
public class PairingService {
    public static final String CLAIM_PREFIX = "genesis-drop/pairing-claim/v1";
    private static final Duration CLAIM_WINDOW = Duration.ofMinutes(10);
    private static final String NOT_FOUND = "Code not found or expired";

    private final PairingRequestRepository repository;
    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final PasskeyCredentialRepository passkeyRepository;
    private final SecurityProperties properties;
    private final SecretHasher hasher;
    private final PasskeyAuthenticationService passkeyAuthenticationService;
    private final AuthenticationService authenticationService;
    private final DeviceBindingService deviceBindingService;
    private final AuditService auditService;
    private final SecureRandom random = new SecureRandom();

    public PairingService(
            PairingRequestRepository repository,
            UserRepository userRepository,
            DeviceRepository deviceRepository,
            PasskeyCredentialRepository passkeyRepository,
            SecurityProperties properties,
            SecretHasher hasher,
            PasskeyAuthenticationService passkeyAuthenticationService,
            AuthenticationService authenticationService,
            DeviceBindingService deviceBindingService,
            AuditService auditService) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.deviceRepository = deviceRepository;
        this.passkeyRepository = passkeyRepository;
        this.properties = properties;
        this.hasher = hasher;
        this.passkeyAuthenticationService = passkeyAuthenticationService;
        this.authenticationService = authenticationService;
        this.deviceBindingService = deviceBindingService;
        this.auditService = auditService;
    }

    public static String claimMessage(String pairingId, String pollToken) {
        return CLAIM_PREFIX + "\n" + pairingId + "\n" + pollToken;
    }

    /**
     * @param principal the signed-in (password) session of the new browser, or null if
     *        anonymous pairing is enabled
     */
    @Transactional
    public CreatePairingResponse create(AuthPrincipal principal, DeviceKeyRequest key, String origin,
            ClientInfo client) {
        if (principal == null && !properties.pairingAllowAnonymous()) {
            throw new AuthenticationException("Sign in with your password first, then request approval");
        }
        if (principal != null && principal.isDeviceBound()) {
            throw new IllegalStateException("This browser is already a device of your account");
        }
        String publicKey = DeviceKeys.requireValidPublicKey(key.publicKey(), key.keyAlg());
        String code = OneTimeCodes.generate(2, 4); // XXXX-XXXX
        byte[] tokenBytes = new byte[32];
        random.nextBytes(tokenBytes);
        String pollToken = Base64UrlUtil.encodeToString(tokenBytes);
        Instant now = Instant.now();
        PairingRequest request = repository.save(PairingRequest.builder()
                .id(UUID.randomUUID().toString())
                .codeHash(hasher.hash(OneTimeCodes.normalize(code)))
                .pollSecretHash(hasher.hash(pollToken))
                .userId(principal == null ? null : principal.userId())
                .publicKey(publicKey)
                .keyAlg(DeviceKeys.ALG_ES256)
                .deviceName(name(key.deviceName()))
                .deviceType(key.deviceType() == null ? 1 : key.deviceType())
                .userAgent(client.userAgent())
                .ipAddress(client.ipAddress())
                .status(Status.PENDING)
                .createdAt(now)
                .expiresAt(now.plus(properties.pairingTtl()))
                .build());
        String approveUrl = origin + "/approve?c=" + code;
        return new CreatePairingResponse(request.getId(), code, pollToken, request.getExpiresAt(), approveUrl);
    }

    /** Called by the approving (signed-in, bound) device after scanning or typing the code. */
    @Transactional
    public PairingLookupResponse lookup(AuthPrincipal principal, String code, CeremonyContext ctx) {
        PairingRequest request = requirePending(principal, code);
        boolean hasPasskeys = passkeyRepository.countByUserId(principal.userId()) > 0;
        return new PairingLookupResponse(
                request.getId(),
                request.getDeviceName(),
                request.getDeviceType(),
                request.getUserAgent(),
                request.getIpAddress(),
                request.getCreatedAt(),
                request.getExpiresAt(),
                hasPasskeys ? "passkey" : "password",
                hasPasskeys
                        ? passkeyAuthenticationService.beginPairingApproval(principal.userId(), request.getId(), ctx)
                        : null);
    }

    @Transactional
    public ApprovePairingResponse approve(AuthPrincipal principal, ApprovePairingRequest body, ClientInfo client) {
        PairingRequest request = requirePending(principal, body.code());
        User user = principal.user();
        if (body.credential() != null) {
            VerifiedAssertion verified = passkeyAuthenticationService.verify(
                    body.credential(), Purpose.PAIRING_APPROVAL, user.getId(), request.getId(), true);
            if (!verified.userVerified()) {
                throw new AuthenticationException("Approving a device requires your PIN or biometrics");
            }
        } else if (body.password() != null && !body.password().isBlank()) {
            if (passkeyRepository.countByUserId(user.getId()) > 0) {
                throw new ForbiddenException("Confirm with one of your passkeys to approve a device");
            }
            authenticationService.verifyPassword(user.getUsername(), body.password());
        } else {
            throw new IllegalArgumentException("Confirm with a passkey or your password");
        }

        Device device = deviceBindingService.bindNew(user,
                new DeviceKeyRequest(request.getPublicKey(), request.getKeyAlg(), request.getDeviceName(),
                        request.getDeviceType()),
                Device.BOUND_VIA_APPROVAL, client);
        request.setStatus(Status.APPROVED);
        request.setUserId(user.getId());
        request.setApprovedAt(Instant.now());
        request.setApprovedByDeviceId(principal.deviceId());
        request.setDeviceId(device.getId());
        repository.save(request);
        return new ApprovePairingResponse(DeviceResponse.from(device));
    }

    @Transactional
    public void deny(AuthPrincipal principal, String code, ClientInfo client) {
        PairingRequest request = requirePending(principal, code);
        request.setStatus(Status.DENIED);
        repository.save(request);
        auditService.record(principal.userId(), AuditService.Type.PAIRING_DENIED, request.getDeviceName(),
                null, client);
    }

    /**
     * Polled by the new browser. Returns "pending" until approved; then, once, the device
     * and a device-bound token. The poll token proves it is the browser that asked, and
     * the signature proves it holds the private key that was approved.
     */
    @Transactional
    public ClaimPairingResponse claim(ClaimPairingRequest body) {
        PairingRequest request = repository.findById(body.pairingId())
                .filter(r -> hasher.matches(body.pollToken(), r.getPollSecretHash()))
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        Instant now = Instant.now();
        if (request.getStatus() == Status.PENDING) {
            if (request.isExpired(now)) {
                request.setStatus(Status.EXPIRED);
                repository.save(request);
                return new ClaimPairingResponse("expired", null, null);
            }
            return new ClaimPairingResponse("pending", null, null);
        }
        if (request.getStatus() != Status.APPROVED) {
            return new ClaimPairingResponse(request.getStatus().name().toLowerCase(), null, null);
        }
        if (request.getApprovedAt().plus(CLAIM_WINDOW).isBefore(now)) {
            return new ClaimPairingResponse("expired", null, null);
        }
        if (!DeviceKeys.verify(request.getPublicKey(), claimMessage(request.getId(), body.pollToken()),
                body.signature())) {
            throw new AuthenticationException("Device signature is invalid");
        }
        Device device = deviceRepository.findByIdAndUserIdAndRevokedAtIsNull(request.getDeviceId(), request.getUserId())
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        User user = userRepository.findById(request.getUserId()).orElseThrow(() -> new NotFoundException(NOT_FOUND));
        request.setStatus(Status.CLAIMED);
        request.setClaimedAt(now);
        repository.save(request);
        return new ClaimPairingResponse("approved", DeviceResponse.from(device),
                authenticationService.toAuthResponse(user, device.getId(), AuthMethod.PAIRING));
    }

    @Transactional
    public int purgeExpired() {
        return repository.deleteExpiredBefore(Instant.now().minus(Duration.ofDays(1)));
    }

    /**
     * Only bound devices may approve, and only requests that are still pending, not
     * expired, and either anonymous or from the same account. Every failure looks the
     * same, so codes of other accounts cannot be probed.
     */
    private PairingRequest requirePending(AuthPrincipal principal, String code) {
        if (!principal.isDeviceBound()) {
            throw new ForbiddenException("Only a device that is already set up can approve new devices");
        }
        String normalized = OneTimeCodes.normalize(code);
        if (normalized.length() != 8) {
            throw new NotFoundException(NOT_FOUND);
        }
        PairingRequest request = repository.findByCodeHash(hasher.hash(normalized))
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        if (request.getStatus() != Status.PENDING || request.isExpired(Instant.now())) {
            throw new NotFoundException(NOT_FOUND);
        }
        if (request.getUserId() != null && !request.getUserId().equals(principal.userId())) {
            throw new NotFoundException(NOT_FOUND);
        }
        return request;
    }

    private static String name(String requested) {
        if (requested == null || requested.isBlank()) {
            return "Web browser";
        }
        String trimmed = requested.trim();
        return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
    }
}
