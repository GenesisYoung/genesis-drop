package com.genesis_young.genesis_drop.user.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "genesis-drop.auth")
public record AuthProperties(String jwtSecret, Duration tokenTtl) {
}
