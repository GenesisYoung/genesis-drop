package com.genesis_young.genesis_drop.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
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
import com.genesis_young.genesis_drop.user.repository.PairingRequestRepository;

/** "Approve from another signed-in device": create, approve, claim, expiry, single use, rate limits. */
@SpringBootTest
@AutoConfigureMockMvc
class PairingTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    PairingRequestRepository pairingRequests;

    Flows flows;

    @BeforeEach
    void setUp() {
        flows = new Flows(mvc);
    }

    record Pending(ApiClient api, SoftDeviceKey key, Response created) {
        String code() {
            return created.text("/code");
        }

        Map<String, Object> claimBody() {
            String id = created.text("/pairingId");
            String poll = created.text("/pollToken");
            return Map.of("pairingId", id, "pollToken", poll,
                    "signature", key.sign("genesis-drop/pairing-claim/v1\n" + id + "\n" + poll));
        }
    }

    private Pending request(String username) {
        ApiClient api = flows.passwordLogin(username);
        SoftDeviceKey key = new SoftDeviceKey();
        Response created = api.post("/api/devices/pairing", Map.of("device", key.request("New browser")));
        assertThat(created.status()).as(created.body().toString()).isEqualTo(201);
        return new Pending(api, key, created);
    }

    private Response approveWithPasskey(BoundUser approver, String code) {
        Response lookup = approver.api().post("/api/devices/pairing/lookup", Map.of("code", code));
        assertThat(lookup.status()).as(lookup.body().toString()).isEqualTo(200);
        assertThat(lookup.text("/approvalMethod")).isEqualTo("passkey");
        assertThat(lookup.text("/assertion/publicKey/userVerification")).isEqualTo("required");
        Map<String, Object> body = new HashMap<>();
        body.put("code", code);
        body.put("credential", approver.authenticator().assertion(
                lookup.text("/assertion/challenge"), ApiClient.ORIGIN, ApiClient.RP_ID));
        return approver.api().post("/api/devices/pairing/approve", body);
    }

    @Test
    void createApproveClaim() {
        BoundUser approver = flows.boundUser();
        Pending pending = request(approver.username());
        assertThat(pending.code()).matches("[0-9A-Z]{4}-[0-9A-Z]{4}");
        assertThat(pending.created().text("/approveUrl")).isEqualTo(ApiClient.ORIGIN + "/approve?c=" + pending.code());

        Response waiting = pending.api().post("/api/devices/pairing/claim", pending.claimBody());
        assertThat(waiting.status()).isEqualTo(202);

        // Codes are entered case- and separator-insensitively.
        Response approved = approveWithPasskey(approver, pending.code().toLowerCase().replace("-", " "));
        assertThat(approved.status()).as(approved.body().toString()).isEqualTo(200);
        assertThat(approved.text("/device/boundVia")).isEqualTo("approval");

        Response claimed = pending.api().post("/api/devices/pairing/claim", pending.claimBody());
        assertThat(claimed.status()).as(claimed.body().toString()).isEqualTo(200);
        String deviceId = claimed.text("/device/id");
        pending.api().token(claimed.text("/auth/accessToken"));

        // The new browser is a full device: it can prove its key.
        String proof = flows.proof(pending.api(), deviceId, pending.key());
        assertThat(flows.withProof(pending.api(), proof, api -> api.get("/api/transfers/pending")).status())
                .isEqualTo(200);

        // Single use: neither the code nor the claim works again.
        assertThat(approver.api().post("/api/devices/pairing/lookup", Map.of("code", pending.code())).status())
                .isEqualTo(404);
        assertThat(pending.api().post("/api/devices/pairing/claim", pending.claimBody()).status()).isEqualTo(410);
    }

    @Test
    void approvalWithoutUserVerificationIsRefused() {
        BoundUser approver = flows.boundUser();
        approver.authenticator().userVerified(false);
        Pending pending = request(approver.username());
        assertThat(approveWithPasskey(approver, pending.code()).status()).isEqualTo(401);
        assertThat(pending.api().post("/api/devices/pairing/claim", pending.claimBody()).status()).isEqualTo(202);
    }

    @Test
    void claimNeedsTheRequestingBrowsersKey() {
        BoundUser approver = flows.boundUser();
        Pending pending = request(approver.username());
        assertThat(approveWithPasskey(approver, pending.code()).status()).isEqualTo(200);

        Map<String, Object> forged = new HashMap<>(pending.claimBody());
        forged.put("signature", new SoftDeviceKey().sign("anything"));
        assertThat(pending.api().post("/api/devices/pairing/claim", forged).status()).isEqualTo(401);

        Map<String, Object> wrongPoll = new HashMap<>(pending.claimBody());
        wrongPoll.put("pollToken", "not-the-token");
        assertThat(pending.api().post("/api/devices/pairing/claim", wrongPoll).status()).isEqualTo(404);
    }

    @Test
    void expiredRequestsCannotBeApprovedOrClaimed() {
        BoundUser approver = flows.boundUser();
        Pending pending = request(approver.username());
        var stored = pairingRequests.findById(pending.created().text("/pairingId")).orElseThrow();
        stored.setExpiresAt(Instant.now().minusSeconds(1));
        pairingRequests.save(stored);

        assertThat(approver.api().post("/api/devices/pairing/lookup", Map.of("code", pending.code())).status())
                .isEqualTo(404);
        Response claim = pending.api().post("/api/devices/pairing/claim", pending.claimBody());
        assertThat(claim.status()).isEqualTo(410);
        assertThat(claim.text("/status")).isEqualTo("expired");
    }

    @Test
    void anotherAccountCannotApproveMyRequest() {
        BoundUser owner = flows.boundUser();
        BoundUser stranger = flows.boundUser();
        Pending pending = request(owner.username());
        assertThat(stranger.api().post("/api/devices/pairing/lookup", Map.of("code", pending.code())).status())
                .isEqualTo(404);
    }

    @Test
    void onlyBoundDevicesCanApproveAndDenyWorks() {
        BoundUser owner = flows.boundUser();
        Pending pending = request(owner.username());
        // A password-only session of the same account is not enough.
        ApiClient passwordOnly = flows.passwordLogin(owner.username());
        assertThat(passwordOnly.post("/api/devices/pairing/lookup", Map.of("code", pending.code())).status())
                .isEqualTo(403);

        assertThat(owner.api().post("/api/devices/pairing/deny", Map.of("code", pending.code())).status())
                .isEqualTo(204);
        Response claim = pending.api().post("/api/devices/pairing/claim", pending.claimBody());
        assertThat(claim.status()).isEqualTo(410);
        assertThat(claim.text("/status")).isEqualTo("denied");
    }

    @Test
    void anonymousRequestsAreRefusedByDefault() {
        Response res = flows.client().post("/api/devices/pairing", Map.of("device", new SoftDeviceKey().request("x")));
        assertThat(res.status()).isEqualTo(401);
    }

    @Test
    void codeGuessingIsRateLimited() {
        BoundUser approver = flows.boundUser();
        int limited = 0;
        for (int i = 0; i < 15; i++) {
            int status = approver.api().post("/api/devices/pairing/lookup", Map.of("code", "AAAA-AAA" + (i % 10)))
                    .status();
            assertThat(status).isIn(404, 429);
            if (status == 429) {
                limited++;
            }
        }
        assertThat(limited).isGreaterThan(0);
    }
}
