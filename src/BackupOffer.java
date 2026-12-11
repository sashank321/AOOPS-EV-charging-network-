import java.util.Comparator;
import java.util.Objects;

public record BackupOffer(String chargerId, TimeSlot slot, long ratePaisePerKwh, long estimatedPaise) {
    public static final Comparator<BackupOffer> EARLIEST_FINISH =
            Comparator.comparing((BackupOffer offer) -> offer.slot().end().toInstant())
                    .thenComparingLong(BackupOffer::estimatedPaise)
                    .thenComparing(BackupOffer::chargerId);

    public static final Comparator<BackupOffer> LOWEST_ON_TIME_PRICE =
            Comparator.comparingLong(BackupOffer::estimatedPaise).thenComparing(EARLIEST_FINISH);

    public BackupOffer {
        Objects.requireNonNull(chargerId, "A charger ID is required.");
        Objects.requireNonNull(slot, "A slot is required.");
        if (ratePaisePerKwh < 0 || estimatedPaise < 0) {
            throw new IllegalArgumentException("A charging price cannot be negative.");
        }
    }
}
