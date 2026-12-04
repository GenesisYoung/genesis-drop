package com.genesis_young.genesis_drop.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

import com.genesis_young.genesis_drop.config.WebAuthnProperties;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;
import com.genesis_young.genesis_drop.user.repository.PasskeyCredentialRepository;
import com.genesis_young.genesis_drop.user.repository.UserRepository;

class PasskeyServiceRpIdTest {

    private PasskeyService service(String rpId) {
        return new PasskeyService(
                new WebAuthnProperties(rpId, "Genesis Drop", "http://localhost:3000"),
                mock(PasskeyCredentialRepository.class),
                mock(DeviceRepository.class),
                mock(UserRepository.class),
                mock(AuthenticationService.class));
    }

    @Test
    void autoUsesRequestHostOnProductionOrigin() {
        var ctx = service("auto").resolveContext("https://gdrop.genesis-young.com/setup-passkey");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
        assertThat(ctx.origin()).isEqualTo("https://gdrop.genesis-young.com");
    }

    @Test
    void localhostConfigYieldsToNonLocalOrigin() {
        var ctx = service("localhost").resolveContext("https://gdrop.genesis-young.com");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
    }

    @Test
    void explicitPinnedRpIdIsRespected() {
        var ctx = service("gdrop.genesis-young.com").resolveContext("https://gdrop.genesis-young.com");
        assertThat(ctx.rpId()).isEqualTo("gdrop.genesis-young.com");
    }
}
