package com.genesis_young.genesis_drop.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.test.web.servlet.MockMvc;

import com.genesis_young.genesis_drop.testsupport.ApiClient.Response;

/** End-to-end flows over the HTTP API, mirroring what the SPA does. */
public final class Flows {
    public static final String PASSWORD = "password123";

    private final MockMvc mvc;

    public Flows(MockMvc mvc) {
        this.mvc = mvc;
    }

    public ApiClient client() {
        return new ApiClient(mvc);
    }

    public static String newUsername() {
        return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    /** Creates an account; the returned client holds the password-session token. */
    public ApiClient signUp(String username) {
        ApiClient api = client();
        Response res = api.post("/api/auth/register", Map.of("username", username, "password", PASSWORD));
        assertThat(res.status()).as(res.body().toString()).isEqualTo(201);
        return api.token(res.text("/accessToken"));
    }

    public ApiClient passwordLogin(String username) {
        ApiClient api = client();
        Response res = api.post("/api/auth/login", Map.of("username", username, "password", PASSWORD));
        assertThat(res.status()).as(res.body().toString()).isEqualTo(200);
        return api.token(res.text("/accessToken"));
    }

    /** Registers a passkey; binds this "browser" as a device when {@code deviceKey} is given. */
    public Response registerPasskey(ApiClient api, SoftAuthenticator authenticator, SoftDeviceKey deviceKey,
            String label) {
        Response options = api.post("/api/webauthn/register/options", null);
        if (options.status() != 200) {
            return options;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("credential", authenticator.register(options.text("/challenge"), ApiClient.ORIGIN, ApiClient.RP_ID));
        body.put("label", label);
        if (deviceKey != null) {
            body.put("device", deviceKey.request(label + " browser"));
        }
        Response res = api.post("/api/webauthn/register", body);
        if (res.status() == 200) {
            api.token(res.text("/auth/accessToken"));
        }
        return res;
    }

    /** Passkey sign-in from the login page; binds when {@code deviceKey} is given. */
    public Response passkeyLogin(ApiClient api, String username, SoftAuthenticator authenticator,
            SoftDeviceKey deviceKey, String legacyDeviceId) {
        Response options = api.post("/api/webauthn/login/options", username == null ? Map.of() : Map.of("username", username));
        if (options.status() != 200) {
            return options;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("credential", authenticator.assertion(options.text("/challenge"), ApiClient.ORIGIN, ApiClient.RP_ID));
        if (deviceKey != null) {
            body.put("device", deviceKey.request("login browser"));
        }
        if (legacyDeviceId != null) {
            body.put("legacyDeviceId", legacyDeviceId);
        }
        Response res = api.post("/api/webauthn/login", body);
        if (res.status() == 200) {
            api.token(res.text("/auth/accessToken"));
        }
        return res;
    }

    /** A fresh X-Device-Proof header value for {@code deviceId}, signed with {@code key}. */
    public String proof(ApiClient api, String deviceId, SoftDeviceKey key) {
        Response challenge = api.post("/api/devices/challenge", Map.of("deviceId", deviceId));
        assertThat(challenge.status()).as(challenge.body().toString()).isEqualTo(200);
        String c = challenge.text("/challenge");
        return deviceId + "." + c + "." + key.sign(
                "genesis-drop/device-proof/v1\n" + deviceId + "\n" + c);
    }

    public Response withProof(ApiClient api, String proof, java.util.function.Function<ApiClient, Response> call) {
        api.header("X-Device-Proof", proof);
        try {
            return call.apply(api);
        } finally {
            api.header("X-Device-Proof", null);
        }
    }

    /** A user with one passkey, bound on this "browser". */
    public record BoundUser(String username, ApiClient api, SoftAuthenticator authenticator, SoftDeviceKey key,
            String deviceId) {
    }

    public BoundUser boundUser() {
        String username = newUsername();
        ApiClient api = signUp(username);
        SoftAuthenticator authenticator = new SoftAuthenticator();
        SoftDeviceKey key = new SoftDeviceKey();
        Response res = registerPasskey(api, authenticator, key, "Laptop");
        assertThat(res.status()).as(res.body().toString()).isEqualTo(200);
        return new BoundUser(username, api, authenticator, key, res.text("/device/id"));
    }
}
