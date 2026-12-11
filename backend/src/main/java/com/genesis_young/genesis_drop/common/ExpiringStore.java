package com.genesis_young.genesis_drop.common;

import java.time.Duration;
import java.util.Optional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

/**
 * A bounded, in-memory key/value store whose entries expire after a fixed TTL and
 * can be consumed exactly once. Used for WebAuthn challenges, device-proof
 * challenges and WebSocket tickets. Expiry and the size bound are explicit (Caffeine
 * evicts expired entries itself), so nothing accumulates when a ceremony is abandoned.
 * Single-instance only: entries are lost on restart, which just means a user retries.
 */
public final class ExpiringStore<V> {
    private final Cache<String, V> cache;

    public ExpiringStore(Duration ttl, long maximumSize) {
        this(ttl, maximumSize, Ticker.systemTicker());
    }

    public ExpiringStore(Duration ttl, long maximumSize, Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(ttl)
                .maximumSize(maximumSize)
                .ticker(ticker)
                .build();
    }

    public void put(String key, V value) {
        cache.put(key, value);
    }

    /** Removes and returns the entry; a second call with the same key returns empty. */
    public Optional<V> consume(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.asMap().remove(key));
    }

    public long estimatedSize() {
        cache.cleanUp();
        return cache.estimatedSize();
    }
}
