package com.opeldiag;

import android.content.Context;

import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.util.Locale;

/**
 * Общая запись поездки для всех экранов с живым опросом (Поездка, Панель,
 * Показатели, Графики). Пока запись включена, снимки из любого такого экрана
 * продолжают одну поездку; разрыв до 15 минут считается стоянкой.
 */
public final class TripTracker {

    private static final TripTracker INSTANCE = new TripTracker();
    private static final double QUARTER_MILE_KM = 0.402336;
    private static final long MAX_STEP_MS = 5000;
    private static final long GAP_MS = 15 * 60 * 1000L;

    private final Object lock = new Object();
    private boolean recording;
    private boolean liveFrozen;
    private Snapshot lastSnapshot;

    private long lastMs;
    private long startMs;
    private double distanceKm;
    private double fuelL;
    private double lastSpeed;
    private double instantFuelLph;
    private boolean haveSpeed;
    private long drivingMs;
    private double cityDistanceKm;
    private double cityFuelL;
    private double highwayDistanceKm;
    private double highwayFuelL;

    private boolean armed;
    private boolean running;
    private long runStartMs;
    private double runDistanceKm;
    private double runGoal60;
    private double runGoal100;
    private double runGoal200;
    private double runQuarter;
    private double last60;
    private double last100;
    private double last200;
    private double lastQuarter;
    private long runMs;

    private TripTracker() {
    }

    public static TripTracker get() {
        return INSTANCE;
    }

    public boolean isRecording() {
        synchronized (lock) {
            return recording;
        }
    }

    /**
     * Экран поездки открыт без записи: снимаем заморозку после прошлой
     * остановки, чтобы путь, топливо и средний расход снова считались вживую.
     */
    public void beginLive() {
        synchronized (lock) {
            if (!recording && liveFrozen) {
                resetTripLocked();
            }
        }
    }

    public Snapshot lastSnapshot() {
        synchronized (lock) {
            return lastSnapshot;
        }
    }

    /** Начать новую поездку (сбрасывает счётчики и замеры разгона). */
    public void start() {
        synchronized (lock) {
            resetTripLocked();
            resetAccelLocked();
            recording = true;
        }
    }

    /** Завершить запись и сохранить текущий цикл в drive_cycles.csv. */
    public boolean stop(Context context) {
        synchronized (lock) {
            recording = false;
            liveFrozen = true;
            boolean saved = finalizeLocked(context, lastMs);
            persistAverages(context);
            return saved;
        }
    }

    /** Сохранить последние средние расходы по городу и трассе в настройки. */
    public void persistAverages(Context context) {
        if (context == null) {
            return;
        }
        synchronized (lock) {
            double city = cityDistanceKm > 0.05 ? cityFuelL / cityDistanceKm * 100.0 : Double.NaN;
            double highway = highwayDistanceKm > 0.05
                    ? highwayFuelL / highwayDistanceKm * 100.0 : Double.NaN;
            if (!Double.isNaN(city) && city > 0.1 && city < 100.0) {
                Settings.saveShownCityConsumption(context, city);
            }
            if (!Double.isNaN(highway) && highway > 0.1 && highway < 100.0) {
                Settings.saveShownHighwayConsumption(context, highway);
            }
        }
    }

    public double cityAvgConsumption() {
        synchronized (lock) {
            return cityDistanceKm > 0.05 ? cityFuelL / cityDistanceKm * 100.0 : Double.NaN;
        }
    }

    /**
     * После смены поправки пересчитывает накопленный расход приложения для
     * этого режима: среднее поездки становится равно откалиброванному.
     */
    public void applyFactorRatio(boolean city, double ratio) {
        if (Double.isNaN(ratio) || ratio <= 0.0) {
            return;
        }
        synchronized (lock) {
            if (city) {
                double before = cityFuelL;
                cityFuelL *= ratio;
                fuelL += (ratio - 1.0) * before;
            } else {
                double before = highwayFuelL;
                highwayFuelL *= ratio;
                fuelL += (ratio - 1.0) * before;
            }
        }
    }

    public double highwayAvgConsumption() {
        synchronized (lock) {
            return highwayDistanceKm > 0.05 ? highwayFuelL / highwayDistanceKm * 100.0 : Double.NaN;
        }
    }

