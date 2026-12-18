import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class RecoveryDemo {
    public static void main(String[] args) throws Exception {
        var database = new PgDatabase();
        var reservations = new PgReservations(database);
        var sessions = new PgSessions(database);
        var recovery = new PgRecovery(database, Clock.systemUTC());
        // Deliberately different to exercise the rate stored at booking time.
        var legacyTariff = new FlatTariff(2_000);
        String driver = "Recovery demo " + UUID.randomUUID();
        var now = OffsetDateTime.now();
        var initialSlot = new TimeSlot(now.minusSeconds(1), now.plusSeconds(20));
        var goal = new ChargeGoal(12_000, now.plusHours(3));
        long original = reservations.reserve("DC-01", driver, initialSlot, goal)
                .orElseThrow(() -> new IllegalStateException("DC-01 is busy. Try again after its slot ends."));
        long session = sessions.start(original, driver).orElseThrow();
        require(sessions.recordEnergy(session, driver, 5_000), "The verified meter reading must be saved.");
        require(!sessions.recordEnergy(session, driver, 4_000), "A lower meter reading must be rejected.");
        require(recovery.interrupt(session, "another driver", legacyTariff).isEmpty(),
                "Only the owner can close the session.");

        var interruption = recovery.interrupt(session, driver, legacyTariff).orElseThrow();
        require(interruption.receipt().amountPaise() == 9_000 && interruption.remainingWh() == 7_000,
                "The interruption must bill Rs 90 for 5 kWh and leave 7 kWh.");
        require(interruption.equals(recovery.interrupt(session, driver, legacyTariff).orElseThrow()),
                "Retrying the fault must return the same receipt and shortfall.");
        require(!sessions.recordEnergy(session, driver, 6_000), "A closed session must reject late readings.");
        require(recovery.findOffers(session, driver, Duration.ofHours(4), BackupOffer.EARLIEST_FINISH).isEmpty(),
                "The search must report no offers when the driver cannot arrive before departure.");

        var choice = recovery.findOffers(session, driver, Duration.ofMinutes(2), BackupOffer.EARLIEST_FINISH)
                .stream().findFirst().orElseThrow();
        require(choice.chargerId().equals("DC-03"), "The backup must be online and use the same charger type.");
        require(choice.estimatedPaise() == 12_600, "The remaining 7 kWh should cost Rs 126.");
        require(recovery.confirm(session, "another driver", choice).isEmpty(), "Only the owner can confirm.");
        String otherDriver = "Competing driver " + UUID.randomUUID();
        long taken = reservations.reserve(choice.chargerId(), otherDriver, choice.slot()).orElseThrow();
        require(recovery.confirm(session, driver, choice).isEmpty(),
                "Confirmation must reject an offer whose slot has since been taken.");
        var refreshed = recovery.findOffers(session, driver, Duration.ofMinutes(2), BackupOffer.EARLIEST_FINISH)
                .stream().findFirst().orElseThrow();
        require(!refreshed.slot().start().isBefore(choice.slot().end()),
                "A refreshed search must advance past the occupied interval.");
        require(reservations.cancel(taken, otherDriver), "The competing reservation must be cancellable.");

        long replacement = confirmTwice(recovery, session, driver, choice);
        require(reservations.reserve(choice.chargerId(), otherDriver, choice.slot()).isEmpty(),
                "The confirmed backup must block overlapping bookings.");
        System.out.printf("Session %d: billed Rs 90.00 for 5 kWh, 7 kWh remaining.%n", session);
        System.out.printf("Backup reservation %d on %s at %s. Estimated Rs 126.00.%n",
                replacement, choice.chargerId(), choice.slot().start());
        System.out.println("Verified ownership, repeated fault, stale offer, concurrent confirmation and slot overlap.");
    }

    private static long confirmTwice(PgRecovery recovery, long session, String driver, BackupOffer choice)
            throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        var go = new CountDownLatch(1);
        try {
            Callable<Long> confirm = () -> {
                go.await();
                return recovery.confirm(session, driver, choice).orElseThrow();
            };
            var first = workers.submit(confirm);
            var second = workers.submit(confirm);
            go.countDown();
            long booking = first.get(20, TimeUnit.SECONDS);
            require(booking == second.get(20, TimeUnit.SECONDS),
                    "Concurrent confirmation retries must return the same booking.");
            return booking;
        } finally {
            workers.shutdownNow();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
