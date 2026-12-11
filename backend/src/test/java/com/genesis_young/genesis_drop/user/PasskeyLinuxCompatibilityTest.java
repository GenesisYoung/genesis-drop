package com.genesis_young.genesis_drop.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.genesis_young.genesis_drop.testsupport.ApiClient;
import com.genesis_young.genesis_drop.testsupport.ApiClient.Response;
import com.genesis_young.genesis_drop.testsupport.SoftAuthenticator;

import tools.jackson.databind.JsonNode;

/**
 * Regression tests for the Linux login bug: registration options must not force a
 * platform authenticator, and synced passkeys (counter always 0) must keep working.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PasskeyLinuxCompatibilityTest {

    @Autowired
    MockMvc mvc;

    ApiClient api;
    String username;

    @BeforeEach
    void setUp() {
        api = new ApiClient(mvc);
        username = "u" + UUID.randomUUID().toString().substring(0, 8);
        Response res = api.post("/api/auth/register", Map.of("username", username, "password", "password123"));
        assertThat(res.status()).isEqualTo(201);
        api.token(res.text("/accessToken"));
    }

    private Response registerPasskey(SoftAuthenticator authenticator) {
        Response options = api.post("/api/webauthn/register/options", null);
        assertThat(options.status()).isEqualTo(200);
        String challenge = options.text("/challenge");
        return api.post("/api/webauthn/register", Map.of(
                "credential", authenticator.register(challenge, ApiClient.ORIGIN, ApiClient.RP_ID),
                "deviceName", "Linux Chrome",
                "deviceType", 1));
    }

    private Response passkeyLogin(SoftAuthenticator authenticator, Long counterOverride) {
        ApiClient anonymous = new ApiClient(mvc);
        Response options = anonymous.post("/api/webauthn/login/options", Map.of("username", username));
        assertThat(options.status()).isEqualTo(200);
        String challenge = options.text("/challenge");
        Object credential = counterOverride == null
                ? authenticator.assertion(challenge, ApiClient.ORIGIN, ApiClient.RP_ID)
                : authenticator.assertionWithCounter(challenge, ApiClient.ORIGIN, ApiClient.RP_ID, counterOverride);
        return anonymous.post("/api/webauthn/login", Map.of("credential", credential));
    }

    @Test
    void registrationOptionsDoNotRestrictAuthenticatorType() {
        // First passkey so excludeCredentials is populated.
        assertThat(registerPasskey(new SoftAuthenticator()).status()).isEqualTo(200);

        Response options = api.post("/api/webauthn/register/options", null);
        JsonNode publicKey = options.at("/publicKey");

        assertThat(publicKey.at("/authenticatorSelection").has("authenticatorAttachment")).isFalse();
        assertThat(publicKey.at("/attestation").asString()).isEqualTo("none");
        assertThat(publicKey.at("/authenticatorSelection/userVerification").asString()).isEqualTo("preferred");
        assertThat(publicKey.at("/authenticatorSelection/residentKey").asString()).isEqualTo("preferred");
        assertThat(publicKey.has("hints")).isFalse();
        JsonNode exclude = publicKey.at("/excludeCredentials");
        assertThat(exclude.isArray()).isTrue();
        assertThat(exclude.size()).isEqualTo(1);
        exclude.forEach(entry -> assertThat(entry.has("transports")).isFalse());
    }

    @Test
    void syncedPasskeyWithZeroCounterLogsInRepeatedly() {
        SoftAuthenticator synced = new SoftAuthenticator().synced();
        assertThat(registerPasskey(synced).status()).isEqualTo(200);

        for (int i = 0; i < 3; i++) {
            Response login = passkeyLogin(synced, null);
            assertThat(login.status()).as("login #%d", i).isEqualTo(200);
            assertThat(login.text("/auth/accessToken")).isNotBlank();
        }
    }

    @Test
    void counterRollbackIsRejectedWhenStoredCounterIsPositive() {
        SoftAuthenticator authenticator = new SoftAuthenticator().counter(5);
        assertThat(registerPasskey(authenticator).status()).isEqualTo(200);
        assertThat(passkeyLogin(authenticator, 10L).status()).isEqualTo(200);

        assertThat(passkeyLogin(authenticator, 10L).status()).isNotEqualTo(200);
        assertThat(passkeyLogin(authenticator, 3L).status()).isNotEqualTo(200);
        assertThat(passkeyLogin(authenticator, 11L).status()).isEqualTo(200);
    }

    @Test
    void passkeyLoginOptionsDoNotRevealWhetherAnAccountExists() {
        ApiClient anonymous = new ApiClient(mvc);
        Response unknownUser = anonymous.post("/api/webauthn/login/options", Map.of("username", "no-such-user-xyz"));
        Response noPasskeys = anonymous.post("/api/webauthn/login/options", Map.of("username", username));

        assertThat(unknownUser.status()).isEqualTo(noPasskeys.status());
        assertThat(unknownUser.text("/detail")).isEqualTo(noPasskeys.text("/detail"));
    }
}
