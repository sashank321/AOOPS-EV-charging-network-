import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

public final class RecoveryPlanner {
    private RecoveryPlanner() {}

    public static Duration chargingTime(long energyWh, int powerW) {
        if (energyWh <= 0 || powerW <= 0) {
            throw new IllegalArgumentException("Energy and effective power must be positive.");
        }
        var seconds = BigDecimal.valueOf(energyWh).multiply(BigDecimal.valueOf(3_600))
                .divide(BigDecimal.valueOf(powerW), 0, RoundingMode.CEILING);
        return Duration.ofSeconds(seconds.longValueExact());
    }

    public static BackupOffer earliestOffer(String chargerId, int powerW, long ratePaisePerKwh,
                                            long energyWh, OffsetDateTime arrival, List<TimeSlot> busySlots) {
        var needed = chargingTime(energyWh, powerW);
        var start = arrival;
        var orderedSlots = busySlots.stream()
                .sorted(Comparator.comparing(slot -> slot.start().toInstant())).toList();
        for (var busy : orderedSlots) {
            if (!start.plus(needed).isAfter(busy.start())) {
                break;
            }
            if (busy.end().isAfter(start)) {
                start = busy.end();
            }
        }
        return new BackupOffer(chargerId, new TimeSlot(start, start.plus(needed)), ratePaisePerKwh,
                new FlatTariff(ratePaisePerKwh).calculatePaise(energyWh));
    }

    public static List<BackupOffer> onTimeOffers(List<BackupOffer> candidates, OffsetDateTime departure,
                                                Comparator<BackupOffer> ranking) {
        return candidates.stream()
                .filter(offer -> !offer.slot().end().isAfter(departure))
                .sorted(ranking)
                .toList();
    }
}
