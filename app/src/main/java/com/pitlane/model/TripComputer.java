package com.pitlane.model;

/** Running trip totals; consumption uses the gasoline MAF approximation (14.7:1, 745 g/L). */
public final class TripComputer {
    private static final double MAF_TO_LITERS_PER_HOUR = 3600.0 / (14.7 * 745.0);
    private static final long MAX_GAP_MS = 5000L;
    private static final double MIN_DISTANCE_KM = 0.05;

    private double distanceKm;
    private double fuelLiters;
    private long elapsedMs;
    private long lastUpdateMs = Long.MIN_VALUE;

    public void update(VehicleData data, long nowMs) {
        if (data != null && lastUpdateMs != Long.MIN_VALUE) {
            long deltaMs = nowMs - lastUpdateMs;
            if (deltaMs > 0 && deltaMs <= MAX_GAP_MS) {
                double hours = deltaMs / 3600000.0;
                float speed = data.get(ObdPid.SPEED);
                if (!Float.isNaN(speed) && speed >= 0f) {
                    distanceKm += speed * hours;
                }
                float maf = data.get(ObdPid.MAF);
                if (!Float.isNaN(maf) && maf >= 0f) {
                    fuelLiters += maf * MAF_TO_LITERS_PER_HOUR * hours;
                }
                elapsedMs += deltaMs;
            }
        }
        lastUpdateMs = nowMs;
    }

    public void reset() {
        distanceKm = 0;
        fuelLiters = 0;
        elapsedMs = 0;
        lastUpdateMs = Long.MIN_VALUE;
    }

    public float getDistanceKm() {
        return (float) distanceKm;
    }

    public float getFuelLiters() {
        return (float) fuelLiters;
    }

    public long getElapsedMs() {
        return elapsedMs;
    }

    /** Liters per 100 km, or NaN until enough distance has been driven. */
    public float getConsumptionLPer100Km() {
        if (distanceKm < MIN_DISTANCE_KM || fuelLiters <= 0) {
            return Float.NaN;
        }
        return (float) (fuelLiters / distanceKm * 100.0);
    }
}
