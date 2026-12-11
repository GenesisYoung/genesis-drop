package com.genesis_young.genesis_drop.migration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The same upgrade path on a real MySQL 8.4 (the production database). Needs an empty
 * database; see deploy/README.md:
 *
 * <pre>./gradlew test -PwithMysql -PmysqlUrl=jdbc:mysql://127.0.0.1:3307/gd_migration_test -PmysqlUser=... -PmysqlPassword=...</pre>
 */
@Tag("mysql")
@EnabledIfSystemProperty(named = "gd.mysql.url", matches = ".+")
@SpringBootTest
@Import(LegacyDataScenario.LegacySeed.class)
class LegacyDataMigrationMysqlTest extends LegacyDataScenario {

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("gd.mysql.url"));
        registry.add("spring.datasource.username", () -> System.getProperty("gd.mysql.user"));
        registry.add("spring.datasource.password", () -> System.getProperty("gd.mysql.password"));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Test
    void flywayBaselinesAndMigrates() throws Exception {
        flywayBaselinedTheLegacySchemaAndAppliedEveryMigration();
    }

    @Test
    void existingDataKeepsWorking() {
        oldPasskeysPasswordsAndHistoryStillWork();
    }
}
