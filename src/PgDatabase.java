import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class PgDatabase {
    @FunctionalInterface
    interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(
                requireEnvironment("AOOP_DB_URL"),
                requireEnvironment("AOOP_DB_USER"),
                requireEnvironment("AOOP_DB_PASSWORD"));
    }

    <T> T inTransaction(SqlWork<T> work) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }

    private static String requireEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Set " + name + " before using PostgreSQL.");
        }
        return value;
    }
}
