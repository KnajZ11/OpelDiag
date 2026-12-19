package com.opeldiag.core;

import java.util.List;
import java.util.Locale;

/**
 * Каталог параметров, которые реально читаются с этой машины стандартным OBD.
 * VOLTAGE берётся командой ATRV у ELM327, FUEL считается по MAP и RPM.
 */
public enum Sensor {
    RPM("rpm", "Обороты", "Обороты", "об/мин", 0x0C, 0, 8000, 0, 0),
    SPEED("speed", "Скорость", "Скорость", "км/ч", 0x0D, 0, 240, 0, 0),
    COOLANT("coolant", "Температура ОЖ", "ОЖ", "°C", 0x05, -40, 215, 1, 0),
    INTAKE("air", "Температура воздуха", "Воздух", "°C", 0x0F, -40, 115, 1, 0),
    MAP("map", "Давление во впуске", "MAP", "кПа", 0x0B, 0, 255, 1, 0),
    LOAD("load", "Нагрузка двигателя", "Нагрузка", "%", 0x04, 0, 100, 1, 1),
    THROTTLE("throttle", "Положение дросселя", "Дроссель", "%", 0x11, 0, 100, 2, 1),
    VOLTAGE("voltage", "Напряжение бортсети", "Напряж.", "В", -1, 0, 20, 3, 1),
    FUEL("fuel", "Расход (оценка)", "Расход", "л/ч", -1, 0, 50, 3, 1);

    public final String csvName;
    public final String label;
    public final String shortLabel;
    public final String unit;
    public final int pid;
    public final double min;
    public final double max;
    public final int priority;
    public final int decimals;

    Sensor(String csvName, String label, String shortLabel, String unit, int pid,
           double min, double max, int priority, int decimals) {
        this.csvName = csvName;
        this.label = label;
        this.shortLabel = shortLabel;
        this.unit = unit;
        this.pid = pid;
        this.min = min;
        this.max = max;
        this.priority = priority;
        this.decimals = decimals;
    }

    /** PID читается командой 01xx (не ATRV и не расчётный). */
    public boolean isQueryable() {
        return pid >= 0;
    }

    /** Команда опроса для ELM327; для ATRV и FUEL не используется. */
    public String command() {
        return String.format(Locale.US, "01%02X", pid);
    }

    /** Сколько байт данных нужно после PID. */
    public int bytesNeeded() {
        switch (this) {
            case RPM:
                return 2;
            case VOLTAGE:
            case FUEL:
                return 0;
            default:
                return 1;
        }
    }

    /** Значение из байтов после PID. null, если данных мало или параметр составной. */
    public Double decode(List<Integer> bytes) {
        if (bytes == null || bytes.size() < bytesNeeded() || bytesNeeded() == 0) {
            return null;
        }
        int a = bytes.get(0);
        switch (this) {
            case RPM:
                return (a * 256 + bytes.get(1)) / 4.0;
            case SPEED:
                return (double) a;
            case COOLANT:
            case INTAKE:
                return a - 40.0;
            case MAP:
                return (double) a;
            case LOAD:
            case THROTTLE:
                return a * 100.0 / 255.0;
            default:
                return null;
        }
    }

    public static Sensor fromCsvName(String name) {
        if (name == null) {
            return null;
        }
        switch (name) {
            case "rpm":
                return RPM;
            case "speed":
            case "speed_kmh":
                return SPEED;
            case "coolant":
            case "coolant_c":
                return COOLANT;
            case "air":
            case "air_c":
                return INTAKE;
            case "map":
            case "map_kpa":
                return MAP;
            case "load":
            case "load_pct":
                return LOAD;
            case "throttle":
            case "throttle_pct":
                return THROTTLE;
            case "voltage":
                return VOLTAGE;
            case "fuel":
            case "fuel_lph":
                return FUEL;
            default:
                return null;
        }
    }
}
