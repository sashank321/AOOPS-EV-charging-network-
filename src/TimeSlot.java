import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

public record TimeSlot(OffsetDateTime start, OffsetDateTime end) {
    public TimeSlot {
        start = Objects.requireNonNull(start, "Slot start is required.").truncatedTo(ChronoUnit.MICROS);
        end = Objects.requireNonNull(end, "Slot end is required.").truncatedTo(ChronoUnit.MICROS);
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("Slot end must be after its start.");
        }
    }
}
