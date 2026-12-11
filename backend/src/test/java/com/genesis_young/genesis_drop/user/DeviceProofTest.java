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
import com.genesis_young.genesis_drop.testsupport.SoftDeviceKey;
import com.genesis_young.genesis_drop.transfer.service.WsTicketService;

/** Proof of possession of the device key: valid, wrong key, replay, revoked device. */
@SpringBootTest
@AutoConfigureMockMvc
class DeviceProofTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    WsTicketService tickets;

    Flows flows;

    @BeforeEach
    void setUp() {
        flows = new Flows(mvc);
    }

    @Test
    void validProofIsAcceptedOnce() {
        BoundUser user = flows.boundUser();
        String proof = flows.proof(user.api(), user.deviceId(), user.key());

        Response pending = flows.withProof(user.api(), proof, api -> api.get("/api/transfers/pending"));
        assertThat(pending.status()).as(pending.body().toString()).isEqualTo(200);

        // Replaying the same proof fails: challenges are single use.
        Response replay = flows.withProof(user.api(), proof, api -> api.get("/api/transfers/pending"));
        assertThat(replay.status()).isEqualTo(401);
    }

    @Test
    void missingOrWrongKeyIsRejected() {
        BoundUser user = flows.boundUser();
        assertThat(user.api().get("/api/transfers/pending").status()).isEqualTo(401);

        String forged = flows.proof(user.api(), user.deviceId(), new SoftDeviceKey());
        Response res = flows.withProof(user.api(), forged, api -> api.get("/api/transfers/pending"));
        assertThat(res.status()).isEqualTo(401);
    }

    @Test
    void anotherUsersDeviceCannotBeClaimed() {
        BoundUser alice = flows.boundUser();
        BoundUser mallory = flows.boundUser();
        // From a device-bound token (bound to another device) and from a password-only token.
        assertThat(mallory.api().post("/api/devices/challenge", Map.of("deviceId", alice.deviceId())).status())
                .isEqualTo(401);
        ApiClient passwordOnly = flows.passwordLogin(mallory.username());
        assertThat(passwordOnly.post("/api/devices/challenge", Map.of("deviceId", alice.deviceId())).status())
                .isEqualTo(401);
    }

    @Test
    void passwordLoginResumesAKnownDeviceOnlyWithItsKey() {
        BoundUser user = flows.boundUser();
        ApiClient fresh = flows.passwordLogin(user.username());
        // A password-only token has no device yet.
        assertThat(fresh.get("/api/transfers/pending").status()).isEqualTo(401);

        String proof = flows.proof(fresh, user.deviceId(), user.key());
        Response resumed = flows.withProof(fresh, proof, api -> api.post("/api/devices/resume", null));
        assertThat(resumed.status()).as(resumed.body().toString()).isEqualTo(200);
        assertThat(resumed.text("/auth/deviceId")).isEqualTo(user.deviceId());

        ApiClient other = flows.passwordLogin(user.username());
        String wrong = flows.proof(other, user.deviceId(), new SoftDeviceKey());
        assertThat(flows.withProof(other, wrong, api -> api.post("/api/devices/resume", null)).status())
                .isEqualTo(401);
    }

    @Test
    void revokedDeviceLosesItsTokenAndCannotProve() {
        BoundUser user = flows.boundUser();
        // Second device so the first may be revoked from it.
        BoundUser second = new BoundUser(user.username(), flows.client(), user.authenticator(), new SoftDeviceKey(), null);
        Response login = flows.passkeyLogin(second.api(), user.username(), user.authenticator(), second.key(), null);
        assertThat(login.status()).isEqualTo(200);

        assertThat(second.api().delete("/api/devices/" + user.deviceId()).status()).isEqualTo(204);

        // The revoked device's token stops working immediately.
        assertThat(user.api().get("/api/devices").status()).isEqualTo(401);
        // And a fresh password session cannot resume it.
        ApiClient fresh = flows.passwordLogin(user.username());
        Response challenge = fresh.post("/api/devices/challenge", Map.of("deviceId", user.deviceId()));
        assertThat(challenge.status()).isEqualTo(401);
        // The remaining device still lists only itself.
        assertThat(second.api().get("/api/devices").body().size()).isEqualTo(1);
    }

    @Test
    void webSocketTicketNeedsProofAndIsSingleUse() {
        BoundUser user = flows.boundUser();
        assertThat(user.api().post("/api/ws/ticket", null).status()).isEqualTo(401);

        String proof = flows.proof(user.api(), user.deviceId(), user.key());
        Response ticket = flows.withProof(user.api(), proof, api -> api.post("/api/ws/ticket", null));
        assertThat(ticket.status()).as(ticket.body().toString()).isEqualTo(200);
        String value = ticket.text("/ticket");

        assertThat(tickets.consume(value)).hasValueSatisfying(t -> assertThat(t.deviceId()).isEqualTo(user.deviceId()));
        assertThat(tickets.consume(value)).isEmpty();
        assertThat(tickets.consume("made-up")).isEmpty();
    }
}