    /** Сбросить счётчики поездки; если запись идёт — прошлый цикл сохраняется. */
    public void resetTrip(Context context) {
        synchronized (lock) {
            if (recording) {
                finalizeLocked(context, lastMs);
            }
            resetTripLocked();
        }
    }

    public void resetAccel() {
        synchronized (lock) {
            resetAccelLocked();
        }
    }

    /** Снимок с любого экрана; показатели считаются и без записи поездки. */
    public void onSnapshot(Context context, Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        synchronized (lock) {
            lastSnapshot = snapshot;
            Double fuelValue = snapshot.get(Sensor.FUEL);
            if (fuelValue != null) {
                instantFuelLph = fuelValue;
            } else {
                instantFuelLph = 0;
            }
            Double speedValue = snapshot.get(Sensor.SPEED);
            if (speedValue != null) {
                lastSpeed = speedValue;
                haveSpeed = true;
            } else {
                lastSpeed = 0;
                haveSpeed = false;
            }
            if (!recording && liveFrozen) {
                // Остановленную поездку держим на экране, пока машина стоит;
                // поехали снова без записи — начинаем новый живой подсчёт.
                if (speedValue == null || speedValue <= 3.0) {
                    return;
                }
                resetTripLocked();
            }
            long now = snapshot.timeMs;
            if (lastMs > 0 && now > lastMs && now - lastMs > GAP_MS) {
                if (recording) {
                    finalizeLocked(context, lastMs);
                }
                resetTripLocked();
            }
            onCycleLocked(snapshot);
        }
    }

    private void resetTripLocked() {
        lastMs = 0;
        startMs = 0;
        distanceKm = 0;
        fuelL = 0;
        lastSpeed = 0;
        instantFuelLph = 0;
        haveSpeed = false;
        drivingMs = 0;
        cityDistanceKm = 0;
        cityFuelL = 0;
        highwayDistanceKm = 0;
        highwayFuelL = 0;
        liveFrozen = false;
    }

    private void resetAccelLocked() {
        armed = false;
        running = false;
        runStartMs = 0;
        runDistanceKm = 0;
        runGoal60 = 0;
        runGoal100 = 0;
        runGoal200 = 0;
        runQuarter = 0;
        last60 = 0;
        last100 = 0;
        last200 = 0;
        lastQuarter = 0;
        runMs = 0;
    }

    private void onCycleLocked(Snapshot snapshot) {
        Double speedValue = snapshot.get(Sensor.SPEED);
        Double fuelValue = snapshot.get(Sensor.FUEL);
        double speed = speedValue == null ? 0 : speedValue;
        if (fuelValue != null) {
            instantFuelLph = fuelValue;
        } else {
            instantFuelLph = 0;
        }
        long now = snapshot.timeMs;
        if (startMs == 0) {
            startMs = now;
        }
        long dtMs = lastMs != 0 && now > lastMs && now - lastMs <= MAX_STEP_MS
                ? now - lastMs : 0;
        double dtHours = dtMs / 3600000.0;
        if (dtMs > 0) {
            if (speedValue != null) {
                double distance = speed * dtHours;
                distanceKm += distance;
                if (speed > 2.0) {
                    drivingMs += dtMs;
                }
                if (fuelValue != null && fuelValue > 0) {
                    double fuel = fuelValue * dtHours;
                    double blend = Math.max(0.0,
                            Math.min(1.0, (speed - 60.0) / 30.0));
                    cityDistanceKm += distance * (1.0 - blend);
                    cityFuelL += fuel * (1.0 - blend);
                    highwayDistanceKm += distance * blend;
                    highwayFuelL += fuel * blend;
                }
            }
            if (fuelValue != null && fuelValue > 0) {
                fuelL += fuelValue * dtHours;
            }
        }
        lastMs = now;
        if (speedValue != null) {
            lastSpeed = speed;
            haveSpeed = true;
        } else {
            lastSpeed = 0;
            haveSpeed = false;
        }
        if (!recording || speedValue == null) {
            return;
        }

        if (speed <= 1.0) {
            if (running) {
                finishRunLocked();
            }
            armed = true;
            return;
        }
        if (!armed && !running) {
            return;
        }
        boolean startedNow = false;
        if (armed && !running) {
            running = true;
            armed = false;
            startedNow = true;
            runStartMs = now;
            runDistanceKm = 0;
            runGoal60 = 0;
            runGoal100 = 0;
            runGoal200 = 0;
            runQuarter = 0;
            runMs = 0;
        }
        if (!startedNow && dtHours > 0) {
            runDistanceKm += speed * dtHours;
        }
        long elapsed = now - runStartMs;
        runMs = elapsed;
        if (runGoal60 == 0 && speed >= 60) {
            runGoal60 = elapsed / 1000.0;
        }
        if (runGoal100 == 0 && speed >= 100) {
            runGoal100 = elapsed / 1000.0;
        }
        if (runGoal200 == 0 && speed >= 200) {
            runGoal200 = elapsed / 1000.0;
        }
        if (runQuarter == 0 && runDistanceKm >= QUARTER_MILE_KM) {
            runQuarter = elapsed / 1000.0;
        }
    }

