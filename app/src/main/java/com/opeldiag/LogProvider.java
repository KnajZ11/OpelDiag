package com.opeldiag;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Открывает CSV-логи по content:// URI, чтобы кнопка «Поделиться» могла
 * отдать файл в Telegram или другой мессенджер без FileUriExposedException.
 * Доступ только на чтение и только к файлам в папке logs.
 */
public class LogProvider extends ContentProvider {

    public static final String AUTHORITY = "com.opeldiag.logs";

    public static Uri uriFor(File file) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(file.getName())
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return "text/csv";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || !name.matches("[A-Za-z0-9._-]+")) {
            throw new FileNotFoundException("недопустимое имя файла");
        }

        Context context = getContext();
        if (context == null) {
            throw new FileNotFoundException("нет контекста");
        }

        File externalDir = context.getExternalFilesDir("logs");
        File internalDir = new File(context.getFilesDir(), "logs");
        File[] candidates = externalDir == null
                ? new File[]{new File(internalDir, name)}
                : new File[]{new File(externalDir, name), new File(internalDir, name)};
        for (File file : candidates) {
            if (file.isFile()) {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            }
        }
        throw new FileNotFoundException(name);
    }
}
