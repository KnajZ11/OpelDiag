package com.opeldiag;

import android.content.Context;
import android.content.SharedPreferences;

import com.opeldiag.core.EngineConfig;
import com.opeldiag.core.EnginePreset;

import java.util.Locale;

/** Настройки калибровки двигателя, расчёта расхода, топлива, демо-режима и адаптера. */
public final class Settings {

    private static final String PREFS = "opeldiag";
    private static final String KEY_PRESET = "preset_id";
    private static final String KEY_VOLUME = "volume_l";
    private static final String KEY_CYLINDERS = "cylinders";
    private static final String KEY_POWER_HP = "power_hp";
    private static final String KEY_TORQUE_NM = "torque_nm";
    private static final String KEY_DIESEL = "diesel";
    private static final String KEY_TURBO = "turbo";
    private static final String KEY_VE_IDLE_PCT = "ve_idle_pct";
    private static final String KEY_VE_HIGH_PCT = "ve_high_pct";
    private static final String KEY_VE_RPM_LOW = "ve_rpm_low";
    private static final String KEY_VE_RPM_HIGH = "ve_rpm_high";
    private static final String KEY_LAMBDA = "lambda_load";
    private static final String KEY_FACTOR = "fuel_factor";
    private static final String KEY_FACTOR_CITY = "factor_city";
    private static final String KEY_FACTOR_HIGHWAY = "factor_highway";
    private static final String KEY_PRICE = "fuel_price";
    private static final String KEY_CALIB_DISTANCE = "calib_distance_km";
    private static final String KEY_CALIB_FUEL = "calib_fuel_l";
    private static final String KEY_CALIB_SHOWN = "calib_shown_l100";
    private static final String KEY_CALIB_CITY = "calib_mode_city";
    private static final String KEY_CALIB_CITY_DISTANCE = "calib_city_distance_km";
    private static final String KEY_CALIB_CITY_FUEL = "calib_city_fuel_l";
    private static final String KEY_CALIB_CITY_SHOWN = "calib_city_shown_l100";
    private static final String KEY_CALIB_HIGHWAY_DISTANCE = "calib_highway_distance_km";
    private static final String KEY_CALIB_HIGHWAY_FUEL = "calib_highway_fuel_l";
    private static final String KEY_CALIB_HIGHWAY_SHOWN = "calib_highway_shown_l100";
    private static final String KEY_SHOWN_CITY = "shown_city_l100";
    private static final String KEY_SHOWN_HIGHWAY = "shown_highway_l100";
    private static final String KEY_GRAPH_VISIBLE = "graph_visible";
    private static final String KEY_GRAPH_WINDOW = "graph_window_sec";
    private static final String KEY_MAIN_ORDER = "main_section_order";
    private static final String KEY_DEMO = "demo_mode";
    private static final String KEY_ODO_START = "odo_start_km";
    private static final String KEY_ODO_LAST = "odo_last_km";
    private static final String KEY_DEVICE_ADDRESS = "device_address";
    private static final String KEY_DEVICE_NAME = "device_name";
    private static final String KEY_OBD_PROTOCOL = "obd_protocol";
    private static final String KEY_CRASH_SEEN = "diag_crash_seen";
    private static final String KEY_VIN = "vin_value";
    private static final String KEY_VIN_SOURCE = "vin_source";
    private static final String KEY_VIN_AT = "vin_updated_at";
    private static final String KEY_VIN_AUTO_TRIED = "vin_auto_tried";

    /** Откуда взят VIN. */
    public static final String VIN_SOURCE_OBD = "obd";
    public static final String VIN_SOURCE_KWP = "kwp";
    public static final String VIN_SOURCE_MANUAL = "manual";

    private static final EnginePreset DEFAULT = EnginePreset.defaultPreset();
    public static final double DEFAULT_VOLUME = DEFAULT.displacementL;
    public static final double DEFAULT_FACTOR_CITY = 1.0;
    public static final double DEFAULT_FACTOR_HIGHWAY = 1.0;
    public static final double DEFAULT_PRICE = 2.30;

