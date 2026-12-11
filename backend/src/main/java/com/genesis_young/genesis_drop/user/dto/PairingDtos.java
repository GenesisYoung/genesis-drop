package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;

import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionCredentialDto;
import com.genesis_young.genesis_drop.user.dto.WebAuthnDtos.AssertionOptionsResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class PairingDtos {
    private PairingDtos() {
    }

    public record CreatePairingRequest(@NotNull @Valid DeviceKeyRequest device) {
    }

    /**
     * @param code shown to the user and encoded in the QR code (single use)
     * @param pollToken secret for this browser only; needed to claim the result
     */
    public record CreatePairingResponse(
            String pairingId,
            String code,
            String pollToken,
            Instant expiresAt,
            String approveUrl) {
    }

    /** {@code signature}: device key over {@code "genesis-drop/pairing-claim/v1\n" + pairingId + "\n" + pollToken}. */
    public record ClaimPairingRequest(
            @NotBlank String pairingId,
            @NotBlank String pollToken,
            @NotBlank String signature) {
    }

    /** @param status pending | approved | denied | expired | claimed */
    public record ClaimPairingResponse(String status, DeviceResponse device, AuthResponse auth) {
    }

    public record PairingCodeRequest(@NotBlank @Size(max = 32) String code) {
    }

    /**
     * What the approving device is asked to confirm.
     *
     * @param approvalMethod "passkey" (a user-verifying assertion is required) or "password"
     *        (the account has no passkeys)
     * @param assertion options for the user-verifying assertion when approvalMethod is "passkey"
     */
    public record PairingLookupResponse(
            String pairingId,
            String deviceName,
            int deviceType,
            String userAgent,
            String ipAddress,
            Instant createdAt,
            Instant expiresAt,
            String approvalMethod,
            AssertionOptionsResponse assertion) {
    }

    public record ApprovePairingRequest(
            @NotBlank @Size(max = 32) String code,
            @Valid AssertionCredentialDto credential,
            @Size(max = 72) String password) {
    }

    public record ApprovePairingResponse(DeviceResponse device) {
    }
}
