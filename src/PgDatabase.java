import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class PgDatabase {
    public Connection open() throws SQLException {
        return DriverManager.getConnection(
                requireEnvironment("AOOP_DB_URL"),
                requireEnvironment("AOOP_DB_USER"),
                requireEnvironment("AOOP_DB_PASSWORD"));
    }

    private static String requireEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Set " + name + " before using PostgreSQL.");
        }
        return value;
    }
}
