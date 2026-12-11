package com.genesis_young.genesis_drop.user.webauthn;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.genesis_young.genesis_drop.common.ClientInfo;
import com.genesis_young.genesis_drop.user.dto.CredentialResponse;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.entity.PasskeyCredential;
import com.genesis_young.genesis_drop.user.exception.NotFoundException;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.service.AccountPolicy;
import com.genesis_young.genesis_drop.user.service.AuditService;

/** List, rename and revoke a user's passkeys. */
@Service
public class CredentialService {
    private final PasskeyCredentialRepository passkeyRepository;
    private final DeviceRepository deviceRepository;
    private final AccountPolicy accountPolicy;
    private final AuditService auditService;

    public CredentialService(PasskeyCredentialRepository passkeyRepository, DeviceRepository deviceRepository,
            AccountPolicy accountPolicy, AuditService auditService) {
        this.passkeyRepository = passkeyRepository;
        this.deviceRepository = deviceRepository;
        this.accountPolicy = accountPolicy;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<CredentialResponse> list(Long userId) {
        Map<String, String> deviceNames = deviceRepository.findByUserIdAndRevokedAtIsNullOrderByDeviceNameAsc(userId)
                .stream()
                .collect(Collectors.toMap(Device::getId, Device::getDeviceName, (a, b) -> a));
        return passkeyRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(c -> CredentialResponse.from(c, c.getDeviceId() == null ? null : deviceNames.get(c.getDeviceId())))
                .toList();
    }

    @Transactional
    public CredentialResponse rename(Long userId, String credentialId, String label, ClientInfo client) {
        PasskeyCredential credential = require(userId, credentialId);
        String old = credential.getLabel();
        credential.setLabel(label.trim());
        passkeyRepository.save(credential);
        auditService.record(userId, AuditService.Type.CREDENTIAL_RENAMED, old + " -> " + credential.getLabel(),
                credential.getDeviceId(), client);
        return CredentialResponse.from(credential, null);
    }

    @Transactional
    public void revoke(Long userId, String credentialId, ClientInfo client) {
        PasskeyCredential credential = require(userId, credentialId);
        accountPolicy.assertMayRevokeCredential(userId);
        passkeyRepository.delete(credential);
        auditService.record(userId, AuditService.Type.CREDENTIAL_REVOKED, credential.getLabel(),
                credential.getDeviceId(), client);
    }

    private PasskeyCredential require(Long userId, String credentialId) {
        return passkeyRepository.findByCredentialIdAndUserId(credentialId, userId)
                .orElseThrow(() -> new NotFoundException("Passkey not found"));
    }

}
