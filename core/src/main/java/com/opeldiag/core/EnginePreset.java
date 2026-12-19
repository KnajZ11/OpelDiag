package com.opeldiag.core;

/**
 * Паспортные данные двигателя и стартовые коэффициенты для расчёта расхода.
 *
 * Объём, число цилиндров, мощность и момент — из таблиц двигателей Opel Omega B
 * (Википедия, en «Opel Omega» / ru «Opel Omega», проверено 2026-12-18).
 * VE (наполнение), обороты роста VE и lambda под нагрузкой — оценочные
 * стартовые значения для модели по MAP, они не являются паспортными данными
 * и уточняются в калибровке по фактическим заправкам.
 */
public final class EnginePreset {

    public final String id;
    public final String title;
    public final double displacementL;
    public final int cylinders;
    public final int powerHp;
    public final int torqueNm;
    public final boolean diesel;
    public final boolean turbo;
    public final int yearFrom;
    public final int yearTo;
    public final double veIdle;
    public final double veHigh;
    public final double veRpmLow;
    public final double veRpmHigh;
    public final double lambda;

    private EnginePreset(String id, String title, double displacementL, int cylinders,
                         int powerHp, int torqueNm, boolean diesel, boolean turbo,
                         int yearFrom, int yearTo,
                         double veIdle, double veHigh, double veRpmLow, double veRpmHigh,
                         double lambda) {
        this.id = id;
        this.title = title;
        this.displacementL = displacementL;
        this.cylinders = cylinders;
        this.powerHp = powerHp;
        this.torqueNm = torqueNm;
        this.diesel = diesel;
        this.turbo = turbo;
        this.yearFrom = yearFrom;
        this.yearTo = yearTo;
        this.veIdle = veIdle;
        this.veHigh = veHigh;
        this.veRpmLow = veRpmLow;
        this.veRpmHigh = veRpmHigh;
        this.lambda = lambda;
    }

    private static EnginePreset dieselTurbo(String id, String title, double displacementL,
                                             int cylinders, int powerHp, int torqueNm,
                                             int yearFrom, int yearTo) {
        return new EnginePreset(id, title, displacementL, cylinders, powerHp, torqueNm,
                true, true, yearFrom, yearTo, 0.28, 0.85, 800, 2400, 1.30);
    }

    private static EnginePreset petrol(String id, String title, double displacementL,
                                        int cylinders, int powerHp, int torqueNm,
                                        int yearFrom, int yearTo) {
        return new EnginePreset(id, title, displacementL, cylinders, powerHp, torqueNm,
                false, false, yearFrom, yearTo, 0.25, 0.85, 900, 3500, 1.00);
    }

    // Y22DTH стоит первым: это двигатель машины владельца, он же по умолчанию.
    private static final EnginePreset Y22DTH = dieselTurbo(
            "Y22DTH", "Opel Omega B · 2.2 DTI 16V · Y22DTH (2000–2003)",
            2.172, 4, 120, 280, 2000, 2003);

    private static final EnginePreset[] OMEGA_B = {
            Y22DTH,
            dieselTurbo("X20DTH", "Opel Omega B · 2.0 DTI 16V · X20DTH (1997–2000)",
                    1.995, 4, 101, 205, 1997, 2000),
            dieselTurbo("X25DT", "Opel Omega B · 2.5 TD · U25DT/X25DT (1994–2000)",
                    2.497, 6, 130, 250, 1994, 2000),
            dieselTurbo("Y25DT", "Opel Omega B · 2.5 DTI · Y25DT (2001–2003)",
                    2.497, 6, 150, 300, 2001, 2003),
            petrol("X20SE", "Opel Omega B · 2.0 i 8V · X20SE (1994–1999)",
                    1.998, 4, 116, 172, 1994, 1999),
            petrol("X20XEV", "Opel Omega B · 2.0 i 16V · X20XEV (1994–1999)",
                    1.998, 4, 136, 185, 1994, 1999),
            petrol("Y22XE", "Opel Omega B · 2.2 i 16V · Y22XE (1999–2000)",
                    2.198, 4, 145, 205, 1999, 2000),
            petrol("Z22XE", "Opel Omega B · 2.2 i 16V · Z22XE (2000–2003)",
                    2.198, 4, 145, 205, 2000, 2003),
            petrol("X25XE", "Opel Omega B · 2.5 i 24V V6 · X25XE (1994–2000)",
                    2.498, 6, 170, 227, 1994, 2000),
            petrol("Y26SE", "Opel Omega B · 2.6 i 24V V6 · Y26SE (2001–2003)",
                    2.597, 6, 180, 240, 2001, 2003),
            petrol("X30XE", "Opel Omega B · 3.0 i 24V V6 · X30XE (1994–2000)",
                    2.962, 6, 211, 270, 1994, 2000),
            petrol("Y32SE", "Opel Omega B · 3.2 i 24V V6 · Y32SE (2001–2003)",
                    3.175, 6, 218, 290, 2001, 2003)
    };

    public static EnginePreset[] omegaB() {
        return OMEGA_B.clone();
    }

    public static EnginePreset defaultPreset() {
        return Y22DTH;
    }

    public static EnginePreset byId(String id) {
        if (id == null) {
            return null;
        }
        for (EnginePreset preset : OMEGA_B) {
            if (preset.id.equals(id)) {
                return preset;
            }
        }
        return null;
    }

    public String summary() {
        return String.format(java.util.Locale.US,
                "%.0f см³ · %d цил. · %d л.с. · %d Н·м · %s%s",
                displacementL * 1000, cylinders, powerHp, torqueNm,
                diesel ? "дизель" : "бензин", turbo ? ", турбо" : "");
    }
}
