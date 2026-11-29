public record SessionSummary(String chargerId, String driverId, long energyWh) {
    public SessionSummary {
        if (energyWh < 0) {
            throw new IllegalArgumentException("Energy cannot be negative.");
        }
    }
}
