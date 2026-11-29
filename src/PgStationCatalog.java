import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class PgStationCatalog {
    public record Entry(String stationName, String chargerId, Charger.Type type, boolean online) {}

    private final PgDatabase database;

    public PgStationCatalog(PgDatabase database) {
        this.database = database;
    }

    public List<Entry> listChargers() throws SQLException {
        String sql = """
                SELECT s.name, c.id, c.charger_type, c.online
                FROM chargers c JOIN stations s ON s.id = c.station_id
                ORDER BY s.id, c.id
                """;
        List<Entry> entries = new ArrayList<>();
        try (var connection = database.open();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                entries.add(new Entry(rows.getString("name"), rows.getString("id"),
                        Charger.Type.valueOf(rows.getString("charger_type")), rows.getBoolean("online")));
            }
        }
        return List.copyOf(entries);
    }
}
