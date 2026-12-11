package com.genesis_young.genesis_drop.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.genesis_young.genesis_drop.testsupport.ApiClient;
import com.genesis_young.genesis_drop.testsupport.ApiClient.Response;
import com.genesis_young.genesis_drop.testsupport.Flows;
import com.genesis_young.genesis_drop.testsupport.SoftAuthenticator;
import com.genesis_young.genesis_drop.testsupport.SoftDeviceKey;

import db.migration.common.V2__multiple_credentials_per_device;

/**
 * The production upgrade path, end to end: a database exactly as the old version left
 * it (tables created by Hibernate, no Flyway history, TINYBLOB credential data, unique
 * device_id), with rows written the way the old code wrote them. Flyway must baseline
 * it at V1 and apply V2+, after which old passkeys, passwords, devices and transfer
 * history keep working without re-registration.
 */
@AutoConfigureMockMvc
abstract class LegacyDataScenario {

    static final String ALICE = "legacy-alice";
    static final String BOB = "legacy-bob";
    static final String ALICE_DEVICE = "9564e90b-5d7e-4cd0-9662-93222dc50773";
    static final String BOB_DEVICE = "30fb6fe0-3ac3-4b3a-be3d-427da1a3875b";

    /** Alice: device-bound passkey at counter 3. Bob: synced passkey, counter always 0. */
    static final SoftAuthenticator ALICE_KEY = new SoftAuthenticator().counter(3);
    static final SoftAuthenticator BOB_KEY = new SoftAuthenticator().synced();

    @TestConfiguration
    static class LegacySeed {
        @Bean
        FlywayMigrationStrategy seedLegacyDatabaseFirst() {
            return flyway -> {
                seed(flyway.getConfiguration().getDataSource());
                flyway.migrate();
            };
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    DataSource dataSource;

    static void seed(DataSource dataSource) {
        try (Connection c = dataSource.getConnection()) {
            String vendor = c.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql")
                    ? "mysql" : "h2";
            try (ResultSet rs = c.getMetaData().getTables(c.getCatalog(), null, "%", new String[] { "TABLE" })) {
                while (rs.next()) {
                    String name = rs.getString("TABLE_NAME").toLowerCase(Locale.ROOT);
                    if (name.equals("user_tb") || name.equals("flyway_schema_history")) {
                        throw new IllegalStateException("The migration test needs an empty database");
                    }
                }
            }
            // What Hibernate ddl-auto=update created in the old version (identical to V1).
            ScriptUtils.executeSqlScript(c, new ClassPathResource("db/migration/" + vendor + "/V1__baseline.sql"));

            String hash = new BCryptPasswordEncoder().encode(Flows.PASSWORD);
            Timestamp now = Timestamp.from(Instant.now());
            exec(c, "INSERT INTO user_tb (id, username, password) VALUES (?, ?, ?)", 1L, ALICE, hash);
            exec(c, "INSERT INTO user_tb (id, username, password) VALUES (?, ?, ?)", 2L, BOB, hash);
            exec(c, "INSERT INTO device_tb (id, is_active, device_name, device_type, last_seen_at, user_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?)", ALICE_DEVICE, false, "legacy-alice laptop", 1, now, 1L);
            exec(c, "INSERT INTO device_tb (id, is_active, device_name, device_type, last_seen_at, user_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?)", BOB_DEVICE, false, "legacy-bob laptop", 1, now, 2L);
            String credentialSql = "INSERT INTO passkey_credential_tb "
                    + "(credential_id, attested_credential_data, created_at, device_id, signature_count, user_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
            exec(c, credentialSql, ALICE_KEY.credentialIdB64(), ALICE_KEY.attestedCredentialData(), now,
                    ALICE_DEVICE, 3L, 1L);
            exec(c, credentialSql, BOB_KEY.credentialIdB64(), BOB_KEY.attestedCredentialData(), now,
                    BOB_DEVICE, 0L, 2L);
            exec(c, "INSERT INTO transfer_record_tb (delivery_mode, file_name, file_size, source_device_id, "
                    + "start_time, end_time, target_device_id, transfer_status, user_id) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    "realtime", "old-report.pdf", 1234L, ALICE_DEVICE, now, now, ALICE_DEVICE, "COMPLETED", 1L);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not seed the legacy database", ex);
        }
    }

    private static void exec(Connection c, String sql, Object... args) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            ps.executeUpdate();
        }
    }

