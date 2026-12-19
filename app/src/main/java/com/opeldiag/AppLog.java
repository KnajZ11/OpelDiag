package com.opeldiag;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Собственный журнал работы приложения: запуск, подключение, ошибки, сбои.
 *
 * Пишется в files/diagnostics/app.log и переживает перезапуск. При падении
 * создаётся crash-*.txt со стеком. Кнопка «Отправить отчёт» собирает
 * report-latest.txt: шапка, последний сбой и хвост журнала.
 *
 * Пишем синхронно: строк немного, а потерять последнюю строку перед сбоем
 * хуже, чем подождать несколько миллисекунд.
 */
public final class AppLog {

    private static final String TAG = "OpelDiag";
    private static final String DIR = "diagnostics";
    private static final String LOG_FILE = "app.log";
    private static final String OLD_LOG_FILE = "app.1.log";
    private static final String REPORT_FILE = "report-latest.txt";
    private static final long MAX_BYTES = 400_000L;
    private static final int KEEP_CRASHES = 5;
    private static final Object LOCK = new Object();
    private static final SimpleDateFormat STAMP =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat FILE_STAMP =
            new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);

    private static Context appContext;
    private static boolean initialized;
    private static volatile String lastError = "";

    private AppLog() {
    }

    public static void init(Context context) {
        appContext = context.getApplicationContext();
        File dir = dir(appContext);
        if (!dir.exists() && !dir.mkdirs()) {
            Log.w(TAG, "не удалось создать папку диагностики");
        }
        if (initialized) {
            return;
        }
        initialized = true;
        i("app", "===== запуск OpelDiag " + version(appContext) + " =====");
        i("app", "телефон: " + Build.MANUFACTURER + " " + Build.MODEL
                + " · Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        String address = Settings.deviceAddress(appContext);
        i("app", "адаптер: " + Settings.deviceName(appContext) + " · "
                + (address == null ? "не выбран" : address));
        i("app", "режим: " + (Settings.demo(appContext) ? "демо" : "обычный"));
    }

    public static String version(Context context) {
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    public static File dir(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), DIR);
    }

    public static File file(Context context) {
        return new File(dir(context), LOG_FILE);
    }

    public static void i(String tag, String message) {
        write("I", tag, message, null);
    }

    public static void w(String tag, String message) {
        write("W", tag, message, null);
    }

    public static void e(String tag, String message) {
        write("E", tag, message, null);
    }

    public static void e(String tag, String message, Throwable error) {
        write("E", tag, message, error);
    }

    public static String lastError() {
        return lastError;
    }

    private static void write(String level, String tag, String message, Throwable error) {
        String text = message == null ? "" : message;
        if (error != null) {
            text = text + "\n" + stackTrace(error);
        }
        if ("E".equals(level)) {
            lastError = stamp() + " " + text;
            Log.e(TAG, tag + ": " + text, error);
        } else if ("W".equals(level)) {
            Log.w(TAG, tag + ": " + text);
        } else {
            Log.i(TAG, tag + ": " + text);
        }

        Context context = appContext;
        if (context == null) {
            return;
        }
        synchronized (LOCK) {
            File file = file(context);
            if (file.length() > MAX_BYTES) {
                rotate(context);
            }
            String line = stamp() + " " + level + "/" + tag + "  " + text + "\n";
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                Log.w(TAG, "не удалось записать журнал: " + e.getMessage());
            }
        }
    }

    private static void rotate(Context context) {
        File current = file(context);
        File old = new File(dir(context), OLD_LOG_FILE);
        if (old.exists() && !old.delete()) {
            Log.w(TAG, "старый журнал не удалён");
        }
        if (current.exists() && !current.renameTo(old)) {
            Log.w(TAG, "журнал не переименован");
        }
    }

    public static String tail(Context context, int maxLines) {
        File file = file(context);
        if (!file.isFile()) {
            return "(журнал пуст)";
        }
        List<String> lines = readLines(file, maxLines);
        if (lines.isEmpty()) {
            return "(журнал пуст)";
        }
        StringBuilder text = new StringBuilder();
        for (String line : lines) {
            text.append(line).append('\n');
        }
        return text.toString();
    }

    public static File latestCrash(Context context) {
        File[] files = dir(context).listFiles((directory, name) ->
                name.startsWith("crash-") && name.endsWith(".txt"));
        if (files == null || files.length == 0) {
            return null;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        return files[0];
    }

    public static File writeCrash(Context context, Throwable error) {
        Context app = context.getApplicationContext();
        File file = new File(dir(app), "crash-" + fileStamp() + ".txt");
        StringBuilder text = new StringBuilder();
        text.append("OpelDiag ").append(version(app)).append(" — сбой\n");
        text.append("Время: ").append(stamp()).append('\n');
        text.append("Телефон: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        text.append("Поток: ").append(Thread.currentThread().getName()).append("\n\n");
        text.append(stackTrace(error)).append("\n\n");
        text.append("--- последние строки журнала ---\n");
        text.append(tail(app, 80));
        writeFile(file, text.toString());
        pruneCrashes(app);
        return file;
    }

    public static File buildReport(Context context) {
        Context app = context.getApplicationContext();
        File report = new File(dir(app), REPORT_FILE);
        StringBuilder text = new StringBuilder();
        text.append("OpelDiag — отчёт о работе\n");
        text.append("Время: ").append(stamp()).append('\n');
        text.append("Версия: ").append(version(app)).append('\n');
        text.append("Телефон: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        String address = Settings.deviceAddress(app);
        text.append("Адаптер: ").append(Settings.deviceName(app)).append(" · ")
                .append(address == null ? "не выбран" : address).append('\n');
        text.append("Режим: ");
        text.append(Settings.demo(app) ? "демо" : "обычный");
        text.append('\n');
        LinkStatus.Snapshot state = LinkStatus.get();
        text.append("Связь: ").append(state.label()).append(" — ")
                .append(state.fullDetail()).append('\n');
        text.append("Последняя ошибка: ")
                .append(lastError.isEmpty() ? "нет" : lastError).append('\n');

        File crash = latestCrash(app);
        if (crash != null) {
            text.append("\n--- последний сбой: ").append(crash.getName()).append(" ---\n");
            text.append(readFile(crash, 200)).append('\n');
        }
        text.append("\n--- журнал (последние 300 строк) ---\n");
        text.append(tail(app, 300));
        writeFile(report, text.toString());
        return report;
    }

    public static boolean hasUnseenCrash(Context context) {
        File crash = latestCrash(context);
        return crash != null && !crash.getName().equals(Settings.crashSeen(context));
    }

    public static void markCrashesSeen(Context context) {
        File crash = latestCrash(context);
        if (crash != null) {
            Settings.saveCrashSeen(context, crash.getName());
        }
    }

    public static void clear(Context context) {
        File dir = dir(context);
        delete(new File(dir, LOG_FILE));
        delete(new File(dir, OLD_LOG_FILE));
        delete(new File(dir, REPORT_FILE));
        File[] crashes = dir.listFiles((directory, name) ->
                name.startsWith("crash-") && name.endsWith(".txt"));
        if (crashes != null) {
            for (File crash : crashes) {
                delete(crash);
            }
        }
        lastError = "";
    }

    private static void pruneCrashes(Context context) {
        File[] files = dir(context).listFiles((directory, name) ->
                name.startsWith("crash-") && name.endsWith(".txt"));
        if (files == null || files.length <= KEEP_CRASHES) {
            return;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = KEEP_CRASHES; i < files.length; i++) {
            delete(files[i]);
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "не удалось удалить " + file.getName());
        }
    }

    private static List<String> readLines(File file, int maxLines) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        } catch (IOException e) {
            lines.add("(ошибка чтения журнала: " + e.getMessage() + ")");
            return lines;
        }
        if (lines.size() <= maxLines) {
            return lines;
        }
        return new ArrayList<>(lines.subList(lines.size() - maxLines, lines.size()));
    }

    private static String readFile(File file, int maxLines) {
        StringBuilder text = new StringBuilder();
        for (String line : readLines(file, maxLines)) {
            text.append(line).append('\n');
        }
        return text.toString();
    }

    private static void writeFile(File file, String text) {
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "не удалось записать " + file.getName() + ": " + e.getMessage());
        }
    }

    private static String stamp() {
        synchronized (STAMP) {
            return STAMP.format(new Date());
        }
    }

    private static String fileStamp() {
        synchronized (FILE_STAMP) {
            return FILE_STAMP.format(new Date());
        }
    }

    private static String stackTrace(Throwable error) {
        if (error == null) {
            return "";
        }
        StringWriter writer = new StringWriter();
        PrintWriter printer = new PrintWriter(writer);
        error.printStackTrace(printer);
        printer.flush();
        return writer.toString();
    }
}
