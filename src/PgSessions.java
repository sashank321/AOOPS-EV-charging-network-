import java.sql.SQLException;
import java.util.Optional;
import java.util.OptionalLong;

public class PgSessions {
    private final PgDatabase database;

    public PgSessions(PgDatabase database) {
        this.database = database;
    }

    public OptionalLong start(long reservationId, String driverId) throws SQLException {
        return database.inTransaction(connection -> {
            if (!PgReservations.lockForDriver(connection, reservationId, driverId)) {
                return OptionalLong.empty();
            }
            String sql = """
                    INSERT INTO charging_sessions (reservation_id, charger_id)
                    SELECT r.id, r.charger_id
                    FROM reservations r JOIN chargers c ON c.id = r.charger_id
                    WHERE r.id = ? AND c.online
                      AND r.starts_at <= statement_timestamp()
                      AND r.ends_at > statement_timestamp()
                    ON CONFLICT DO NOTHING
                    RETURNING id
                    """;
            try (var statement = connection.prepareStatement(sql)) {
                statement.setLong(1, reservationId);
                try (var rows = statement.executeQuery()) {
                    return rows.next() ? OptionalLong.of(rows.getLong(1)) : OptionalLong.empty();
                }
            }
        });
    }

    public boolean recordEnergy(long sessionId, String driverId, long cumulativeWh)
            throws SQLException {
        if (cumulativeWh < 0) {
            throw new IllegalArgumentException("Energy cannot be negative.");
        }
        String sql = """
                UPDATE charging_sessions s SET energy_wh = ?
                FROM reservations r
                WHERE s.reservation_id = r.id AND s.id = ? AND r.driver_id = ?
                  AND s.finished_at IS NULL AND s.energy_wh <= ?
                """;
        try (var connection = database.open();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, cumulativeWh);
            statement.setLong(2, sessionId);
            statement.setString(3, driverId);
            statement.setLong(4, cumulativeWh);
            return statement.executeUpdate() == 1;
        }
    }

    public Optional<SessionSummary> finish(long sessionId, String driverId) throws SQLException {
        String sql = """
                UPDATE charging_sessions s SET finished_at = clock_timestamp()
                FROM reservations r
                WHERE s.reservation_id = r.id AND s.id = ? AND r.driver_id = ?
                  AND s.finished_at IS NULL
                RETURNING s.charger_id, r.driver_id, s.energy_wh
                """;
        try (var connection = database.open();
             var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sessionId);
            statement.setString(2, driverId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                return Optional.of(new SessionSummary(rows.getString("charger_id"),
                        rows.getString("driver_id"), rows.getLong("energy_wh")));
            }
        }
    }
}
