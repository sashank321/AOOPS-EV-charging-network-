final class ChargingSession {
    private long energyWh;

    void recordEnergy(long cumulativeWh) {
        if (cumulativeWh < energyWh) {
            throw new IllegalArgumentException("Cumulative energy cannot decrease.");
        }
        energyWh = cumulativeWh;
    }

    long getEnergyWh() {
        return energyWh;
    }
}