    private void finishRunLocked() {
        running = false;
        if (runGoal60 > 0 || runGoal100 > 0 || runGoal200 > 0 || runQuarter > 0) {
            last60 = runGoal60;
            last100 = runGoal100;
            last200 = runGoal200;
            lastQuarter = runQuarter;
        }
        runGoal60 = 0;
        runGoal100 = 0;
        runGoal200 = 0;
        runQuarter = 0;
        runMs = 0;
    }

    private TripCycle snapshotCycleLocked(long finishedMs) {
        long finish = finishedMs > 0 ? finishedMs : lastMs;
        if (startMs <= 0 || finish <= startMs) {
            return null;
        }
        long total = finish - startMs;
        long driving = Math.max(0, Math.min(drivingMs, total));
        return new TripCycle(startMs, finish, distanceKm, fuelL, driving,
                Math.max(0, total - driving));
    }

    private boolean finalizeLocked(Context context, long finishedMs) {
        TripCycle cycle = snapshotCycleLocked(finishedMs);
        if (cycle == null || context == null) {
            return false;
        }
        return DriveCycles.append(context.getApplicationContext(), cycle);
    }

    public double elapsedSec() {
        synchronized (lock) {
            return lastMs == 0 || startMs == 0 ? 0 : (lastMs - startMs) / 1000.0;
        }
    }

    public double distanceKm() {
        synchronized (lock) {
            return distanceKm;
        }
    }

    public double avgSpeed() {
        synchronized (lock) {
            double h = elapsedSec() / 3600.0;
            return h > 0 ? distanceKm / h : 0;
        }
    }

    public double fuelL() {
        synchronized (lock) {
            return fuelL;
        }
    }

    public double avgConsumption() {
        synchronized (lock) {
            return distanceKm > 0.05 ? fuelL / distanceKm * 100.0 : Double.NaN;
        }
    }

    public double instantFuelLph() {
        synchronized (lock) {
            return instantFuelLph;
        }
    }

    public double instantConsumption() {
        synchronized (lock) {
            return lastSpeed > 5 ? instantFuelLph / lastSpeed * 100.0 : Double.NaN;
        }
    }

    public long lastSampleMs() {
        synchronized (lock) {
            return lastMs;
        }
    }

    public long drivingMs() {
        synchronized (lock) {
            return drivingMs;
        }
    }

    public double standingSec() {
        synchronized (lock) {
            return Math.max(0, elapsedSec() - drivingMs / 1000.0);
        }
    }

    public String accelerationText() {
        synchronized (lock) {
            StringBuilder text = new StringBuilder();
            text.append("0–60: ").append(fmt(last60)).append(" с    0–100: ")
                    .append(fmt(last100)).append(" с\n");
            text.append("0–200: ").append(fmt(last200)).append(" с    1/4 мили: ")
                    .append(fmt(lastQuarter)).append(" с");
            if (running) {
                text.append("\nзаезд идёт: ").append(String.format(Locale.US, "%.1f", runMs / 1000.0))
                        .append(" с");
            } else if (armed) {
                text.append("\nожидание старта: машина стоит");
            } else {
                text.append("\nожидание: остановись до 1 км/ч и начни разгон");
            }
            return text.toString();
        }
    }

    private static String fmt(double seconds) {
        return seconds <= 0 ? "—" : String.format(Locale.US, "%.2f", seconds);
    }
}
