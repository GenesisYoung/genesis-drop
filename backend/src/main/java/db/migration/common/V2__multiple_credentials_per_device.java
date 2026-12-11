package db.migration.common;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Drops the 1:1 coupling between passkeys and devices.
 *
 * <ul>
 * <li>Drops the UNIQUE constraint on {@code passkey_credential_tb.device_id}. Hibernate
 * named it with a hash ({@code UKhxdvbytxty7mgdeu2cy14gpk}); the name is looked up in
 * the database catalog instead of being hard-coded, so a differently named
 * constraint is handled too.</li>
 * <li>Makes {@code device_id} nullable (a passkey may exist without a device).</li>
 * <li>MySQL only: widens {@code attested_credential_data} from TINYBLOB (255 bytes,
 * what Hibernate generated for {@code @Lob byte[]}) to BLOB. RS256 keys (Windows Hello)
 * and long credential ids do not fit in 255 bytes.</li>
 * </ul>
 *
 * Written in Java because the constraint name differs per database and must be
 * discovered; works on MySQL 8.x and H2 (MODE=MySQL). No data is changed.
 */
public class V2__multiple_credentials_per_device extends BaseJavaMigration {

    private static final String TABLE = "passkey_credential_tb";
    private static final String COLUMN = "device_id";

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        String product = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        if (product.contains("mysql") || product.contains("mariadb")) {
            migrateMysql(connection);
        } else if (product.contains("h2")) {
            migrateH2(connection);
        } else {
            throw new IllegalStateException("Unsupported database for V2: " + product);
        }
    }

    private void migrateMysql(Connection connection) throws SQLException {
        for (String index : mysqlUniqueIndexesOnDeviceId(connection)) {
            execute(connection, "ALTER TABLE `" + TABLE + "` DROP INDEX `" + index.replace("`", "``") + "`");
        }
        execute(connection, "ALTER TABLE `" + TABLE + "` MODIFY `device_id` varchar(255) NULL");
        execute(connection, "ALTER TABLE `" + TABLE + "` MODIFY `attested_credential_data` blob NOT NULL");
    }

    /** Unique indexes whose only column is device_id. */
    private List<String> mysqlUniqueIndexesOnDeviceId(Connection connection) throws SQLException {
        String sql = """
                SELECT INDEX_NAME
                FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND NON_UNIQUE = 0
                GROUP BY INDEX_NAME
                HAVING COUNT(*) = 1 AND MAX(COLUMN_NAME) = ?
                """;
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, TABLE);
            ps.setString(2, COLUMN);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (!"PRIMARY".equalsIgnoreCase(rs.getString(1))) {
                        names.add(rs.getString(1));
                    }
                }
            }
        }
        return names;
    }

    private void migrateH2(Connection connection) throws SQLException {
        String sql = """
                SELECT tc.CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
                  ON kcu.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND kcu.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
                WHERE LOWER(tc.TABLE_NAME) = ? AND tc.CONSTRAINT_TYPE = 'UNIQUE'
                  AND tc.TABLE_SCHEMA = SCHEMA()
                GROUP BY tc.CONSTRAINT_NAME
                HAVING COUNT(*) = 1 AND LOWER(MAX(kcu.COLUMN_NAME)) = ?
                """;
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, TABLE);
            ps.setString(2, COLUMN);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    names.add(rs.getString(1));
                }
            }
        }
        for (String name : names) {
            execute(connection, "ALTER TABLE " + TABLE + " DROP CONSTRAINT \"" + name.replace("\"", "\"\"") + "\"");
        }
        execute(connection, "ALTER TABLE " + TABLE + " ALTER COLUMN " + COLUMN + " SET NULL");
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** Exposed for the migration test: does the device_id column still have a unique index? */
    public static boolean hasUniqueOnDeviceId(Connection connection) throws SQLException {
        DatabaseMetaData meta = connection.getMetaData();
        for (String table : new String[] { TABLE, TABLE.toUpperCase(Locale.ROOT) }) {
            try (ResultSet rs = meta.getIndexInfo(connection.getCatalog(), null, table, true, false)) {
                while (rs.next()) {
                    String column = rs.getString("COLUMN_NAME");
                    if (column != null && column.equalsIgnoreCase(COLUMN)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