    private Settings() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static EnginePreset preset(Context context) {
        EnginePreset preset = EnginePreset.byId(prefs(context).getString(KEY_PRESET, DEFAULT.id));
        return preset != null ? preset : DEFAULT;
    }

    public static double volume(Context context) {
        return readDouble(context, KEY_VOLUME, DEFAULT_VOLUME, 0.5, 8.0);
    }

    public static int cylinders(Context context) {
        return readInt(context, KEY_CYLINDERS, DEFAULT.cylinders, 2, 16);
    }

    public static int powerHp(Context context) {
        return readInt(context, KEY_POWER_HP, DEFAULT.powerHp, 20, 1500);
    }

    public static int torqueNm(Context context) {
        return readInt(context, KEY_TORQUE_NM, DEFAULT.torqueNm, 40, 2000);
    }

    public static boolean diesel(Context context) {
        return readBool(context, KEY_DIESEL, DEFAULT.diesel);
    }

    public static boolean turbo(Context context) {
        return readBool(context, KEY_TURBO, DEFAULT.turbo);
    }

    public static double veIdlePct(Context context) {
        return readDouble(context, KEY_VE_IDLE_PCT, DEFAULT.veIdle * 100.0, 5.0, 120.0);
    }

    public static double veHighPct(Context context) {
        return readDouble(context, KEY_VE_HIGH_PCT, DEFAULT.veHigh * 100.0, 5.0, 130.0);
    }

    public static double veRpmLow(Context context) {
        return readDouble(context, KEY_VE_RPM_LOW, DEFAULT.veRpmLow, 300.0, 4000.0);
    }

    public static double veRpmHigh(Context context) {
        return readDouble(context, KEY_VE_RPM_HIGH, DEFAULT.veRpmHigh, 1000.0, 8000.0);
    }

    public static double lambda(Context context) {
        return readDouble(context, KEY_LAMBDA, DEFAULT.lambda, 0.5, 3.0);
    }

    /** Старая единая поправка из версий до 0.9 — запасной вариант для обоих режимов. */
    private static double legacyFactor(Context context) {
        return readDouble(context, KEY_FACTOR, DEFAULT_FACTOR_CITY, 0.2, 3.0);
    }

    public static double factorCity(Context context) {
        return readDouble(context, KEY_FACTOR_CITY, legacyFactor(context), 0.2, 3.0);
    }

    public static double factorHighway(Context context) {
        return readDouble(context, KEY_FACTOR_HIGHWAY, legacyFactor(context), 0.2, 3.0);
    }

    /** Сохранить одну поправку сразу после расчёта (вторая не трогается). */
    public static void saveFactorCity(Context context, double factor) {
        prefs(context).edit().putFloat(KEY_FACTOR_CITY,
                (float) clamp(factor, 0.2, 3.0)).apply();
    }

    public static void saveFactorHighway(Context context, double factor) {
        prefs(context).edit().putFloat(KEY_FACTOR_HIGHWAY,
                (float) clamp(factor, 0.2, 3.0)).apply();
    }

    /** Выбранные серии графика (имена Sensor через запятую); null — не сохраняли. */
    public static String graphVisible(Context context) {
        return prefs(context).getString(KEY_GRAPH_VISIBLE, null);
    }

    public static void saveGraphVisible(Context context, String visible) {
        prefs(context).edit().putString(KEY_GRAPH_VISIBLE, visible == null ? "" : visible).apply();
    }

    public static int graphWindowSec(Context context) {
        return readInt(context, KEY_GRAPH_WINDOW, 30, 10, 60);
    }

    public static void saveGraphWindowSec(Context context, int seconds) {
        if (seconds == 10 || seconds == 30 || seconds == 60) {
            prefs(context).edit().putInt(KEY_GRAPH_WINDOW, seconds).apply();
        }
    }

    /** Порядок разделов на главной: id через запятую; null — стандартный. */
    public static String mainSectionOrder(Context context) {
        return prefs(context).getString(KEY_MAIN_ORDER, null);
    }

