package com.opeldiag;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;

/** Отправка CSV-лога через системное «Поделиться» (Telegram, почта и т.п.). */
public final class LogShare {

    private LogShare() {
    }

    public static void share(Activity activity, File file) {
        if (file == null || !file.exists()) {
            Toast.makeText(activity,
                    "Логов нет — сначала запиши лог кнопкой «Запись лога»",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/csv");
        Uri uri = LogProvider.uriFor(file);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, file.getName());
        send.setClipData(ClipData.newRawUri(file.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        AppLog.i("logs", "отдаю файл: " + file.getName());
        activity.startActivity(Intent.createChooser(send, "Куда отправить лог"));
    }
}
