import java.sql.SQLException;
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
}
