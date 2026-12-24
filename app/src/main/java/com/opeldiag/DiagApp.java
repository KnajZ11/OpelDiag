package com.opeldiag;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/**
 * Стартовая точка приложения: включает собственный журнал, перехватывает
 * необработанные ошибки и закрывает общее Bluetooth-соединение, когда
 * приложение уходит в фон.
 */
public class DiagApp extends Application {

    private int startedActivities;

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
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
                startedActivities++;
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (startedActivities > 0) {
                    startedActivities--;
                }
                if (startedActivities == 0
                        && !TripTracker.get().isRecording()
                        && !TripService.isRunning()) {
                    // Приложение ушло в фон: не держим Bluetooth-сокет.
                    // Во время записи поездки соединение остаётся у TripService.
                    ObdLink.closeShared();
                }
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
        AppLog.i("app", "перехват сбоев включён");
    }
}
