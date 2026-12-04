package com.genesis_young.genesis_drop.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "genesis-drop.transfer")
public record TransferProperties(Duration retention, Path tempDir) {
}
