import java.sql.Connection;
import java.sql.SQLException;
import java.util.OptionalLong;

public class PgReservations {
    private final PgDatabase database;

    public PgReservations(PgDatabase database) {
        this.database = database;
    }

    public OptionalLong reserve(String chargerId, String driverId, TimeSlot slot) throws SQLException {
        String sql = """
                INSERT INTO reservations (charger_id, driver_id, starts_at, ends_at)
                VALUES (?, ?, ?, ?)
                RETURNING id
                """;
        try {
            return database.inTransaction(connection -> {
                try (var lock = connection.prepareStatement(
                        "SELECT id FROM chargers WHERE id = ? AND online FOR UPDATE")) {
                    lock.setString(1, chargerId);
                    try (var rows = lock.executeQuery()) {
                        if (!rows.next()) {
                            return OptionalLong.empty();
                        }
                    }
                }
                try (var statement = connection.prepareStatement(sql)) {
                    statement.setString(1, chargerId);
                    statement.setString(2, driverId);
                    statement.setObject(3, slot.start());
                    statement.setObject(4, slot.end());
                    try (var rows = statement.executeQuery()) {
                        rows.next();
                        return OptionalLong.of(rows.getLong(1));
                    }
                }
            });
        } catch (SQLException failure) {
            if ("23P01".equals(failure.getSQLState())) {
                return OptionalLong.empty();
            }
            throw failure;
        }
    }

    public boolean cancel(long reservationId, String driverId) throws SQLException {
        return database.inTransaction(connection -> {
            if (!lockForDriver(connection, reservationId, driverId)) {
                return false;
            }
            String sql = """
                    UPDATE reservations SET cancelled_at = clock_timestamp()
                    WHERE id = ? AND NOT EXISTS (
                        SELECT 1 FROM charging_sessions WHERE reservation_id = ?
                    )
                    """;
            try (var statement = connection.prepareStatement(sql)) {
                statement.setLong(1, reservationId);
                statement.setLong(2, reservationId);
                return statement.executeUpdate() == 1;
            }
        });
    }

    // Start and cancel lock the same row before deciding, so their changes cannot cross.
    static boolean lockForDriver(Connection connection, long reservationId, String driverId)
            throws SQLException {
        String sql = """
                SELECT id FROM reservations
                WHERE id = ? AND driver_id = ? AND cancelled_at IS NULL
                FOR UPDATE
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, reservationId);
            statement.setString(2, driverId);
            try (var rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }
}
