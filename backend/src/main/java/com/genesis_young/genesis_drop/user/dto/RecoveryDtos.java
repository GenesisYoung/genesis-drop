package com.genesis_young.genesis_drop.user.dto;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class RecoveryDtos {
    private RecoveryDtos() {
    }

    public record RecoveryStatusResponse(long remaining, long total, Instant generatedAt) {
    }

    /** Shown once; only hashes are stored. */
    public record RecoveryCodesResponse(List<String> codes, Instant generatedAt) {
    }

    public record RedeemRecoveryCodeRequest(
            @NotBlank @Size(max = 32) String code,
            @NotNull @Valid DeviceKeyRequest device) {
    }
}
