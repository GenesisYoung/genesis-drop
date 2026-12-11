package com.genesis_young.genesis_drop.user.webauthn;

import java.security.SecureRandom;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.genesis_young.genesis_drop.common.ExpiringStore;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * WebAuthn challenges: random, single use, valid for {@link #TTL}. Replaces the old
 * unbounded ConcurrentHashMap whose entries were only removed when consumed.
 */
@Component
public class ChallengeStore {
    public static final Duration TTL = Duration.ofMinutes(5);

    public enum Purpose {
        REGISTRATION, ASSERTION, LOGIN, PAIRING_APPROVAL
    }

    /**
     * @param userId the user the ceremony is for; null for a username-less (discoverable) login
     * @param subject extra binding, e.g. the pairing request id being approved
     */
    public record PendingChallenge(Long userId, Purpose purpose, String rpId, String origin, String subject) {
    }

    private final SecureRandom random = new SecureRandom();
    private final ExpiringStore<PendingChallenge> store = new ExpiringStore<>(TTL, 50_000);

    public String issue(Long userId, Purpose purpose, CeremonyContext ctx, String subject) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String challenge = Base64UrlUtil.encodeToString(bytes);
        store.put(challenge, new PendingChallenge(userId, purpose, ctx.rpId(), ctx.origin(), subject));
        return challenge;
    }

    /** Removes the challenge; throws if it is unknown, expired, already used or for another purpose. */
    public PendingChallenge consume(String challenge, Purpose purpose) {
        PendingChallenge pending = store.consume(challenge)
                .orElseThrow(() -> new IllegalArgumentException("Challenge expired or unknown"));
        if (pending.purpose() != purpose) {
            throw new IllegalArgumentException("Challenge mismatch");
        }
        return pending;
    }
}
