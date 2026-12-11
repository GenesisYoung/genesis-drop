package com.genesis_young.genesis_drop.user.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.genesis_young.genesis_drop.user.dto.DeviceDtos.DeviceSessionResponse;
import com.genesis_young.genesis_drop.user.dto.DeviceKeyRequest;
import com.genesis_young.genesis_drop.user.dto.DeviceResponse;
import com.genesis_young.genesis_drop.user.dto.RecoveryDtos.RecoveryCodesResponse;
import com.genesis_young.genesis_drop.user.dto.RecoveryDtos.RecoveryStatusResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.RecoveryCode;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;
import com.genesis_young.genesis_drop.user.exception.ForbiddenException;
import com.genesis_young.genesis_drop.user.repository.RecoveryCodeRepository;
import com.genesis_young.genesis_drop.user.security.AuthMethod;
import com.genesis_young.genesis_drop.user.security.AuthPrincipal;

/**
 * One-time recovery codes: enroll a new device when no passkey or other device is
 * available. Generated in batches (default 10), shown once, stored as BCrypt hashes
 * with the same PasswordEncoder as passwords. Regenerating invalidates the old batch.
 */
@Service
public class RecoveryCodeService {
    private final RecoveryCodeRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;
    private final DeviceBindingService deviceBindingService;
    private final AuthenticationService authenticationService;
    private final AuditService auditService;

    public RecoveryCodeService(
            RecoveryCodeRepository repository,
            PasswordEncoder passwordEncoder,
            SecurityProperties properties,
            DeviceBindingService deviceBindingService,
            AuthenticationService authenticationService,
            AuditService auditService) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.deviceBindingService = deviceBindingService;
        this.authenticationService = authenticationService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public RecoveryStatusResponse status(Long userId) {
        List<RecoveryCode> all = repository.findByUserIdOrderByCreatedAtDesc(userId);
        long remaining = all.stream().filter(c -> c.getUsedAt() == null).count();
        Instant generatedAt = all.isEmpty() ? null : all.get(0).getCreatedAt();
        return new RecoveryStatusResponse(remaining, all.size(), generatedAt);
    }

    /** Only from a bound device, so a stolen password alone cannot mint recovery codes. */
    @Transactional
    public RecoveryCodesResponse regenerate(AuthPrincipal principal, ClientInfo client) {
        if (!principal.isDeviceBound()) {
            throw new ForbiddenException("Recovery codes can only be generated from one of your devices");
        }
        Long userId = principal.userId();
        repository.deleteAllForUser(userId);
        Instant now = Instant.now();
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < properties.recoveryCodeCount(); i++) {
            String code = OneTimeCodes.generate(2, 5); // 10 chars, 50 bits
            codes.add(code);
            repository.save(RecoveryCode.builder()
                    .userId(userId)
                    .codeHash(passwordEncoder.encode(OneTimeCodes.normalize(code)))
                    .createdAt(now)
                    .build());
        }
        auditService.record(userId, AuditService.Type.RECOVERY_CODES_GENERATED, codes.size() + " codes",
                principal.deviceId(), client);
        return new RecoveryCodesResponse(codes, now);
    }

    /**
     * Uses one code to bind this browser as a new device. Requires a signed-in session
     * (password login), so password + recovery code together enroll a device.
     */
    @Transactional
    public DeviceSessionResponse redeem(AuthPrincipal principal, String code, DeviceKeyRequest key,
            ClientInfo client) {
        Long userId = principal.userId();
        String normalized = OneTimeCodes.normalize(code);
        RecoveryCode match = null;
        if (normalized.length() == 10) {
            for (RecoveryCode candidate : repository.findByUserIdAndUsedAtIsNull(userId)) {
                if (passwordEncoder.matches(normalized, candidate.getCodeHash())) {
                    match = candidate;
                    break;
                }
            }
        }
        if (match == null) {
            throw new AuthenticationException("Invalid or already used recovery code");
        }
        match.setUsedAt(Instant.now());
        repository.save(match);
        Device device = deviceBindingService.bindNew(principal.user(), key, Device.BOUND_VIA_RECOVERY, client);
        auditService.record(userId, AuditService.Type.RECOVERY_CODE_USED,
                repository.countByUserIdAndUsedAtIsNull(userId) + " codes left", device.getId(), client);
        return new DeviceSessionResponse(
                DeviceResponse.from(device),
                authenticationService.toAuthResponse(principal.user(), device.getId(), AuthMethod.RECOVERY));
    }
}
