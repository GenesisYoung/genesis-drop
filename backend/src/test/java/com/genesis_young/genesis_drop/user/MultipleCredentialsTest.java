package com.genesis_young.genesis_drop.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.genesis_young.genesis_drop.testsupport.ApiClient;
import com.genesis_young.genesis_drop.testsupport.ApiClient.Response;
import com.genesis_young.genesis_drop.testsupport.Flows;
import com.genesis_young.genesis_drop.testsupport.Flows.BoundUser;
import com.genesis_young.genesis_drop.testsupport.SoftAuthenticator;
import com.genesis_young.genesis_drop.testsupport.SoftDeviceKey;

import tools.jackson.databind.JsonNode;

/** Several passkeys per account (and per device), and managing them. */
@SpringBootTest
@AutoConfigureMockMvc
class MultipleCredentialsTest {

    @Autowired
    MockMvc mvc;

    Flows flows;

    @BeforeEach
    void setUp() {
        flows = new Flows(mvc);
    }

    @Test
    void severalPasskeysOnOneDeviceAllPersistAndSignIn() {
        BoundUser user = flows.boundUser();
        // Add a second (synced) passkey from the bound session, e.g. a password manager.
        SoftAuthenticator manager = new SoftAuthenticator().synced();
        Response second = flows.registerPasskey(user.api(), manager, null, "Password manager");
        assertThat(second.status()).as(second.body().toString()).isEqualTo(200);

        Response list = user.api().get("/api/webauthn/credentials");
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body().size()).isEqualTo(2);
        JsonNode synced = find(list.body(), manager.credentialIdB64());
        assertThat(synced.get("label").asString()).isEqualTo("Password manager");
        assertThat(synced.get("backupEligible").asBoolean()).isTrue();
        assertThat(synced.get("backupState").asBoolean()).isTrue();
        assertThat(synced.get("transports").toString()).contains("hybrid");

        // Both sign in.
        for (SoftAuthenticator authenticator : new SoftAuthenticator[] { user.authenticator(), manager }) {
            Response login = flows.passkeyLogin(flows.client(), user.username(), authenticator, null, null);
            assertThat(login.status()).as(login.body().toString()).isEqualTo(200);
        }
    }

    @Test
    void registrationOptionsExcludeExistingCredentialsWithoutTransports() {
        BoundUser user = flows.boundUser();
        Response options = user.api().post("/api/webauthn/register/options", null);
        assertThat(options.status()).isEqualTo(200);
        JsonNode exclude = options.at("/publicKey/excludeCredentials");
        assertThat(exclude.size()).isEqualTo(1);
        assertThat(exclude.get(0).has("transports")).isFalse();
        assertThat(options.at("/publicKey/attestation").asString()).isEqualTo("none");
        assertThat(options.at("/publicKey/authenticatorSelection/userVerification").asString()).isEqualTo("preferred");
        assertThat(options.at("/publicKey/authenticatorSelection").has("authenticatorAttachment")).isFalse();
        assertThat(options.at("/publicKey/authenticatorSelection/requireResidentKey").asBoolean()).isFalse();
    }

    @Test
    void renameAndRevokeWithLastCredentialGuard() {
        BoundUser user = flows.boundUser();
        ApiClient api = user.api();
        String firstId = user.authenticator().credentialIdB64();

        Response renamed = api.patch("/api/webauthn/credentials/" + firstId, Map.of("label", "Work laptop"));
        assertThat(renamed.status()).as(renamed.body().toString()).isEqualTo(200);
        assertThat(renamed.text("/label")).isEqualTo("Work laptop");

        // Last passkey, no recovery codes: refused.
        assertThat(api.delete("/api/webauthn/credentials/" + firstId).status()).isEqualTo(409);

        SoftAuthenticator second = new SoftAuthenticator();
        assertThat(flows.registerPasskey(api, second, null, "Phone").status()).isEqualTo(200);
        assertThat(api.delete("/api/webauthn/credentials/" + firstId).status()).isEqualTo(204);
        assertThat(api.get("/api/webauthn/credentials").body().size()).isEqualTo(1);

        // A revoked passkey no longer signs in.
        Response login = flows.passkeyLogin(flows.client(), user.username(), user.authenticator(), null, null);
        assertThat(login.status()).isEqualTo(401);

        // Last again: allowed once recovery codes exist.
        String secondId = second.credentialIdB64();
        assertThat(api.delete("/api/webauthn/credentials/" + secondId).status()).isEqualTo(409);
        assertThat(api.post("/api/security/recovery-codes", null).status()).isEqualTo(200);
        assertThat(api.delete("/api/webauthn/credentials/" + secondId).status()).isEqualTo(204);
    }

    @Test
    void otherUsersCannotSeeOrTouchMyCredentials() {
        BoundUser alice = flows.boundUser();
        BoundUser mallory = flows.boundUser();
        String aliceCred = alice.authenticator().credentialIdB64();

        assertThat(mallory.api().patch("/api/webauthn/credentials/" + aliceCred, Map.of("label", "x")).status())
                .isEqualTo(404);
        assertThat(mallory.api().delete("/api/webauthn/credentials/" + aliceCred).status()).isEqualTo(404);
        assertThat(mallory.api().get("/api/webauthn/credentials").body().size()).isEqualTo(1);
    }

    @Test
    void syncedPasskeyOnASecondBrowserBindsASecondDevice() {
        String username = Flows.newUsername();
        ApiClient first = flows.signUp(username);
        SoftAuthenticator synced = new SoftAuthenticator().synced();
        Response reg = flows.registerPasskey(first, synced, new SoftDeviceKey(), "Laptop");
        assertThat(reg.status()).isEqualTo(200);

        // Same passkey (synced through the password manager) used on another browser.
        Response login = flows.passkeyLogin(flows.client(), null, synced, new SoftDeviceKey(), null);
        assertThat(login.status()).as(login.body().toString()).isEqualTo(200);
        assertThat(login.text("/device/id")).isNotEqualTo(reg.text("/device/id"));
        assertThat(login.text("/device/boundVia")).isEqualTo("passkey");
        assertThat(first.get("/api/devices").body().size()).isEqualTo(2);
    }

    private static JsonNode find(JsonNode list, String credentialId) {
        for (JsonNode node : list) {
            if (credentialId.equals(node.get("id").asString())) {
                return node;
            }
        }
        throw new AssertionError("credential " + credentialId + " not in " + list);
    }
}