    public static void saveMainSectionOrder(Context context, String order) {
        prefs(context).edit().putString(KEY_MAIN_ORDER, order == null ? "" : order).apply();
    }

    public static double price(Context context) {
        return readDouble(context, KEY_PRICE, DEFAULT_PRICE, 0.0, 100.0);
    }

    // Введённые значения калькулятора калибровки по баку. null — ещё не вводили
    // (тогда экран сам подставит пробег/расход из последней поездки).
    public static String calibDistance(Context context) {
        return prefs(context).getString(KEY_CALIB_DISTANCE, null);
    }

    public static String calibFuel(Context context) {
        return prefs(context).getString(KEY_CALIB_FUEL, null);
    }

    public static String calibShown(Context context) {
        return prefs(context).getString(KEY_CALIB_SHOWN, null);
    }

    public static boolean calibModeCity(Context context) {
        return readBool(context, KEY_CALIB_CITY, true);
    }

    public static void saveCalibInputs(Context context, String distance, String fuel,
                                       String shown, boolean city) {
        prefs(context).edit()
                .putString(KEY_CALIB_DISTANCE, distance == null ? "" : distance)
                .putString(KEY_CALIB_FUEL, fuel == null ? "" : fuel)
                .putString(KEY_CALIB_SHOWN, shown == null ? "" : shown)
                .putBoolean(KEY_CALIB_CITY, city)
                .apply();
    }

    private static String calibValue(Context context, boolean city, String cityKey,
                                     String highwayKey, String legacyKey) {
        String key = city ? cityKey : highwayKey;
        String stored = prefs(context).getString(key, null);
        if (stored != null) {
            return stored;
        }
        // Перенос значений 0.33/0.34, когда блок был один и режим хранился флагом.
        if (calibModeCity(context) == city) {
            return prefs(context).getString(legacyKey, null);
        }
        return null;
    }

    public static String calibDistance(Context context, boolean city) {
        return calibValue(context, city, KEY_CALIB_CITY_DISTANCE,
                KEY_CALIB_HIGHWAY_DISTANCE, KEY_CALIB_DISTANCE);
    }

    public static String calibFuel(Context context, boolean city) {
        return calibValue(context, city, KEY_CALIB_CITY_FUEL,
                KEY_CALIB_HIGHWAY_FUEL, KEY_CALIB_FUEL);
    }

    public static String calibShown(Context context, boolean city) {
        return calibValue(context, city, KEY_CALIB_CITY_SHOWN,
                KEY_CALIB_HIGHWAY_SHOWN, KEY_CALIB_SHOWN);
    }

    public static void saveCalibInputs(Context context, boolean city, String distance,
                                       String fuel, String shown) {
        prefs(context).edit()
                .putString(city ? KEY_CALIB_CITY_DISTANCE : KEY_CALIB_HIGHWAY_DISTANCE,
                        distance == null ? "" : distance)
                .putString(city ? KEY_CALIB_CITY_FUEL : KEY_CALIB_HIGHWAY_FUEL,
                        fuel == null ? "" : fuel)
                .putString(city ? KEY_CALIB_CITY_SHOWN : KEY_CALIB_HIGHWAY_SHOWN,
                        shown == null ? "" : shown)
                .apply();
    }

    public static double shownCityConsumption(Context context) {
        return readDouble(context, KEY_SHOWN_CITY, 0.0, 0.0, 100.0);
    }

    public static double shownHighwayConsumption(Context context) {
        return readDouble(context, KEY_SHOWN_HIGHWAY, 0.0, 0.0, 100.0);
    }

    public static void saveShownCityConsumption(Context context, double value) {
        prefs(context).edit().putFloat(KEY_SHOWN_CITY,
                (float) clamp(value, 0.0, 100.0)).apply();
    }

    public static void saveShownHighwayConsumption(Context context, double value) {
        prefs(context).edit().putFloat(KEY_SHOWN_HIGHWAY,
                (float) clamp(value, 0.0, 100.0)).apply();
    }

