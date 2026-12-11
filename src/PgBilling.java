import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

public class PgBilling {
    private record CompletedSession(SessionSummary summary, Long existingAmount, Long bookedRate) {}

    private final PgDatabase database;

    public PgBilling(PgDatabase database) {
        this.database = database;
    }

    public Optional<ChargingReceipt> getOrCreateReceipt(long sessionId, String driverId, Tariff tariff)
            throws SQLException {
        return database.inTransaction(connection -> getOrCreateReceipt(connection, sessionId, driverId, tariff));
    }

    Optional<ChargingReceipt> getOrCreateReceipt(Connection connection, long sessionId, String driverId,
                                                Tariff fallback) throws SQLException {
        var completed = findCompleted(connection, sessionId, driverId);
        if (completed.isEmpty()) {
            return Optional.empty();
        }
        var session = completed.get();
        if (session.existingAmount() != null) {
            return Optional.of(new ChargingReceipt(session.summary(), session.existingAmount()));
        }

        Tariff tariff = session.bookedRate() == null ? fallback : new FlatTariff(session.bookedRate());
        var proposed = ChargingReceipt.fromSession(session.summary(), tariff);
        String sql = """
                INSERT INTO charging_receipts (session_id, amount_paise) VALUES (?, ?)
                ON CONFLICT (session_id) DO NOTHING
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sessionId);
            statement.setLong(2, proposed.amountPaise());
            if (statement.executeUpdate() == 1) {
                return Optional.of(proposed);
            }
        }

        // A concurrent caller saved a receipt first. Return what was actually stored.
        var persisted = findCompleted(connection, sessionId, driverId).orElseThrow();
        return Optional.of(new ChargingReceipt(persisted.summary(), persisted.existingAmount()));
    }

    private Optional<CompletedSession> findCompleted(Connection connection, long sessionId, String driverId)
            throws SQLException {
        String sql = """
                SELECT s.charger_id, r.driver_id, s.energy_wh, b.amount_paise, r.booked_rate_paise
                FROM charging_sessions s JOIN reservations r ON r.id = s.reservation_id
                LEFT JOIN charging_receipts b ON b.session_id = s.id
                WHERE s.id = ? AND r.driver_id = ? AND s.finished_at IS NOT NULL
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, sessionId);
            statement.setString(2, driverId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                var summary = new SessionSummary(rows.getString("charger_id"),
                        rows.getString("driver_id"), rows.getLong("energy_wh"));
                return Optional.of(new CompletedSession(summary, rows.getObject("amount_paise", Long.class),
                        rows.getObject("booked_rate_paise", Long.class)));
            }
        }
    }
}
