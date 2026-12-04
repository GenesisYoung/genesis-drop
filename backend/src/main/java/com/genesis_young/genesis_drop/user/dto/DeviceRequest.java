package com.genesis_young.genesis_drop.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeviceRequest(
        @NotBlank @Size(max = 100) String deviceName,
        Integer deviceType,
        String homePath) {
}
