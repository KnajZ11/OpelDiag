package com.opeldiag;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Хранилище циклов поездок в формате carscanner driveCycles:
 * Started;Finished;DistanceTotal (km);DistanceICE (km);FuelUsed_L (L);FuelUsed (L);
 * TotalTime (hh:mm:ss);DrivingTime (hh:mm:ss);StandingTime (hh:mm:ss);
 * AvgDrivingSpeed (km/h);AvgFuelConsumption (L/100 km)
 */
public final class DriveCycles {

    public static final String FILE_NAME = "drive_cycles.csv";
    public static final String HEADER = "Started;Finished;DistanceTotal (km);DistanceICE (km);"
            + "FuelUsed_L (L);FuelUsed (L);TotalTime (hh:mm:ss);DrivingTime (hh:mm:ss);"
            + "StandingTime (hh:mm:ss);AvgDrivingSpeed (km/h);AvgFuelConsumption (L/100 km)";
    private static final String DATE_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private DriveCycles() {
    }

    public static File file(Context context) {
        return new File(LogFiles.dir(context), FILE_NAME);
    }

    public static synchronized boolean append(Context context, TripCycle cycle) {
        if (cycle == null) {
            return false;
        }
        try {
            File target = file(context);
            File dir = target.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                return false;
            }
            boolean fresh = !target.exists() || target.length() == 0;
            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(target, true), StandardCharsets.UTF_8)) {
                if (fresh) {
                    writer.write(HEADER);
                    writer.write("\n");
                }
                writer.write(formatLine(cycle));
                writer.write("\n");
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static synchronized List<TripCycle> load(Context context) {
        List<TripCycle> cycles = new ArrayList<>();
        File source = file(context);
        if (!source.isFile()) {
            return cycles;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(source), StandardCharsets.UTF_8))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first && line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                if (first) {
                    first = false;
                    if (line.startsWith("Started")) {
                        continue;
                    }
                }
                TripCycle cycle = parseLine(line);
                if (cycle != null) {
                    cycles.add(cycle);
                }
            }
        } catch (IOException e) {
            return cycles;
        }
        cycles.sort((a, b) -> Long.compare(a.startedMs, b.startedMs));
        return cycles;
    }

    public static String formatLine(TripCycle cycle) {
        SimpleDateFormat format = new SimpleDateFormat(DATE_PATTERN, Locale.US);
        String started = format.format(new Date(cycle.startedMs));
        String finished = format.format(new Date(cycle.finishedMs));
        long total = Math.max(0, cycle.totalMs());
        long driving = Math.max(0, cycle.drivingMs);
        long standing = Math.max(0, total - driving);
        return String.format(Locale.US,
                "%s;%s;%.3f;%.3f;%.3f;%.3f;%s;%s;%s;%.3f;%.3f",
                started, finished, cycle.distanceKm, cycle.distanceKm,
                cycle.fuelL, cycle.fuelL,
                formatDuration(total), formatDuration(driving), formatDuration(standing),
                cycle.avgDrivingSpeed(), cycle.avgConsumption());
    }

    public static TripCycle parseLine(String line) {
        if (line == null || line.trim().isEmpty() || line.startsWith("Started")) {
            return null;
        }
        String[] parts = line.split(";", -1);
        if (parts.length < 11) {
            return null;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat(DATE_PATTERN, Locale.US);
            format.setLenient(false);
            long started = format.parse(parts[0].trim()).getTime();
            long finished = format.parse(parts[1].trim()).getTime();
            double distance = parseDouble(parts[2]);
            double fuel = parseDouble(parts[5]);
            long total = parseDuration(parts[6]);
            long driving = parseDuration(parts[7]);
            long standing = parseDuration(parts[8]);
            long safeDriving = Math.max(0, Math.min(driving, Math.max(0, total)));
            long safeStanding = Math.max(0, standing);
            return new TripCycle(started, finished, distance, fuel, safeDriving, safeStanding);
        } catch (ParseException | NumberFormatException e) {
            return null;
        }
    }

    private static double parseDouble(String text) {
        String value = text.trim().replace(',', '.');
        return value.isEmpty() ? 0 : Double.parseDouble(value);
    }

    private static long parseDuration(String text) {
        String[] parts = text.trim().split(":");
        if (parts.length != 3) {
            return 0;
        }
        int hours = Integer.parseInt(parts[0].trim());
        int minutes = Integer.parseInt(parts[1].trim());
        double seconds = Double.parseDouble(parts[2].trim().replace(',', '.'));
        return Math.round((hours * 3600.0 + minutes * 60.0 + seconds) * 1000.0);
    }

    public static String formatDuration(long durationMs) {
        long totalSeconds = Math.max(0, Math.round(durationMs / 1000.0));
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }
}