    // ---- assertions shared by the H2 and MySQL variants ------------------------------

    void flywayBaselinedTheLegacySchemaAndAppliedEveryMigration() throws Exception {
        List<String> versions = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                ResultSet rs = c.createStatement().executeQuery(
                        "SELECT version, type, success FROM flyway_schema_history WHERE version IS NOT NULL "
                                + "ORDER BY installed_rank")) {
            while (rs.next()) {
                assertThat(rs.getBoolean("success")).isTrue();
                versions.add(rs.getString("version") + ":" + rs.getString("type"));
            }
            assertThat(V2__multiple_credentials_per_device.hasUniqueOnDeviceId(c)).isFalse();
        }
        assertThat(versions.get(0)).isEqualTo("1:BASELINE");
        assertThat(versions).contains("2:JDBC", "3:SQL");
    }

    void oldPasskeysPasswordsAndHistoryStillWork() {
        Flows flows = new Flows(mvc);

        // Bob's synced passkey (counter 0) signs in, twice, and binds a new keyed device.
        for (int i = 0; i < 2; i++) {
            Response bob = flows.passkeyLogin(flows.client(), BOB, BOB_KEY, new SoftDeviceKey(), null);
            assertThat(bob.status()).as(bob.body().toString()).isEqualTo(200);
        }

        // Alice's device-bound passkey (counter 3 -> 4) upgrades her existing device in place.
        ApiClient alice = flows.client();
        SoftDeviceKey aliceKey = new SoftDeviceKey();
        Response login = flows.passkeyLogin(alice, ALICE, ALICE_KEY, aliceKey, ALICE_DEVICE);
        assertThat(login.status()).as(login.body().toString()).isEqualTo(200);
        assertThat(login.text("/device/id")).isEqualTo(ALICE_DEVICE);
        assertThat(login.text("/device/boundVia")).isEqualTo("passkey");

        // Her transfer history still points at the same device.
        Response history = alice.get("/api/transfers/history");
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.body().toString()).contains("old-report.pdf", ALICE_DEVICE);

        // A second passkey on the same device (blocked by the old unique constraint).
        Response second = flows.registerPasskey(alice, new SoftAuthenticator(), null, "Second passkey");
        assertThat(second.status()).as(second.body().toString()).isEqualTo(200);
        Response credentials = alice.get("/api/webauthn/credentials");
        assertThat(credentials.body().size()).isEqualTo(2);
        for (var credential : credentials.body()) {
            assertThat(credential.get("deviceId").asString()).isEqualTo(ALICE_DEVICE);
        }

        // An RS256-sized credential no longer overflows TINYBLOB.
        assertThat(credentials.body().toString()).contains(ALICE_KEY.credentialIdB64());

        // Password sign-in is unchanged.
        assertThat(flows.client().post("/api/auth/login", Map.of("username", ALICE, "password", Flows.PASSWORD))
                .status()).isEqualTo(200);

        // Counter rollback is still detected for the migrated credential.
        Response replay = flows.client().post("/api/webauthn/login/options", Map.of("username", ALICE));
        Response rollback = flows.client().post("/api/webauthn/login", Map.of("credential",
                ALICE_KEY.assertionWithCounter(replay.text("/challenge"), ApiClient.ORIGIN, ApiClient.RP_ID, 2)));
        assertThat(rollback.status()).isEqualTo(401);
    }
}
