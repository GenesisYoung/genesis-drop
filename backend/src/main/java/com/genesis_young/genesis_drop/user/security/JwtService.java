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

/**
 * Issues and verifies HMAC-signed JWT access tokens.
 *
 * <p>Claims: {@code sub} = user id, {@code did} = device id (only after this browser
 * proved possession of its device key), {@code amr} = how the session was
 * authenticated ({@link AuthMethod}).
 */
@Service
public class JwtService {

    public record IssuedToken(String token, Instant expiresAt) {
    }

    /** Verified token contents. {@code deviceId} is null until the browser is bound. */
    public record TokenClaims(Long userId, String deviceId, AuthMethod method) {
    }

    private static final String USERNAME_CLAIM = "username";
    private static final String DEVICE_CLAIM = "did";
    private static final String METHOD_CLAIM = "amr";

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

    public IssuedToken issue(User user, String deviceId, AuthMethod method) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.tokenTtl());
        var builder = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(USERNAME_CLAIM, user.getUsername())
                .claim(METHOD_CLAIM, method.claim())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt));
        if (deviceId != null) {
            builder.claim(DEVICE_CLAIM, deviceId);
        }
        return new IssuedToken(builder.signWith(key).compact(), expiresAt);
    }

    public TokenClaims verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new TokenClaims(
                    Long.valueOf(claims.getSubject()),
                    claims.get(DEVICE_CLAIM, String.class),
                    AuthMethod.fromClaim(claims.get(METHOD_CLAIM, String.class)));
        } catch (JwtException | IllegalArgumentException ex) {
            throw new AuthenticationException("Invalid or expired token");
        }
    }
}
