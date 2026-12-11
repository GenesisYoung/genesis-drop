package com.genesis_young.genesis_drop.common;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Fixed-window rate limiting per (rule, key), kept in memory. Enough for a single
 * instance behind one reverse proxy. Keys are a client IP or a user/username.
 */
@Component
public class RateLimiter {

    /** A named limit: at most {@code limit} hits per {@code window}. */
    public record Rule(String name, int limit, Duration window) {
    }

    public static final Rule LOGIN_IP = new Rule("login-ip", 20, Duration.ofMinutes(5));
    public static final Rule LOGIN_USERNAME = new Rule("login-user", 10, Duration.ofMinutes(5));
    public static final Rule REGISTER_IP = new Rule("register-ip", 10, Duration.ofHours(1));
    public static final Rule PASSKEY_LOGIN_IP = new Rule("passkey-login-ip", 30, Duration.ofMinutes(5));
    public static final Rule PAIRING_CREATE_IP = new Rule("pairing-create-ip", 10, Duration.ofMinutes(10));
    public static final Rule PAIRING_CLAIM_IP = new Rule("pairing-claim-ip", 400, Duration.ofMinutes(10));
    public static final Rule PAIRING_LOOKUP_USER = new Rule("pairing-lookup-user", 10, Duration.ofMinutes(1));
    public static final Rule PAIRING_LOOKUP_IP = new Rule("pairing-lookup-ip", 30, Duration.ofMinutes(10));
    public static final Rule RECOVERY_USER = new Rule("recovery-user", 5, Duration.ofMinutes(15));
    public static final Rule RECOVERY_IP = new Rule("recovery-ip", 10, Duration.ofMinutes(15));
    public static final Rule DEVICE_CHALLENGE_USER = new Rule("device-challenge-user", 120, Duration.ofMinutes(1));

    private final boolean enabled;
    private final Map<String, Cache<String, AtomicInteger>> windows = new ConcurrentHashMap<>();

    public RateLimiter(SecurityProperties properties) {
        this.enabled = properties.rateLimitEnabled();
    }

    /** Counts one hit and throws {@link TooManyRequestsException} once the rule's limit is exceeded. */
    public void check(Rule rule, String key) {
        if (!enabled || key == null) {
            return;
        }
        Cache<String, AtomicInteger> cache = windows.computeIfAbsent(rule.name(), name -> Caffeine.newBuilder()
                .expireAfterWrite(rule.window())
                .maximumSize(100_000)
                .build());
        AtomicInteger counter = cache.get(key.toLowerCase(), k -> new AtomicInteger());
        if (counter.incrementAndGet() > rule.limit()) {
            throw new TooManyRequestsException();
        }
    }
}
