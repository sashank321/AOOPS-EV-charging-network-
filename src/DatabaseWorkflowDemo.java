import java.math.BigDecimal;
import java.time.OffsetDateTime;

public class DatabaseWorkflowDemo {
    public static void main(String[] args) throws Exception {
        String chargerId = args.length > 0 ? args[0] : "DC-01";
        String driverId = "Demo driver";
        var database = new PgDatabase();
        var reservations = new PgReservations(database);
        var sessions = new PgSessions(database);
        var billing = new PgBilling(database);

        var now = OffsetDateTime.now();
        var slot = new TimeSlot(now.minusSeconds(1), now.plusMinutes(1));
        long booking = reservations.reserve(chargerId, driverId, slot).orElseThrow(
                () -> new IllegalStateException("The demo charger is unavailable. Try again after its slot ends."));
        long session = sessions.start(booking, driverId).orElseThrow(
                () -> new IllegalStateException("Could not start the booked session."));
        if (!sessions.recordEnergy(session, driverId, 5_000)
                || !sessions.recordEnergy(session, driverId, 12_000)) {
            throw new IllegalStateException("The demo meter readings were rejected.");
        }
        var summary = sessions.finish(session, driverId).orElseThrow();
        var receipt = billing.getOrCreateReceipt(session, driverId, new FlatTariff(1_800)).orElseThrow();
        System.out.println("Reservation " + booking + " | Session " + session + " | " + summary.chargerId());
        System.out.println("Verified energy: " + summary.energyWh() + " Wh");
        System.out.println("Stored energy charge: Rs "
                + BigDecimal.valueOf(receipt.amountPaise(), 2).toPlainString());
    }
}
