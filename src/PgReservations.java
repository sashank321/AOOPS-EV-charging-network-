import java.sql.Connection;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.OptionalLong;

public class PgReservations {
    private final PgDatabase database;

    public PgReservations(PgDatabase database) {
        this.database = database;
    }

    public OptionalLong reserve(String chargerId, String driverId, TimeSlot slot) throws SQLException {
        return reserve(chargerId, driverId, slot, null);
    }

    public OptionalLong reserve(String chargerId, String driverId, TimeSlot slot, ChargeGoal goal)
            throws SQLException {
        try {
            return database.inTransaction(connection -> {
                try (var lock = connection.prepareStatement("""
                        SELECT rate_paise_per_kwh FROM chargers WHERE id = ? AND online FOR UPDATE
                        """)) {
                    lock.setString(1, chargerId);
                    try (var rows = lock.executeQuery()) {
                        if (!rows.next()) {
                            return OptionalLong.empty();
                        }
                        Long rate = rows.getObject(1, Long.class);
                        if (goal != null && rate == null) {
                            return OptionalLong.empty();
                        }
                        return OptionalLong.of(insert(connection, chargerId, driverId, slot, goal,
                                goal == null ? null : rate));
                    }
                }
            });
        } catch (SQLException failure) {
            if (isOverlap(failure)) {
                return OptionalLong.empty();
            }
            throw failure;
        }
    }

    static boolean isOverlap(SQLException failure) {
        return "23P01".equals(failure.getSQLState());
    }

    static long insert(Connection connection, String chargerId, String driverId, TimeSlot slot,
                       ChargeGoal goal, Long rate) throws SQLException {
        if (goal != null && !goal.departure().isAfter(slot.start())) {
            throw new IllegalArgumentException("Departure must be after the slot starts.");
        }
        String sql = """
                INSERT INTO reservations
                    (charger_id, driver_id, starts_at, ends_at, target_wh, departure_at, booked_rate_paise)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, chargerId);
            statement.setString(2, driverId);
            statement.setObject(3, slot.start());
            statement.setObject(4, slot.end());
            statement.setObject(5, goal == null ? null : goal.targetWh(), java.sql.Types.BIGINT);
            OffsetDateTime departure = goal == null ? null : goal.departure();
            statement.setObject(6, departure, java.sql.Types.TIMESTAMP_WITH_TIMEZONE);
            statement.setObject(7, rate, java.sql.Types.BIGINT);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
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
