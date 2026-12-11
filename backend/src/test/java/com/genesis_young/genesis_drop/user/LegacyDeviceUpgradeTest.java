package com.genesis_young.genesis_drop.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.genesis_young.genesis_drop.testsupport.ApiClient.Response;
import com.genesis_young.genesis_drop.testsupport.Flows;
import com.genesis_young.genesis_drop.testsupport.Flows.BoundUser;
import com.genesis_young.genesis_drop.testsupport.SoftDeviceKey;
import com.genesis_young.genesis_drop.user.entity.Device;
import com.genesis_young.genesis_drop.user.repository.DeviceRepository;

/**
 * Devices created before device keys existed ("legacy", no public key) get a key on
 * their next passkey sign-in and keep their id, so transfer history stays attached.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LegacyDeviceUpgradeTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    DeviceRepository devices;

    Flows flows;

    @BeforeEach
    void setUp() {
        flows = new Flows(mvc);
    }

    /** Turns a freshly bound device back into what V3 leaves for existing rows. */
    private void makeLegacy(String deviceId) {
        Device device = devices.findById(deviceId).orElseThrow();
        device.setPublicKey(null);
        device.setKeyAlg(null);
        device.setBoundVia(Device.BOUND_VIA_LEGACY);
        devices.save(device);
    }

    @Test
    void legacyDeviceIsUpgradedInPlaceOnPasskeySignIn() {
        BoundUser user = flows.boundUser();
        makeLegacy(user.deviceId());

        SoftDeviceKey newKey = new SoftDeviceKey();
        Response login = flows.passkeyLogin(flows.client(), user.username(), user.authenticator(), newKey,
                user.deviceId());
        assertThat(login.status()).as(login.body().toString()).isEqualTo(200);
        assertThat(login.text("/device/id")).isEqualTo(user.deviceId());
        assertThat(login.text("/device/boundVia")).isEqualTo("passkey");

        Device upgraded = devices.findById(user.deviceId()).orElseThrow();
        assertThat(upgraded.hasKey()).isTrue();
        assertThat(devices.countByUserIdAndRevokedAtIsNull(upgraded.getUserId())).isEqualTo(1);
    }

    @Test
    void legacyIdOfAnotherCredentialDoesNotHijackTheDevice() {
        BoundUser victim = flows.boundUser();
        makeLegacy(victim.deviceId());
        BoundUser attacker = flows.boundUser();

        Response login = flows.passkeyLogin(flows.client(), attacker.username(), attacker.authenticator(),
                new SoftDeviceKey(), victim.deviceId());
        assertThat(login.status()).isEqualTo(200);
        assertThat(login.text("/device/id")).isNotEqualTo(victim.deviceId());
        assertThat(devices.findById(victim.deviceId()).orElseThrow().hasKey()).isFalse();
    }

    @Test
    void alreadyKeyedDeviceIsNotReKeyed() {
        BoundUser user = flows.boundUser();
        String before = devices.findById(user.deviceId()).orElseThrow().getPublicKey();
        Response login = flows.passkeyLogin(flows.client(), user.username(), user.authenticator(),
                new SoftDeviceKey(), user.deviceId());
        assertThat(login.status()).isEqualTo(200);
        assertThat(login.text("/device/id")).isNotEqualTo(user.deviceId());
        assertThat(devices.findById(user.deviceId()).orElseThrow().getPublicKey()).isEqualTo(before);
    }
}
