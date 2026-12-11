package com.genesis_young.genesis_drop.user.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class WebAuthnDtos {
    private WebAuthnDtos() {
    }

    public record RegistrationOptionsResponse(
            String challenge,
            Map<String, Object> publicKey) {
    }

    public record AssertionOptionsResponse(
            String challenge,
            Map<String, Object> publicKey) {
    }

    /** {@code transports} is what the browser reported; stored for display only. */
    public record AuthenticatorAttestationResponseDto(
            @NotBlank String clientDataJSON,
            @NotBlank String attestationObject,
            List<String> transports) {
    }

    public record RegistrationCredentialDto(
            @NotBlank String id,
            @NotBlank String rawId,
            @NotBlank String type,
            @NotNull @Valid AuthenticatorAttestationResponseDto response,
            String authenticatorAttachment) {
    }

    /**
     * @param label name for the new passkey (defaults to {@code deviceName})
     * @param device when present, this browser is bound as a new device with this key
     */
    public record FinishRegistrationRequest(
            @NotNull @Valid RegistrationCredentialDto credential,
            @Size(max = 100) String label,
            @Size(max = 100) String deviceName,
            Integer deviceType,
            @Valid DeviceKeyRequest device) {
    }

    public record AuthenticatorAssertionResponseDto(
            @NotBlank String clientDataJSON,
            @NotBlank String authenticatorData,
            @NotBlank String signature,
            String userHandle) {
    }

    public record AssertionCredentialDto(
            @NotBlank String id,
            @NotBlank String rawId,
            @NotBlank String type,
            @NotNull @Valid AuthenticatorAssertionResponseDto response) {
    }

    /**
     * @param device when present, bind this browser (new device, or upgrade of {@code legacyDeviceId})
     * @param legacyDeviceId the id this browser stored under the old passkey-only scheme
     */
    public record FinishAssertionRequest(
            @NotNull @Valid AssertionCredentialDto credential,
            @Valid DeviceKeyRequest device,
            String legacyDeviceId) {
    }

    /** {@code username} is optional: without it the browser offers any discoverable passkey. */
    public record LoginOptionsRequest(@Size(max = 50) String username) {
    }

    public record PasskeyBoundResponse(
            DeviceResponse device,
            AuthResponse auth,
            CredentialResponse credential) {
    }

    public record RenameCredentialRequest(@NotBlank @Size(max = 100) String label) {
    }
}
