package com.genesis_young.genesis_drop.user.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.genesis_young.genesis_drop.user.entity.User;
import com.genesis_young.genesis_drop.user.exception.AuthenticationException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/** Issues and verifies HMAC-signed JWT access tokens. */
@Service
public class JwtService {

    public record IssuedToken(String token, Instant expiresAt) {
    }

    private static final String USERNAME_CLAIM = "username";

    private final SecretKey key;
    private final AuthProperties properties;
    private final Clock clock;

    @Autowired
    public JwtService(AuthProperties properties) {
        this.properties = properties;
        this.clock = Clock.systemUTC();
        if (properties.jwtSecret() == null || properties.jwtSecret().isBlank()) {
            throw new IllegalStateException("JWT_SECRET is not set. Generate one with `openssl rand -base64 48` "
                    + "and put it in .env; for local development run with SPRING_PROFILES_ACTIVE=dev.");
        }
        // hmacShaKeyFor rejects keys shorter than 256 bits.
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(properties.jwtSecret()));
    }

    public IssuedToken issue(User user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.tokenTtl());
        String token = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(USERNAME_CLAIM, user.getUsername())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /** @return the user id the token was issued for */
    public Long verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Long.valueOf(claims.getSubject());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new AuthenticationException("Invalid or expired token");
        }
    }
}
