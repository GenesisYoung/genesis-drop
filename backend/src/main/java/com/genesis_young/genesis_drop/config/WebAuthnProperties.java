package com.genesis_young.genesis_drop.config;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "genesis-drop.webauthn")
public record WebAuthnProperties(String rpId, String rpName, String origins) {

    public Set<String> originSet() {
        if (origins == null || origins.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
