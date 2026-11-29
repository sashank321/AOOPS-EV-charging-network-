public class DatabaseDemo {
    public static void main(String[] args) throws Exception {
        PgStationCatalog catalog = new PgStationCatalog(new PgDatabase());
        for (PgStationCatalog.Entry charger : catalog.listChargers()) {
            String status = charger.online() ? "ONLINE" : "OFFLINE";
            System.out.println(charger.stationName() + " | " + charger.chargerId()
                    + " | " + charger.type() + " | " + status);
        }
    }
}
