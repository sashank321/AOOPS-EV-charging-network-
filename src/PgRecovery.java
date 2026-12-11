import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

public class PgRecovery {
    public record Interruption(ChargingReceipt receipt, long remainingWh) {}

    private record RecoveryCase(String chargerId, String type, long remainingWh,
                                OffsetDateTime departure, Long backupReservationId) {}

    private record Port(String id, int powerW, long ratePaisePerKwh) {}

    private final PgDatabase database;
    private final PgBilling billing;
    private final Clock clock;

    public PgRecovery(PgDatabase database, Clock clock) {
        this.database = database;
        this.billing = new PgBilling(database);
        this.clock = clock;
    }

    public Optional<Interruption> interrupt(long sessionId, String driverId, Tariff legacyTariff)
            throws SQLException {
        return database.inTransaction(connection -> {
            long remainingWh;
            String sql = """
                    SELECT s.finished_at, s.interrupted, s.energy_wh, r.target_wh
                    FROM charging_sessions s JOIN reservations r ON r.id = s.reservation_id
                    WHERE s.id = ? AND r.driver_id = ?
                    FOR UPDATE OF s
                    """;
            try (var statement = connection.prepareStatement(sql)) {
                statement.setLong(1, sessionId);
                statement.setString(2, driverId);
                try (var rows = statement.executeQuery()) {
                    if (!rows.next() || (rows.getObject("finished_at") != null && !rows.getBoolean("interrupted"))) {
                        return Optional.empty();
                    }
                    Long targetWh = rows.getObject("target_wh", Long.class);
                    remainingWh = targetWh == null ? 0 : Math.max(0, targetWh - rows.getLong("energy_wh"));
                }
            }
            try (var finish = connection.prepareStatement("""
                    UPDATE charging_sessions SET finished_at = clock_timestamp(), interrupted = true
                    WHERE id = ? AND finished_at IS NULL
                    """)) {
                finish.setLong(1, sessionId);
                finish.executeUpdate();
            }
            var receipt = billing.getOrCreateReceipt(connection, sessionId, driverId, legacyTariff).orElseThrow();
            if (remainingWh > 0) {
                try (var addCase = connection.prepareStatement("""
                        INSERT INTO recovery_cases (source_session_id, remaining_wh) VALUES (?, ?)
                        ON CONFLICT (source_session_id) DO NOTHING
                        """)) {
                    addCase.setLong(1, sessionId);
                    addCase.setLong(2, remainingWh);
                    addCase.executeUpdate();
                }
            }
            return Optional.of(new Interruption(receipt, remainingWh));
        });
    }

    public List<BackupOffer> findOffers(long sessionId, String driverId, Duration travelTime,
                                        Comparator<BackupOffer> ranking) throws SQLException {
        if (travelTime.isNegative()) {
            throw new IllegalArgumentException("Travel time cannot be negative.");
        }
        try (var connection = database.open()) {
            var recovery = findCase(connection, sessionId, driverId, false);
            var earliest = now().plus(travelTime);
            if (recovery == null || recovery.backupReservationId() != null
                    || !earliest.isBefore(recovery.departure())) {
                return List.of();
            }
            var offers = new ArrayList<BackupOffer>();
            for (var port : findCompatiblePorts(connection, recovery)) {
                var needed = chargingTime(recovery.remainingWh(), port.powerW());
                if (needed.compareTo(Duration.between(earliest, recovery.departure())) > 0) {
                    continue;
                }
                var start = earliestAvailable(connection, port.id(), earliest, recovery.departure(), needed);
                var finish = start.plus(needed);
                if (!finish.isAfter(recovery.departure())) {
                    long price = new FlatTariff(port.ratePaisePerKwh()).calculatePaise(recovery.remainingWh());
                    offers.add(new BackupOffer(port.id(), new TimeSlot(start, finish),
                            port.ratePaisePerKwh(), price));
                }
            }
            offers.sort(ranking);
            return List.copyOf(offers);
        }
    }