    public static boolean demo(Context context) {
        return readBool(context, KEY_DEMO, false);
    }

    /** Текущая калибровка для расчёта расхода (все поля из настроек). */
    public static EngineConfig engineConfig(Context context) {
        return new EngineConfig(
                volume(context), cylinders(context), powerHp(context), torqueNm(context),
                diesel(context), turbo(context),
                veIdlePct(context) / 100.0, veHighPct(context) / 100.0,
                veRpmLow(context), veRpmHigh(context),
                lambda(context), factorCity(context), factorHighway(context));
    }

    public static void save(Context context, String presetId, EngineConfig config,
                            double price, boolean demo) {
        prefs(context).edit()
                .putString(KEY_PRESET, presetId == null ? DEFAULT.id : presetId)
                .putFloat(KEY_VOLUME, (float) clamp(config.displacementL, 0.5, 8.0))
                .putInt(KEY_CYLINDERS, (int) clamp(config.cylinders, 2, 16))
                .putInt(KEY_POWER_HP, (int) clamp(config.powerHp, 20, 1500))
                .putInt(KEY_TORQUE_NM, (int) clamp(config.torqueNm, 40, 2000))
                .putBoolean(KEY_DIESEL, config.diesel)
                .putBoolean(KEY_TURBO, config.turbo)
                .putFloat(KEY_VE_IDLE_PCT, (float) clamp(config.veIdle * 100.0, 5.0, 120.0))
                .putFloat(KEY_VE_HIGH_PCT, (float) clamp(config.veHigh * 100.0, 5.0, 130.0))
                .putFloat(KEY_VE_RPM_LOW, (float) clamp(config.veRpmLow, 300.0, 4000.0))
                .putFloat(KEY_VE_RPM_HIGH, (float) clamp(config.veRpmHigh, 1000.0, 8000.0))
                .putFloat(KEY_LAMBDA, (float) clamp(config.lambda, 0.5, 3.0))
                .putFloat(KEY_FACTOR_CITY, (float) clamp(config.factorCity, 0.2, 3.0))
                .putFloat(KEY_FACTOR_HIGHWAY, (float) clamp(config.factorHighway, 0.2, 3.0))
                .putFloat(KEY_PRICE, (float) clamp(price, 0.0, 100.0))
                .putBoolean(KEY_DEMO, demo)
                .apply();
    }

    /** Пробег одометра на старте замера; -1 — старт ещё не задан. */
    public static double odoStartKm(Context context) {
        return readOdo(context, KEY_ODO_START);
    }

    /** Последний введённый пробег одометра; -1 — ещё не вводили. */
    public static double odoLastKm(Context context) {
        return readOdo(context, KEY_ODO_LAST);
    }

    public static void saveOdoStart(Context context, double km) {
        if (validOdo(km)) {
            prefs(context).edit().putString(KEY_ODO_START, String.valueOf(km)).apply();
        }
    }

    public static void saveOdoLast(Context context, double km) {
        if (validOdo(km)) {
            prefs(context).edit().putString(KEY_ODO_LAST, String.valueOf(km)).apply();
        }
    }

