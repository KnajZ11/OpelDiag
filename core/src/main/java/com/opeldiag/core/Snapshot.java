package com.opeldiag.core;

import java.util.Arrays;

/** Один снимок всех параметров в момент времени. Отсутствующие — NaN. */
public final class Snapshot {

    public long timeMs;
    private final double[] values = new double[Sensor.values().length];

    public Snapshot(long timeMs) {
        this.timeMs = timeMs;
        Arrays.fill(values, Double.NaN);
    }

    public Snapshot copy() {
        Snapshot copy = new Snapshot(timeMs);
        System.arraycopy(values, 0, copy.values, 0, values.length);
        return copy;
    }

    public void set(Sensor sensor, Double value) {
        values[sensor.ordinal()] = value == null ? Double.NaN : value;
    }

    public boolean has(Sensor sensor) {
        return !Double.isNaN(values[sensor.ordinal()]);
    }

    public Double get(Sensor sensor) {
        double value = values[sensor.ordinal()];
        return Double.isNaN(value) ? null : value;
    }

    public double getOr(Sensor sensor, double fallback) {
        double value = values[sensor.ordinal()];
        return Double.isNaN(value) ? fallback : value;
    }
}
