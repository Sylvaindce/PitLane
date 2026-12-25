package com.pitlane.model;

import java.util.Arrays;

/** Snapshot of the latest readings. Missing values are {@link Float#NaN}. */
public final class VehicleData {
    private final float[] values = new float[ObdPid.values().length];

    public VehicleData() {
        Arrays.fill(values, Float.NaN);
    }

    private VehicleData(float[] source) {
        System.arraycopy(source, 0, values, 0, values.length);
    }

    public void set(ObdPid pid, float value) {
        values[pid.ordinal()] = value;
    }

    public float get(ObdPid pid) {
        return values[pid.ordinal()];
    }

    public VehicleData copy() {
        return new VehicleData(values);
    }
}
