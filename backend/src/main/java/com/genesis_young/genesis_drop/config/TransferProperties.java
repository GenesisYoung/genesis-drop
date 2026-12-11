package com.genesis_young.genesis_drop.config;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * @param retention how long staged files wait for the receiver
 * @param tempDir where staged files are stored
 * @param realtimeMaxSize largest file pushed straight over the WebSocket. Realtime
 *        delivery holds the whole file in memory, so bigger files are always staged
 *        and the receiver downloads them over HTTP (streamed from disk).
 */
@ConfigurationProperties(prefix = "genesis-drop.transfer")
public record TransferProperties(Duration retention, Path tempDir, DataSize realtimeMaxSize) {

    @ConstructorBinding
    public TransferProperties(Duration retention, Path tempDir, @DefaultValue("32MB") DataSize realtimeMaxSize) {
        this.retention = retention;
        this.tempDir = tempDir;
        this.realtimeMaxSize = realtimeMaxSize;
    }

    public TransferProperties(Duration retention, Path tempDir) {
        this(retention, tempDir, DataSize.ofMegabytes(32));
    }
}
