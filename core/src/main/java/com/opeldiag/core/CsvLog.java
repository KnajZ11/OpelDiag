package com.opeldiag.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Чтение CSV-логов OpelDiag. Понимает и новый формат с time_ms,
 * и старый (0.5) с колонкой time в виде HH:mm:ss.
 */
public final class CsvLog {

    public final double[] times;
    public final Map<Sensor, double[]> series;
    public final List<Sensor> present;
    public final double durationSec;

    private CsvLog(double[] times, Map<Sensor, double[]> series, List<Sensor> present) {
        this.times = times;
        this.series = series;
        this.present = present;
        this.durationSec = times.length == 0 ? 0 : times[times.length - 1] - times[0];
    }

    public static CsvLog parse(File file) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }
        }
        if (lines.isEmpty()) {
            return new CsvLog(new double[0], new EnumMap<>(Sensor.class), new ArrayList<>());
        }
        String[] header = lines.get(0).split(",", -1);
        Map<Sensor, Integer> columns = new HashMap<>();
        int timeMsCol = -1;
        int timeTextCol = -1;
        for (int i = 0; i < header.length; i++) {
            String name = header[i].trim().toLowerCase(Locale.US);
            if ("time_ms".equals(name)) {
                timeMsCol = i;
            } else if ("time".equals(name)) {
                timeTextCol = i;
            } else {
                Sensor sensor = Sensor.fromCsvName(name);
                if (sensor != null) {
                    columns.put(sensor, i);
                }
            }
        }

        int rows = lines.size() - 1;
        double[] times = new double[rows];
        List<Sensor> present = new ArrayList<>();
        Map<Sensor, double[]> series = new EnumMap<>(Sensor.class);
        for (Map.Entry<Sensor, Integer> entry : columns.entrySet()) {
            present.add(entry.getKey());
            series.put(entry.getKey(), new double[rows]);
        }
        present.sort((a, b) -> a.ordinal() - b.ordinal());

        long baseMs = -1;
        long baseSecOfDay = -1;
        for (int r = 0; r < rows; r++) {
            String[] parts = lines.get(r + 1).split(",", -1);
            double timeSec;
            if (timeMsCol >= 0 && timeMsCol < parts.length) {
                long ms = parseLong(parts[timeMsCol].trim(), 0);
                if (baseMs < 0) {
                    baseMs = ms;
                }
                timeSec = (ms - baseMs) / 1000.0;
            } else if (timeTextCol >= 0 && timeTextCol < parts.length) {
                long sec = parseTime(parts[timeTextCol].trim());
                if (baseSecOfDay < 0) {
                    baseSecOfDay = sec;
                }
                timeSec = (sec - baseSecOfDay) / 1000.0;
                if (timeSec < 0) {
                    timeSec += 24 * 3600.0;
                }
            } else {
                timeSec = r;
            }
            if (timeSec < 0) {
                timeSec += 24 * 3600.0;
            }
            times[r] = timeSec;

            for (Map.Entry<Sensor, Integer> entry : columns.entrySet()) {
                double[] values = series.get(entry.getKey());
                int col = entry.getValue();
                values[r] = Double.NaN;
                if (col < parts.length) {
                    String text = parts[col].trim();
                    if (!text.isEmpty()) {
                        try {
                            values[r] = Double.parseDouble(text.replace(',', '.'));
                        } catch (NumberFormatException ignored) {
                            values[r] = Double.NaN;
                        }
                    }
                }
            }
        }
        return new CsvLog(times, series, present);
    }

    private static long parseLong(String text, long fallback) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** "HH:mm:ss" или "HH:mm:ss.SSS" → миллисекунды от начала суток. */
    private static long parseTime(String text) {
        String[] hms = text.split(":");
        if (hms.length != 3) {
            return 0;
        }
        try {
            int h = Integer.parseInt(hms[0].trim());
            int m = Integer.parseInt(hms[1].trim());
            double s = Double.parseDouble(hms[2].trim());
            return Math.round((h * 3600.0 + m * 60.0 + s) * 1000.0);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
