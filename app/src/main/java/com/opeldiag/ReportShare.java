package com.opeldiag;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;

/** Собирает отчёт и открывает системный выбор «куда отправить». */
public final class ReportShare {

    private ReportShare() {
    }

    public static void share(Activity activity) {
        File report;
        try {
            report = AppLog.buildReport(activity);
        } catch (RuntimeException e) {
            AppLog.e("report", "не удалось собрать отчёт", e);
            Toast.makeText(activity, "Не удалось собрать отчёт: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return;
        }
        Uri uri = DiagProvider.uriFor(report);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "OpelDiag — отчёт " + AppLog.version(activity));
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_TEXT, "Отчёт OpelDiag " + AppLog.version(activity)
                + " — файл во вложении.");
        send.setClipData(ClipData.newRawUri(report.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        AppLog.i("report", "отчёт собран: " + report.getName()
                + " (" + report.length() + " байт)");
        activity.startActivity(Intent.createChooser(send, "Куда отправить отчёт"));
    }
}
