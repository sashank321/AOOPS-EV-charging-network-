import java.util.Objects;

public record ChargingReceipt(SessionSummary session, long amountPaise) {
    public ChargingReceipt {
        Objects.requireNonNull(session, "Session summary is required.");
        if (amountPaise < 0) {
            throw new IllegalArgumentException("Receipt amount cannot be negative.");
        }
    }

    public static ChargingReceipt fromSession(SessionSummary session, Tariff tariff) {
        return new ChargingReceipt(session, tariff.calculatePaise(session.energyWh()));
    }
}
