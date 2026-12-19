package com.opeldiag;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Где лежат CSV-логи и как их найти. */
public final class LogFiles {

    private LogFiles() {
    }

    public static File dir(Context context) {
        File external = context.getExternalFilesDir("logs");
        return external != null ? external : new File(context.getFilesDir(), "logs");
    }

    public static List<File> list(Context context) {
        File dir = dir(context);
        File[] files = dir.listFiles((d, name) -> name.startsWith("log-") && name.endsWith(".csv"));
        List<File> result = new ArrayList<>();
        if (files != null) {
            result.addAll(Arrays.asList(files));
        }
        result.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return result;
    }

    public static File latest(Context context) {
        List<File> files = list(context);
        return files.isEmpty() ? null : files.get(0);
    }
}
