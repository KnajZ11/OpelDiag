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

    /**
     * Принудительный холостой ход (накат на передаче): дизель EDC15M отсекает
     * подачу при отпущенной педали и оборотах выше порога. Порог оценочный,
     * уточняется по логу: он выше оборотов холостого хода (~820), но ниже
     * оборотов наката на передаче.
     */
    public static final double DIESEL_CUTOFF_RPM = 1100.0;
    public static final double COAST_MIN_SPEED_KMH = 10.0;
    public static final double COAST_MAX_THROTTLE_PCT = 1.5;
    public static final double COAST_MIN_COOLANT_C = 30.0;
    /**
     * На круизе педаль (PID 0111) показывает 0 %, хотя топливо подаётся.
     * Поэтому отсечка считается только при низкой нагрузке двигателя
     * (PID 0104): на холостых она ~18 %, на реальном накате падает почти к нулю.
     */
    public static final double COAST_MAX_LOAD_PCT = 10.0;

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

    /**
     * Литры в час с учётом отсечки подачи на накате (только дизель).
     * Если педаль отпущена, машина движется и обороты выше порога отсечки,
     * топливо не расходуется. Неизвестная температура ОЖ не мешает отсечке.
     */
    public static double estimateLph(double rpm, double mapKpa, double intakeC,
                                     double speedKmh, Double throttlePct, Double coolantC,
                                     EngineConfig config) {
        return estimateLph(rpm, mapKpa, intakeC, speedKmh, throttlePct, coolantC, null, config);
    }

    /**
     * Литры в час с учётом отсечки подачи на накате (только дизель).
     * Нагрузка двигателя обязательна: на круизе дроссель 0 %, но нагрузка
     * есть, и отсечку включать нельзя. Неизвестная нагрузка тоже не даёт
     * обнулить расход.
     */
    public static double estimateLph(double rpm, double mapKpa, double intakeC,
                                     double speedKmh, Double throttlePct, Double coolantC,
                                     Double loadPct, EngineConfig config) {
        if (isOverrunCutoff(rpm, speedKmh, throttlePct, coolantC, loadPct, config)) {
            return 0.0;
        }
        return estimateLph(rpm, mapKpa, intakeC, speedKmh, config);
    }

    /** Условия отсечки топлива на принудительном холостом ходу. */
    public static boolean isOverrunCutoff(double rpm, double speedKmh, Double throttlePct,
                                          Double coolantC, Double loadPct, EngineConfig config) {
        if (config == null || !config.diesel || throttlePct == null || loadPct == null) {
            return false;
        }
        if (Double.isNaN(rpm) || Double.isNaN(speedKmh) || Double.isNaN(throttlePct)
                || Double.isNaN(loadPct)) {
            return false;
        }
        if (throttlePct > COAST_MAX_THROTTLE_PCT) {
            return false;
        }
        if (loadPct > COAST_MAX_LOAD_PCT) {
            return false;
        }
        if (speedKmh < COAST_MIN_SPEED_KMH || rpm < DIESEL_CUTOFF_RPM) {
            return false;
        }
        if (coolantC != null && !Double.isNaN(coolantC) && coolantC < COAST_MIN_COOLANT_C) {
            return false;
        }
        return true;
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