    public OptionalLong confirm(long sessionId, String driverId, BackupOffer choice) throws SQLException {
        try {
            return database.inTransaction(connection -> {
                var recovery = findCase(connection, sessionId, driverId, true);
                if (recovery == null) {
                    return OptionalLong.empty();
                }
                if (recovery.backupReservationId() != null) {
                    return OptionalLong.of(recovery.backupReservationId());
                }
                var port = lockCompatiblePort(connection, recovery, choice.chargerId());
                var slot = choice.slot();
                if (port == null || choice.ratePaisePerKwh() != port.ratePaisePerKwh()
                        || slot.start().isBefore(now()) || slot.end().isAfter(recovery.departure())
                        || Duration.between(slot.start(), slot.end()).compareTo(
                                chargingTime(recovery.remainingWh(), port.powerW())) < 0) {
                    return OptionalLong.empty();
                }
                long booking = PgReservations.insert(connection, port.id(), driverId, slot,
                        null, port.ratePaisePerKwh());
                try (var link = connection.prepareStatement("""
                        UPDATE recovery_cases SET backup_reservation_id = ? WHERE source_session_id = ?
                        """)) {
                    link.setLong(1, booking);
                    link.setLong(2, sessionId);
                    link.executeUpdate();
                }
                return OptionalLong.of(booking);
            });
        } catch (SQLException failure) {
            if (PgReservations.isOverlap(failure)) {
                return OptionalLong.empty();
            }
            throw failure;
        }
    }

    private static RecoveryCase findCase(Connection connection, long sessionId, String driverId,
                                         boolean lock) throws SQLException {
        String sql = """
                SELECT c.id, c.charger_type, k.remaining_wh, r.departure_at, k.backup_reservation_id
                FROM recovery_cases k
                JOIN charging_sessions s ON s.id = k.source_session_id
                JOIN reservations r ON r.id = s.reservation_id
                JOIN chargers c ON c.id = r.charger_id
                WHERE s.id = ? AND r.driver_id = ?
                """;
        try (var statement = connection.prepareStatement(sql + (lock ? "FOR UPDATE OF k" : ""))) {
            statement.setLong(1, sessionId);
            statement.setString(2, driverId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return new RecoveryCase(rows.getString(1), rows.getString(2), rows.getLong(3),
                        rows.getObject(4, OffsetDateTime.class), rows.getObject(5, Long.class));
            }
        }
    }

    private static final String COMPATIBLE_PORTS = """
            SELECT id, effective_power_w, rate_paise_per_kwh FROM chargers
            WHERE charger_type = ? AND id <> ? AND online
              AND effective_power_w IS NOT NULL AND rate_paise_per_kwh IS NOT NULL
            """;

    private static List<Port> findCompatiblePorts(Connection connection, RecoveryCase recovery)
            throws SQLException {
        var ports = new ArrayList<Port>();
        try (var statement = connection.prepareStatement(COMPATIBLE_PORTS)) {
            statement.setString(1, recovery.type());
            statement.setString(2, recovery.chargerId());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    ports.add(new Port(rows.getString(1), rows.getInt(2), rows.getLong(3)));
                }
            }
        }
        return ports;
    }

    private static Port lockCompatiblePort(Connection connection, RecoveryCase recovery, String chargerId)
            throws SQLException {
        try (var statement = connection.prepareStatement(COMPATIBLE_PORTS + "AND id = ? FOR UPDATE")) {
            statement.setString(1, recovery.type());
            statement.setString(2, recovery.chargerId());
            statement.setString(3, chargerId);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? new Port(rows.getString(1), rows.getInt(2), rows.getLong(3)) : null;
            }
        }
    }

    private static OffsetDateTime earliestAvailable(Connection connection, String chargerId,
                                                     OffsetDateTime start, OffsetDateTime deadline,
                                                     Duration needed) throws SQLException {
        String sql = """
                SELECT starts_at, ends_at FROM reservations
                WHERE charger_id = ? AND cancelled_at IS NULL
                  AND starts_at < ? AND ends_at > ?
                ORDER BY starts_at
                """;
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, chargerId);
            statement.setObject(2, deadline);
            statement.setObject(3, start);
            try (var rows = statement.executeQuery()) {
                while (rows.next() && start.plus(needed)
                        .isAfter(rows.getObject("starts_at", OffsetDateTime.class))) {
                    var bookedUntil = rows.getObject("ends_at", OffsetDateTime.class);
                    if (bookedUntil.isAfter(start)) {
                        start = bookedUntil;
                    }
                }
            }
        }
        return start;
    }

    private static Duration chargingTime(long energyWh, int powerW) {
        var seconds = BigDecimal.valueOf(energyWh).multiply(BigDecimal.valueOf(3_600))
                .divide(BigDecimal.valueOf(powerW), 0, RoundingMode.CEILING);
        return Duration.ofSeconds(seconds.longValueExact());
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
