import java.math.BigDecimal;
import java.math.RoundingMode;

public class FlatTariff implements Tariff {
    private final long paisePerKwh;

    public FlatTariff(long paisePerKwh) {
        if (paisePerKwh < 0) {
            throw new IllegalArgumentException("Tariff cannot be negative.");
        }
        this.paisePerKwh = paisePerKwh;
    }

    @Override
    public long calculatePaise(long energyWh) {
        if (energyWh < 0) {
            throw new IllegalArgumentException("Energy cannot be negative.");
        }
        return BigDecimal.valueOf(energyWh)
                .multiply(BigDecimal.valueOf(paisePerKwh))
                .divide(BigDecimal.valueOf(1_000), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }
}
