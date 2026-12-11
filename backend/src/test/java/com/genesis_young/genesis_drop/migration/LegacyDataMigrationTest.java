package com.genesis_young.genesis_drop.migration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Legacy upgrade path on H2 (MySQL mode), the database used by local development. */
@SpringBootTest(properties = "spring.datasource.url="
        + "jdbc:h2:mem:legacy-migration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@Import(LegacyDataScenario.LegacySeed.class)
class LegacyDataMigrationTest extends LegacyDataScenario {

    @Test
    void flywayBaselinesAndMigrates() throws Exception {
        flywayBaselinedTheLegacySchemaAndAppliedEveryMigration();
    }

    @Test
    void existingDataKeepsWorking() {
        oldPasskeysPasswordsAndHistoryStillWork();
    }
}
