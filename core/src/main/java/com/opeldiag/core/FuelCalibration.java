package com.opeldiag.core;

/**
 * Расчёт поправки расхода по фактическому баку:
 * факт = литры / путь × 100; новая поправка = старая × факт / показанный расход.
 */
public final class FuelCalibration {

    public static final double MIN_FACTOR = 0.20;
    public static final double MAX_FACTOR = 3.00;

    private FuelCalibration() {
    }

    /** Фактический расход, л/100 км; NaN, если данных нет. */
    public static double actualConsumption(double liters, double distanceKm) {
        if (Double.isNaN(liters) || Double.isNaN(distanceKm)
                || liters <= 0 || distanceKm <= 0) {
            return Double.NaN;
        }
        return liters / distanceKm * 100.0;
    }

    /** Новая поправка с ограничением 0.20…3.00; NaN, если данных нет. */
    public static double adjustedFactor(double currentFactor, double actualConsumption,
                                        double shownConsumption) {
        if (Double.isNaN(currentFactor) || Double.isNaN(actualConsumption)
                || Double.isNaN(shownConsumption) || currentFactor <= 0
                || actualConsumption <= 0 || shownConsumption <= 0) {
            return Double.NaN;
        }
        double value = currentFactor * actualConsumption / shownConsumption;
        return Math.max(MIN_FACTOR, Math.min(MAX_FACTOR, value));
    }
}
