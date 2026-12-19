package com.opeldiag.core;

/**
 * Оценка расхода топлива по MAP, оборотам, температуре воздуха и скорости.
 *
 * MAF на этой машине стандартный OBD не отдаёт, поэтому модель
 * «объём × наполнение (VE) × плотность воздуха из MAP / AFR» приблизительная.
 * Объём, VE, lambda, тип топлива и поправки задаются калибровкой двигателя.
 * Поправка своя для города и трассы: до CITY_TOP_KMH действует городская,
 * от HIGHWAY_FROM_KMH — трассовая, между ними плавный переход.
 * Число цилиндров, мощность и момент в формуле не участвуют: расход считается
 * от общего рабочего объёма; они хранятся как паспорт и подставляются по двигателю.
 */
public final class FuelEstimator {

    private static final double GAS_CONSTANT_AIR = 287.05;
    private static final double KELVIN_OFFSET = 273.15;
    private static final double STROKES_PER_TURN = 120.0;
    public static final double CITY_TOP_KMH = 60.0;
    public static final double HIGHWAY_FROM_KMH = 90.0;

    private FuelEstimator() {
    }

    /** Множитель поправки по скорости: город → трасса. */
    public static double factorForSpeed(double speedKmh, EngineConfig config) {
        double city = clamp(config.factorCity, 0.2, 3.0);
        double highway = clamp(config.factorHighway, 0.2, 3.0);
        double speed = Double.isNaN(speedKmh) || speedKmh < 0 ? 0 : speedKmh;
        double blend = (speed - CITY_TOP_KMH) / (HIGHWAY_FROM_KMH - CITY_TOP_KMH);
        blend = Math.max(0.0, Math.min(1.0, blend));
        return city + (highway - city) * blend;
    }

    /** Литры в час. При отсутствии данных или нулевом объёме — 0. */
    public static double estimateLph(double rpm, double mapKpa, double intakeC,
                                     double speedKmh, EngineConfig config) {
        if (config == null || rpm <= 0 || mapKpa <= 0 || config.displacementL <= 0) {
            return 0;
        }
        double veIdle = clamp(config.veIdle, 0.05, 1.40);
        double veHigh = clamp(config.veHigh, 0.05, 1.40);
        double rpmLow = Math.max(300.0, config.veRpmLow);
        double rpmHigh = Math.max(rpmLow + 1.0, config.veRpmHigh);
        double ve;
        if (rpm <= rpmLow) {
            ve = veIdle;
        } else if (rpm >= rpmHigh) {
            ve = veHigh;
        } else {
            ve = veIdle + (rpm - rpmLow) / (rpmHigh - rpmLow) * (veHigh - veIdle);
        }

        double density = mapKpa * 1000.0 / (GAS_CONSTANT_AIR * (intakeC + KELVIN_OFFSET));
        double volumeM3s = rpm / STROKES_PER_TURN * (config.displacementL / 1000.0) * ve;
        double airKgS = density * volumeM3s;
        double afr = config.stoichAfr() * clamp(config.lambda, 0.5, 3.5);
        double fuelKgS = airKgS / afr;
        double lph = fuelKgS * 3600.0 / config.fuelDensityKgL();
        return Math.max(0, lph * factorForSpeed(speedKmh, config));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
