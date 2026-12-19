package com.opeldiag;

import android.app.Application;

/**
 * Стартовая точка приложения: включает собственный журнал и перехватывает
 * необработанные ошибки, чтобы после сбоя остался отчёт со стеком.
 */
public class DiagApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppLog.init(this);

        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                AppLog.e("crash", "необработанная ошибка в потоке " + thread.getName(), error);
                AppLog.writeCrash(getApplicationContext(), error);
            } catch (Throwable ignored) {
                // Сохранить отчёт важнее, но падать дальше всё равно нужно.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
        AppLog.i("app", "перехват сбоев включён");
    }
}
