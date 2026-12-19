package com.opeldiag.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Красные зоны для живых показателей. Это пороги предупреждения для этой машины,
 * а не заводская аварийная защита: обороты выше рабочей зоны, перегрев ОЖ,
 * выход напряжения бортсети за 11.5–15.0 В, избыточный наддув, горячий впуск.
 */
public final class Alerts {

    public static final double RPM_REDLINE = 4500;
    public static final double COOLANT_MAX = 105;
    public static final double VOLTAGE_MIN = 11.5;
    public static final double VOLTAGE_MAX = 15.0;
    public static final double MAP_MAX = 220;
    public static final double INTAKE_MAX = 70;

    private Alerts() {
    }

    /** Текст тревоги для одного датчика или null, если значение в норме. */
    public static String warningFor(Sensor sensor, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return null;
        }
        switch (sensor) {
            case RPM:
                if (value > RPM_REDLINE) {
                    return "Обороты в красной зоне: " + String.format(Locale.US, "%.0f", value) + " об/мин";
                }
                break;
            case COOLANT:
                if (value >= COOLANT_MAX) {
                    return "Перегрев ОЖ: " + String.format(Locale.US, "%.1f", value) + " °C";
                }
                break;
            case VOLTAGE:
                if (value < VOLTAGE_MIN) {
                    return "Низкое напряжение: " + String.format(Locale.US, "%.1f", value) + " В";
                }
                if (value > VOLTAGE_MAX) {
                    return "Высокое напряжение: " + String.format(Locale.US, "%.1f", value) + " В";
                }
                break;
            case MAP:
                if (value > MAP_MAX) {
                    return "Наддув выше нормы: " + String.format(Locale.US, "%.0f", value) + " кПа";
                }
                break;
            case INTAKE:
                if (value >= INTAKE_MAX) {
                    return "Горячий воздух на впуске: " + String.format(Locale.US, "%.1f", value) + " °C";
                }
                break;
            default:
                break;
        }
        return null;
    }

    public static boolean isCritical(Sensor sensor, double value) {
        return warningFor(sensor, value) != null;
    }

    /** Все активные предупреждения снимка через разделитель; пустая строка — норма. */
    public static String activeWarnings(Snapshot snapshot) {
        if (snapshot == null) {
            return "";
        }
        List<String> warnings = new ArrayList<>();
        for (Sensor sensor : Sensor.values()) {
            Double value = snapshot.get(sensor);
            if (value != null) {
                String warning = warningFor(sensor, value);
                if (warning != null) {
                    warnings.add(warning);
                }
            }
        }
        StringBuilder text = new StringBuilder();
        for (String warning : warnings) {
            if (text.length() > 0) {
                text.append("  •  ");
            }
            text.append(warning);
        }
        return text.toString();
    }

    /** Тревога по снимку для одного датчика (для подсветки строк/плиток). */
    public static boolean isCritical(Snapshot snapshot, Sensor sensor) {
        if (snapshot == null) {
            return false;
        }
        Double value = snapshot.get(sensor);
        return value != null && isCritical(sensor, value);
    }
}
