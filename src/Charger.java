import java.util.Objects;

public class Charger {
    public enum Type {
        AC, DC_FAST
    }

    public enum Status {
        AVAILABLE, RESERVED, CHARGING, OFFLINE
    }

    private final String id;
    private final Type type;
    private final boolean online;
    private String reservedBy;
    private ChargingSession activeSession;

    public Charger(String id, Type type, boolean online) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Charger ID is required.");
        }
        this.id = id;
        this.type = Objects.requireNonNull(type, "Charger type is required.");
        this.online = online;
    }

    public String getId() {
        return id;
    }

    public Type getType() {
        return type;
    }

    public synchronized Status getStatus() {
        if (!online) {
            return Status.OFFLINE;
        }
        if (activeSession != null) {
            return Status.CHARGING;
        }
        return reservedBy == null ? Status.AVAILABLE : Status.RESERVED;
    }

    public synchronized boolean reserve(String driverId) {
        if (driverId == null || driverId.isBlank()) {
            throw new IllegalArgumentException("Driver ID is required.");
        }
        if (!online || reservedBy != null) {
            return false;
        }
        reservedBy = driverId;
        return true;
    }

    public synchronized boolean cancelReservation(String driverId) {
        if (activeSession != null || reservedBy == null || !reservedBy.equals(driverId)) {
            return false;
        }
        reservedBy = null;
        return true;
    }

    public synchronized boolean startSession(String driverId) {
        if (activeSession != null || reservedBy == null || !reservedBy.equals(driverId)) {
            return false;
        }
        activeSession = new ChargingSession();
        return true;
    }

    public synchronized void recordEnergy(String driverId, long cumulativeWh) {
        requireActiveSession(driverId).recordEnergy(cumulativeWh);
    }

    public synchronized SessionSummary finishSession(String driverId) {
        long energyWh = requireActiveSession(driverId).getEnergyWh();
        SessionSummary summary = new SessionSummary(id, reservedBy, energyWh);
        activeSession = null;
        reservedBy = null;
        return summary;
    }

    private ChargingSession requireActiveSession(String driverId) {
        if (activeSession == null || !reservedBy.equals(driverId)) {
            throw new IllegalStateException("No active session for this driver.");
        }
        return activeSession;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Charger)) {
            return false;
        }
        Charger charger = (Charger) other;
        return id.equals(charger.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
