package com.opeldiag;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

/**
 * Фоновая запись поездки: пока она включена, опрос адаптера идёт даже при
 * свёрнутом приложении или переходе в другое окно. Сервис держит foreground-
 * уведомление, wake lock и сам переподключается после обрыва связи.
 */
public class TripService extends Service {

    public static final String ACTION_START = "com.opeldiag.action.TRIP_START";
    public static final String ACTION_STOP = "com.opeldiag.action.TRIP_STOP";

    private static final String CHANNEL_ID = "trip_recording";
    private static final int NOTIFY_ID = 4301;
    private static final long RECONNECT_DELAY_MS = 6000L;

    private static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ObdLink link;
    private PowerManager.WakeLock wakeLock;
    private boolean started;

    private final Runnable reconnect = new Runnable() {
        @Override
        public void run() {
            if (!running || !TripTracker.get().isRecording()) {
                return;
            }
            startPolling();
        }
    };

    private final ObdLink.PollListener listener = new ObdLink.PollListener() {
        @Override
        public void onValue(Sensor sensor, double value, long timeMs) {
            // всё считается по полному снимку в onCycle
        }

        @Override
        public void onCycle(Snapshot snapshot) {
            TripTracker.get().onSnapshot(getApplicationContext(), snapshot);
        }

        @Override
        public void onError(String message) {
            AppLog.e("trip", "фоновая запись: ошибка опроса: " + message);
            if (running && TripTracker.get().isRecording()) {
                handler.removeCallbacks(reconnect);
                handler.postDelayed(reconnect, RECONNECT_DELAY_MS);
            }
        }
    };

    public static boolean isRunning() {
        return running;
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, TripService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, TripService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createChannel();
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        if (power != null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OpelDiag:trip");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopTrip();
            return START_NOT_STICKY;
        }
        if (!started) {
            started = true;
            try {
                Notification notification = buildNotification();
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIFY_ID, notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
                } else {
                    startForeground(NOTIFY_ID, notification);
                }
            } catch (RuntimeException e) {
                AppLog.e("trip", "не удалось выйти в фон: " + e.getMessage());
            }
            if (wakeLock != null) {
                wakeLock.acquire();
            }
        }
        if (TripTracker.get().isRecording()) {
            startPolling();
        } else {
            stopForegroundCompat();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void startPolling() {
        if (!TripTracker.get().isRecording()) {
            return;
        }
        if (link == null) {
            link = ObdLink.shared(this);
        }
        link.startPolling(listener);
    }

    private void stopTrip() {
        if (TripTracker.get().isRecording()) {
            TripTracker.get().stop(getApplicationContext());
            TripTracker.get().persistAverages(getApplicationContext());
            AppLog.i("trip", "поездка остановлена из уведомления");
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(reconnect);
        if (link != null) {
            link.stopPolling();
            link = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        stopForegroundCompat();
        AppLog.i("trip", "фоновая запись остановлена");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void stopForegroundCompat() {
        if (started) {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } catch (RuntimeException e) {
                AppLog.w("trip", "stopForeground: " + e.getMessage());
            }
            started = false;
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                "Запись поездки", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Фоновый опрос адаптера во время записи поездки");
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, TripActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, TripService.class).setAction(ACTION_STOP);
        PendingIntent stopAction = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(R.drawable.ic_route)
                .setContentTitle("OpelDiag — запись поездки")
                .setContentText("Опрос адаптера идёт в фоне")
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(content)
                .addAction(0, "Завершить", stopAction);
        return builder.build();
    }
}