    private static double readOdo(Context context, String key) {
        String text = prefs(context).getString(key, null);
        if (text == null) {
            return -1;
        }
        try {
            double value = Double.parseDouble(text);
            return validOdo(value) ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean validOdo(double km) {
        return !Double.isNaN(km) && !Double.isInfinite(km) && km >= 0 && km <= 3000000;
    }

    public static void saveDevice(Context context, String address, String name) {
        prefs(context).edit()
                .putString(KEY_DEVICE_ADDRESS, address)
                .putString(KEY_DEVICE_NAME, name)
                .apply();
    }

    public static String deviceAddress(Context context) {
        return prefs(context).getString(KEY_DEVICE_ADDRESS, null);
    }

    public static String deviceName(Context context) {
        String name = prefs(context).getString(KEY_DEVICE_NAME, null);
        return name == null || name.isEmpty() ? "адаптер" : name;
    }

    /**
     * Номер протокола ELM327 для ATSP (0..9, A..C). По умолчанию 3 —
     * ISO 9141-2 (5 baud), родной протокол этой Omega B; если не ответит,
     * подключение само откатится на автоопределение ATSP0.
     */
    public static final String DEFAULT_OBD_PROTOCOL = "3";

    public static String normalizeObdProtocol(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim().toUpperCase(Locale.US);
        if (text.startsWith("A") && text.length() > 1) {
            text = text.substring(1).trim();
        }
        return text.matches("[0-9A-C]") ? text : "";
    }

    public static String obdProtocol(Context context) {
        String stored = normalizeObdProtocol(prefs(context).getString(KEY_OBD_PROTOCOL, ""));
        return stored.isEmpty() ? DEFAULT_OBD_PROTOCOL : stored;
    }

    public static void saveObdProtocol(Context context, String raw) {
        String option = normalizeObdProtocol(raw);
        if (!option.isEmpty()) {
            prefs(context).edit().putString(KEY_OBD_PROTOCOL, option).apply();
        }
    }

    /** VIN автомобиля, сохранённый сканером или введённый вручную; пусто — ещё не задан. */
    public static String vin(Context context) {
        String stored = prefs(context).getString(KEY_VIN, "");
        return stored == null ? "" : stored;
    }

    /** Источник VIN: obd, kwp или manual; пусто — VIN ещё не сохранён. */
    public static String vinSource(Context context) {
        String stored = prefs(context).getString(KEY_VIN_SOURCE, "");
        return stored == null ? "" : stored;
    }

    /** Время последнего сохранения VIN, миллисекунды; 0 — не сохраняли. */
    public static long vinUpdatedAt(Context context) {
        return prefs(context).getLong(KEY_VIN_AT, 0L);
    }

    public static void saveVin(Context context, String vin, String source) {
        if (vin == null) {
            return;
        }
        String normalized = vin.trim().toUpperCase(Locale.US);
        if (normalized.isEmpty()) {
            return;
        }
        String origin = source == null ? VIN_SOURCE_MANUAL : source;
        SharedPreferences.Editor editor = prefs(context).edit()
                .putString(KEY_VIN, normalized)
                .putString(KEY_VIN_SOURCE, origin)
                .putLong(KEY_VIN_AT, System.currentTimeMillis());
        // Подтверждённый сканером VIN больше не перезаписываем автоматом;
        // после ручного значения первое подключение снова попробует 09 02.
        boolean confirmed = VIN_SOURCE_OBD.equals(origin) || VIN_SOURCE_KWP.equals(origin);
        editor.putBoolean(KEY_VIN_AUTO_TRIED, confirmed);
        editor.apply();
    }

    /** Автоматическая попытка чтения VIN при подключении уже была. */
    public static boolean vinAutoTried(Context context) {
        return prefs(context).getBoolean(KEY_VIN_AUTO_TRIED, false);
    }

    public static void markVinAutoTried(Context context) {
        prefs(context).edit().putBoolean(KEY_VIN_AUTO_TRIED, true).apply();
    }

    public static String crashSeen(Context context) {
        String name = prefs(context).getString(KEY_CRASH_SEEN, "");
        return name == null ? "" : name;
    }

    public static void saveCrashSeen(Context context, String name) {
        prefs(context).edit().putString(KEY_CRASH_SEEN, name).apply();
    }

    private static double readDouble(Context context, String key, double fallback,
                                     double min, double max) {
        try {
            float value = prefs(context).getFloat(key, (float) fallback);
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return fallback;
            }
            return clamp(value, min, max);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    private static int readInt(Context context, String key, int fallback, int min, int max) {
        try {
            int value = prefs(context).getInt(key, fallback);
            return (int) clamp(value, min, max);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    private static boolean readBool(Context context, String key, boolean fallback) {
        try {
            return prefs(context).getBoolean(key, fallback);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
