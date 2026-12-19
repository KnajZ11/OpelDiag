package com.opeldiag;

import android.content.Context;

import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Потоковая запись снимков в CSV: time_ms,time,rpm,... */
public final class CsvRecorder {

    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private PrintWriter out;
    private File file;

    public File start(Context context) throws IOException {
        File dir = LogFiles.dir(context);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("не смогла создать папку " + dir);
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        file = new File(dir, "log-" + stamp + ".csv");
        out = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8));
        StringBuilder header = new StringBuilder("time_ms,time");
        for (Sensor sensor : Sensor.values()) {
            header.append(',').append(sensor.csvName);
        }
        out.println(header);
        out.flush();
        return file;
    }

    public File file() {
        return file;
    }

    public synchronized void write(Snapshot snapshot) {
        if (out == null) {
            return;
        }
        StringBuilder row = new StringBuilder();
        row.append(snapshot.timeMs).append(',').append(clock.format(new Date(snapshot.timeMs)));
        for (Sensor sensor : Sensor.values()) {
            row.append(',');
            Double value = snapshot.get(sensor);
            if (value != null && !Double.isNaN(value)) {
                row.append(String.format(Locale.US, "%.2f", value));
            }
        }
        out.println(row);
        out.flush();
    }

    public synchronized void close() {
        if (out != null) {
            out.close();
            out = null;
        }
    }
}
