package com.opeldiag.core;

/**
 * Текущая калибровка двигателя: паспортные данные плюс коэффициенты расчёта.
 * Неизменяемый снимок, который собирают настройки и читает FuelEstimator.
 */
public final class EngineConfig {

    public final double displacementL;
    public final int cylinders;
    public final int powerHp;
    public final int torqueNm;
    public final boolean diesel;
    public final boolean turbo;
    public final double veIdle;
    public final double veHigh;
    public final double veRpmLow;
    public final double veRpmHigh;
    public final double lambda;
    public final double factorCity;
    public final double factorHighway;

    public EngineConfig(double displacementL, int cylinders, int powerHp, int torqueNm,
                        boolean diesel, boolean turbo,
                        double veIdle, double veHigh, double veRpmLow, double veRpmHigh,
                        double lambda, double factorCity, double factorHighway) {
        this.displacementL = displacementL;
        this.cylinders = cylinders;
        this.powerHp = powerHp;
        this.torqueNm = torqueNm;
        this.diesel = diesel;
        this.turbo = turbo;
        this.veIdle = veIdle;
        this.veHigh = veHigh;
        this.veRpmLow = veRpmLow;
        this.veRpmHigh = veRpmHigh;
        this.lambda = lambda;
        this.factorCity = factorCity;
        this.factorHighway = factorHighway;
    }

    public double stoichAfr() {
        return diesel ? 14.5 : 14.7;
    }

    public double fuelDensityKgL() {
        return diesel ? 0.835 : 0.745;
    }
}
