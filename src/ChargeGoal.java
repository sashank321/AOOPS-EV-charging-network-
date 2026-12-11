import java.time.OffsetDateTime;
import java.util.Objects;

public record ChargeGoal(long targetWh, OffsetDateTime departure) {
    public ChargeGoal {
        if (targetWh <= 0) {
            throw new IllegalArgumentException("The energy target must be positive.");
        }
        Objects.requireNonNull(departure, "A departure time is required.");
    }
}
