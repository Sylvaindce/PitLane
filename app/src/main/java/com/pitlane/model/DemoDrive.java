package com.pitlane.model;

/** Plausible synthetic driving cycle used by demo mode (no car needed). */
public final class DemoDrive {
    private DemoDrive() {
    }

    public static VehicleData frame(long elapsedMs) {
        double phase = (elapsedMs % 40000L) / 40000.0 * 2.0 * Math.PI;
        float speed = (float) (55.0 - 55.0 * Math.cos(phase));
        float idle = 850f;
        float[] limits = {0f, 16f, 32f, 52f, 78f, 1000f};
        float[] ratios = {140f, 90f, 65f, 48f, 38f};
        int gear = 0;
        while (gear < ratios.length - 1 && speed > limits[gear + 1]) {
            gear++;
        }
        float rpm = idle + ratios[gear] * speed + (float) (30.0 * Math.sin(phase * 9.0));
        float throttle = clamp(8f + speed * 0.28f + (speed < 100f && Math.sin(phase) > 0 ? 14f : 0f)
                + (float) (2.0 * Math.sin(phase * 5.0)), 5f, 92f);
        float load = clamp(throttle * 0.86f + 6f + (float) (1.5 * Math.sin(phase * 3.0)), 4f, 100f);
        float warm = Math.min(1f, elapsedMs / 45000f);
        float coolant = 68f + 22f * warm + (float) Math.sin(phase * 2.0);
        float oil = 60f + 32f * warm + 2f * (float) Math.sin(phase * 1.5);
        float intake = 25f + 3f * (float) Math.sin(phase) + (float) (0.4 * warm);
        float maf = 2.4f + rpm / 1000f * 2.2f + throttle * 0.045f;
        float voltage = 13.8f + 0.25f * (float) Math.sin(phase * 4.0) - (rpm < 1000f ? 0.2f : 0f);

        VehicleData data = new VehicleData();
        data.set(ObdPid.RPM, rpm);
        data.set(ObdPid.SPEED, speed);
        data.set(ObdPid.COOLANT, coolant);
        data.set(ObdPid.INTAKE_TEMP, intake);
        data.set(ObdPid.LOAD, load);
        data.set(ObdPid.THROTTLE, throttle);
        data.set(ObdPid.VOLTAGE, voltage);
        data.set(ObdPid.MAF, maf);
        data.set(ObdPid.OIL_TEMP, oil);
        data.set(ObdPid.MAP, clamp(32f + load * 0.65f, 30f, 100f));
        data.set(ObdPid.TIMING_ADVANCE, clamp(9f + rpm / 1000f * 2.4f + (float) Math.sin(phase * 3.0), 5f, 45f));
        data.set(ObdPid.FUEL_TRIM_SHORT, 5f * (float) Math.sin(phase * 4.0));
        data.set(ObdPid.FUEL_TRIM_LONG, 2.5f + 2f * (float) Math.sin(phase));
        data.set(ObdPid.FUEL_LEVEL, clamp(72f - (elapsedMs % 40000L) / 40000f * 3f, 0f, 100f));
        return data;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
