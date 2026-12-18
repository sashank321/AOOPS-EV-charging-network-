import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public class Review3Methodology {
    private static final OffsetDateTime FAULT_TIME = OffsetDateTime.parse("2026-12-30T17:20:00+05:30");
    private static final long REMAINING_WH = 7_000;
    private static final Duration TRAVEL_TIME = Duration.ofMinutes(5);

    private record Port(String id, int powerW, long rate, List<TimeSlot> busySlots) {
        BackupOffer offer() {
            return RecoveryPlanner.earliestOffer(id, powerW, rate, REMAINING_WH,
                    FAULT_TIME.plus(TRAVEL_TIME), busySlots);
        }
    }

    private record Scenario(String name, int minutesToDeparture, List<Port> ports) {
        OffsetDateTime departure() {
            return FAULT_TIME.plusMinutes(minutesToDeparture);
        }
    }

    private record Outcome(String port, long remainingWh, String finishMinutes, String quotePaise) {
        boolean metTarget() {
            return remainingWh == 0;
        }
    }

    public static void main(String[] args) {
        var scenarios = List.of(
                new Scenario("Faster backup needed", 40, List.of(
                        port("A", 7_000, 1_600), port("B", 14_000, 1_800))),
                new Scenario("Two on-time choices", 45, List.of(
                        port("A", 14_000, 1_600), port("B", 21_000, 2_200))),
                new Scenario("First port occupied", 40, List.of(
                        new Port("A", 14_000, 1_600, List.of(
                                new TimeSlot(FAULT_TIME.plusMinutes(5), FAULT_TIME.plusMinutes(30)))),
                        port("B", 14_000, 1_800))),
                new Scenario("No on-time choice", 30, List.of(
                        port("A", 7_000, 1_600), port("B", 10_000, 1_800))),
                new Scenario("Exact deadline", 35, List.of(port("A", 14_000, 1_800))),
                new Scenario("No compatible online ports", 40, List.of()));

        int manualMet = 0;
        int earliestMet = 0;
        int cheapestMet = 0;
        long manualRemaining = 0;
        long earliestRemaining = 0;
        long cheapestRemaining = 0;

        System.out.println("Illustrative scenario replay (5 kWh already delivered; 7 kWh remaining).");
        System.out.println("Scenario | Policy | Port | Meets goal | Remaining Wh | Finish min | Quote paise");
        for (var scenario : scenarios) {
            var candidates = scenario.ports().stream().map(Port::offer).toList();
            // A manual driver selects the first listed compatible online port and its next
            // full-length slot. All policies see the same power, price and occupied intervals.
            var manual = outcome(scenario, candidates.stream().findFirst());
            var earliest = outcome(scenario, RecoveryPlanner.onTimeOffers(candidates, scenario.departure(),
                    BackupOffer.EARLIEST_FINISH).stream().findFirst());
            var cheapest = outcome(scenario, RecoveryPlanner.onTimeOffers(candidates, scenario.departure(),
                    BackupOffer.LOWEST_ON_TIME_PRICE).stream().findFirst());

            print(scenario.name(), "Manual first-listed", manual);
            print(scenario.name(), "Earliest on-time finish", earliest);
            print(scenario.name(), "Lowest on-time price", cheapest);
            if (manual.metTarget()) manualMet++;
            if (earliest.metTarget()) earliestMet++;
            if (cheapest.metTarget()) cheapestMet++;
            manualRemaining += manual.remainingWh();
            earliestRemaining += earliest.remainingWh();
            cheapestRemaining += cheapest.remainingWh();
        }

        System.out.println();
        printSummary("Manual first-listed", manualMet, manualRemaining, scenarios.size());
        printSummary("Earliest on-time finish", earliestMet, earliestRemaining, scenarios.size());
        printSummary("Lowest on-time price", cheapestMet, cheapestRemaining, scenarios.size());
        System.out.println("Synthetic inputs and estimated energy only. Run the PostgreSQL recovery demo for transaction checks.");
    }

    private static Port port(String id, int powerW, long rate) {
        return new Port(id, powerW, rate, List.of());
    }

    private static Outcome outcome(Scenario scenario, Optional<BackupOffer> selected) {
        if (selected.isEmpty()) {
            return new Outcome("none", REMAINING_WH, "-", "-");
        }
        var offer = selected.get();
        var port = scenario.ports().stream().filter(p -> p.id().equals(offer.chargerId()))
                .findFirst().orElseThrow();
        var availableSeconds = Math.max(0, Duration.between(offer.slot().start(),
                scenario.departure()).getSeconds());
        long deliveredWh = Math.min(REMAINING_WH, availableSeconds * port.powerW() / 3_600);
        long finishMinutes = Duration.between(FAULT_TIME, offer.slot().end()).toMinutes();
        return new Outcome(port.id(), REMAINING_WH - deliveredWh, Long.toString(finishMinutes),
                Long.toString(offer.estimatedPaise()));
    }

    private static void print(String scenario, String policy, Outcome outcome) {
        System.out.printf("%s | %s | %s | %s | %d | %s | %s%n", scenario, policy, outcome.port(),
                outcome.metTarget() ? "yes" : "no", outcome.remainingWh(),
                outcome.finishMinutes(), outcome.quotePaise());
    }

    private static void printSummary(String policy, int met, long remaining, int total) {
        System.out.printf("%s: %d/%d targets met, %.1f Wh mean shortfall.%n",
                policy, met, total, (double) remaining / total);
    }
}
