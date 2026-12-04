package com.genesis_young.genesis_drop.user.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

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

    public record AuthenticatorAttestationResponseDto(
            @NotBlank String clientDataJSON,
            @NotBlank String attestationObject) {
    }

    public record RegistrationCredentialDto(
            @NotBlank String id,
            @NotBlank String rawId,
            @NotBlank String type,
            @NotNull AuthenticatorAttestationResponseDto response) {
    }

    public record FinishRegistrationRequest(
            @NotNull RegistrationCredentialDto credential,
            String deviceName,
            Integer deviceType) {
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
            @NotNull AuthenticatorAssertionResponseDto response) {
    }

    public record FinishAssertionRequest(
            @NotNull AssertionCredentialDto credential) {
    }

    public record PasskeyBoundResponse(
            DeviceResponse device,
            AuthResponse auth) {
    }

    public record CredentialDescriptorDto(String type, String id) {
    }

    public record AllowCredentialsHint(List<CredentialDescriptorDto> allowCredentials) {
    }
}
