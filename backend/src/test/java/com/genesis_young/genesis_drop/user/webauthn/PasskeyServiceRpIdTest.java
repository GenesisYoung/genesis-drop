package com.genesis_young.genesis_drop.user.webauthn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.genesis_young.genesis_drop.config.WebAuthnProperties;

/** RP ID / origin resolution (now in {@link RpResolver}; test name kept from the old PasskeyService). */
class PasskeyServiceRpIdTest {

    private static final String ORIGINS = "http://localhost:3000,https://gdrop.genesis-young.com";

    private RpResolver resolver(String rpId) {
        return new RpResolver(new WebAuthnProperties(rpId, "Genesis Drop", ORIGINS));
    }

    @Test
    void autoUsesRequestHostOnProductionOrigin() {
        var ctx = resolver("auto").resolveContext("https://gdrop.genesis-young.com/setup-passkey");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
        assertThat(ctx.origin()).isEqualTo("https://gdrop.genesis-young.com");
    }

    @Test
    void localhostConfigYieldsToNonLocalOrigin() {
        var ctx = resolver("localhost").resolveContext("https://gdrop.genesis-young.com");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
    }

    @Test
    void explicitPinnedRpIdIsRespected() {
        var ctx = resolver("gdrop.genesis-young.com").resolveContext("https://gdrop.genesis-young.com");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
    }

    @Test
    void localDevelopmentOriginUsesLocalhost() {
        var ctx = resolver("auto").resolveContext("http://localhost:3000");
        assertThat(ctx.rpId()).isEqualTo("localhost");
        assertThat(ctx.origin()).isEqualTo("http://localhost:3000");
    }

    @Test
    void originsOutsideTheAllowListAreRejected() {
        assertThatThrownBy(() -> resolver("auto").resolveContext("https://evil.example"))
                .isInstanceOf(OriginNotAllowedException.class);
        // A look-alike host or a different port is a different origin.
        assertThatThrownBy(() -> resolver("auto").resolveContext("https://gdrop.genesis-young.com.evil.example"))
                .isInstanceOf(OriginNotAllowedException.class);
        assertThatThrownBy(() -> resolver("auto").resolveContext("http://localhost:3001"))
                .isInstanceOf(OriginNotAllowedException.class);
    }
}
