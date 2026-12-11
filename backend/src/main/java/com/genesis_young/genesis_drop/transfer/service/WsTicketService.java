package com.genesis_young.genesis_drop.transfer.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.genesis_young.genesis_drop.common.ExpiringStore;
import com.webauthn4j.util.Base64UrlUtil;

/**
 * One-time WebSocket tickets. The JWT used to travel in the /ws query string, which
 * ends up in proxy and access logs. Now the browser gets a ticket over authenticated
 * REST (with a device proof) and connects with {@code /ws?ticket=...}; the ticket is
 * valid for 30 seconds and only once, so a logged one is worthless.
 */
@Service
public class WsTicketService {
    public static final Duration TTL = Duration.ofSeconds(30);

    public record Ticket(Long userId, String deviceId) {
    }

    public record IssuedTicket(String ticket, Instant expiresAt) {
    }

    private final SecureRandom random = new SecureRandom();
    private final ExpiringStore<Ticket> tickets = new ExpiringStore<>(TTL, 50_000);

    public IssuedTicket issue(Long userId, String deviceId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64UrlUtil.encodeToString(bytes);
        tickets.put(ticket, new Ticket(userId, deviceId));
        return new IssuedTicket(ticket, Instant.now().plus(TTL));
    }

    public Optional<Ticket> consume(String ticket) {
        return tickets.consume(ticket);
    }
}
