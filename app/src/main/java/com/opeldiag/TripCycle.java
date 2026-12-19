package com.opeldiag;

/** Один записанный цикл движения: от начала записи до остановки/перерыва. */
public final class TripCycle {

    public final long startedMs;
    public final long finishedMs;
    public final double distanceKm;
    public final double fuelL;
    public final long drivingMs;
    public final long standingMs;

    public TripCycle(long startedMs, long finishedMs, double distanceKm, double fuelL,
                     long drivingMs, long standingMs) {
        this.startedMs = startedMs;
        this.finishedMs = finishedMs;
        this.distanceKm = distanceKm;
        this.fuelL = fuelL;
        this.drivingMs = drivingMs;
        this.standingMs = standingMs;
    }

    public long totalMs() {
        return Math.max(0, finishedMs - startedMs);
    }

    public double avgDrivingSpeed() {
        return drivingMs > 0 ? distanceKm / (drivingMs / 3600000.0) : 0;
    }

    public double avgConsumption() {
        return distanceKm > 0.05 ? fuelL / distanceKm * 100.0 : 0;
    }
}
