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

@SpringBootTest
@AutoConfigureMockMvc
class RecoveryCodesTest {

    @Autowired
    MockMvc mvc;

    Flows flows;

    @BeforeEach
    void setUp() {
        flows = new Flows(mvc);
    }

    @Test
    void generateRedeemOnceAndRegenerate() {
        BoundUser user = flows.boundUser();
        Response generated = user.api().post("/api/security/recovery-codes", null);
        assertThat(generated.status()).isEqualTo(200);
        assertThat(generated.at("/codes").size()).isEqualTo(10);
        String code = generated.at("/codes").get(0).asString();
        assertThat(code).matches("[0-9A-Z]{5}-[0-9A-Z]{5}");
        assertThat(user.api().get("/api/security/recovery-codes").at("/remaining").asLong()).isEqualTo(10);

        // Lost every device: password + recovery code binds a new one.
        ApiClient lost = flows.passwordLogin(user.username());
        SoftDeviceKey key = new SoftDeviceKey();
        Response redeemed = lost.post("/api/security/recovery-codes/redeem",
                Map.of("code", code.toLowerCase(), "device", key.request("Rescue browser")));
        assertThat(redeemed.status()).as(redeemed.body().toString()).isEqualTo(200);
        assertThat(redeemed.text("/device/boundVia")).isEqualTo("recovery");
        lost.token(redeemed.text("/auth/accessToken"));
        assertThat(lost.get("/api/security/recovery-codes").at("/remaining").asLong()).isEqualTo(9);

        // The same code is used up.
        ApiClient again = flows.passwordLogin(user.username());
        assertThat(again.post("/api/security/recovery-codes/redeem",
                Map.of("code", code, "device", new SoftDeviceKey().request("x"))).status()).isEqualTo(401);

        // Regenerating invalidates the old set.
        String unused = generated.at("/codes").get(1).asString();
        assertThat(lost.post("/api/security/recovery-codes", null).status()).isEqualTo(200);
        assertThat(again.post("/api/security/recovery-codes/redeem",
                Map.of("code", unused, "device", new SoftDeviceKey().request("x"))).status()).isEqualTo(401);
    }

    @Test
    void passwordOnlySessionCannotGenerateCodes() {
        BoundUser user = flows.boundUser();
        ApiClient passwordOnly = flows.passwordLogin(user.username());
        assertThat(passwordOnly.post("/api/security/recovery-codes", null).status()).isEqualTo(403);
    }

    @Test
    void auditLogRecordsSecurityEvents() {
        BoundUser user = flows.boundUser();
        user.api().post("/api/security/recovery-codes", null);
        Response events = user.api().get("/api/security/events");
        assertThat(events.status()).isEqualTo(200);
        assertThat(events.body().toString()).contains("CREDENTIAL_ADDED", "DEVICE_BOUND", "RECOVERY_CODES_GENERATED");
    }
}
