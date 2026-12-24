package com.opeldiag;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.opeldiag.core.Alerts;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.io.IOException;
import java.util.Locale;

/**
 * Полноценная вкладка «Поездка»: большая приборная панель (скорость в центре,
 * вокруг шкалы и цифры, мини-график), запись циклов для статистики и
 * инструменты калибровки/разгона ниже. Запись общая для всех экранов с живым
 * опросом через TripTracker.
 */
public class TripActivity extends BaseActivity {

    private static final long RECONNECT_DELAY_MS = 6000;
    private static final int REQUEST_LOCATION = 4110;
    private static final int REQUEST_NOTIFICATIONS = 4111;
    private static final float SLOPE_STEP_METERS = 15f;

    private boolean resumed;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable reconnectTask = new Runnable() {
        @Override
        public void run() {
            if (!recording || isFinishing() || isDestroyed()) {
                return;
            }
            if (link == null) {
                startLink();
            }
            status.setText("подключение…");
        }
    };

    /** Пока запись идёт, опросом владеет TripService, экран только читает снимок. */
    private final Runnable uiTicker = new Runnable() {
        @Override
        public void run() {
            if (!resumed) {
                return;
            }
            boolean nowRecording = TripTracker.get().isRecording();
            if (recording != nowRecording) {
                recording = nowRecording;
                updateTripToggle();
                if (!recording) {
                    ui.removeCallbacks(this);
                    ui.removeCallbacks(restartLive);
                    ui.postDelayed(restartLive, 400);
                    refreshUi();
                    return;
                }
            }
            if (!recording) {
                return;
            }
            Snapshot last = TripTracker.get().lastSnapshot();
            if (last != null) {
                panel.setLive(last);
                Ui.showWarning(warningView, Alerts.activeWarnings(last));
                status.setText("запись поездки"
                        + " • " + LinkStatus.get().label()
                        + " • " + android.text.format.DateFormat.format("HH:mm:ss", last.timeMs));
            } else {
                status.setText("запись поездки • подключение…");
            }
            refreshUi();
            ui.postDelayed(this, 500);
        }
    };

    /** После остановки фонового сервиса возвращает живой опрос на экране. */
    private final Runnable restartLive = new Runnable() {
        @Override
        public void run() {
            if (!resumed || recording) {
                return;
            }
            if (TripService.isRunning()) {
                ui.postDelayed(this, 200);
                return;
            }
            startLink();
        }
    };

    private ObdLink link;
    private int linkGeneration;
    private TextView status;
    private TextView warningView;
    private TextView accelView;
    private Button tripToggleButton;
    private DrivePanelView panel;
    private EditText odoField;
    private TextView odoInfo;
    private TextView scannerOdo;
    private boolean scanningOdo;
    private volatile boolean recording;

    private LocationManager locationManager;
    private Location lastGps;
    private Location slopeAnchor;
    private float gpsSpeedKmh = Float.NaN;
    private float gpsAltitudeM = Float.NaN;
    private float gpsSlopePercent = Float.NaN;
    private boolean locationAsked;

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            handleLocation(location);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        recording = TripTracker.get().isRecording();
        setTitle("Поездка");
        setContentView(buildLayout());
        updateTripToggle();
        Snapshot last = TripTracker.get().lastSnapshot();
        if (last != null) {
            panel.setLive(last);
        }
        refreshUi();
    }

    private LinearLayout buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        warningView = Ui.warningBanner(this);
        LinearLayout.LayoutParams warningParams = Ui.matchWrap();
        warningParams.setMargins(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), 0);
        root.addView(warningView, warningParams);

        final int topPad = Ui.dp(this, 6);
        final int sidePad = Ui.dp(this, 12);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(sidePad, topPad, sidePad, Ui.dp(this, 24));

        panel = new DrivePanelView(this);
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 500));
        content.addView(panel, panelParams);

        // Управление и калибровка — под основной панелью, в прокрутке.
        status = Ui.status(this);
        status.setText(Settings.demo(this) ? "демо-режим" : "подключение…");
        content.addView(status, Ui.matchWrap());

        LinearLayout recordRow = new LinearLayout(this);
        recordRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams recordParams = Ui.matchWrap();
        recordParams.topMargin = Ui.dp(this, 4);
        tripToggleButton = Ui.primaryButton(this, "Начать поездку", v -> toggleTripRecording());
        Button statsButton = Ui.button(this, "Статистика",
                v -> startActivity(new Intent(this, TripStatsActivity.class)));
        recordRow.addView(tripToggleButton, actionParams(true));
        recordRow.addView(statsButton, actionParams(false));
        content.addView(recordRow, recordParams);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(Ui.smallButton(this, "Сбросить поездку", v -> resetTripWithOdo()),
                Ui.smallParams(this));
        buttons.addView(Ui.smallButton(this, "Сброс замеров", v -> {
            TripTracker.get().resetAccel();
            refreshUi();
        }), Ui.smallParams(this));
        content.addView(buttons, Ui.matchWrap());

        // Первый экран: панель ровно на видимую высоту, остальное — прокруткой.
        scroll.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                                          oldRight, oldBottom) -> {
            int viewportHeight = bottom - top;
            if (viewportHeight <= 0 || panel == null) {
                return;
            }
            int targetHeight = Math.max(Ui.dp(this, 300), viewportHeight - topPad);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panel.getLayoutParams();
            if (lp.height != targetHeight) {
                lp.height = targetHeight;
                panel.setLayoutParams(lp);
            }
        });

        addSectionTitle(content, "Пробег для калибровки", 14);
        LinearLayout odoCard = new LinearLayout(this);
        odoCard.setOrientation(LinearLayout.VERTICAL);
        odoCard.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        odoCard.setBackground(Ui.card(this, 16, Ui.SURFACE, Ui.STROKE));

        TextView odoHint = Ui.text(this,
                "Одометр через стандартный OBD не читается: введи стартовый пробег с панели "
                        + "приборов и нажми «Запомнить пробег» (или «Сбросить поездку» / «Начать поездку»). "
                        + "Строка «Сейчас» дальше растёт сама по пути, который считается по скорости (PID 0D).",
                11.5f, Ui.MUTED);
        odoHint.setLineSpacing(Ui.dp(this, 2), 1f);
        odoCard.addView(odoHint, Ui.matchWrap());

        double savedOdo = Settings.odoLastKm(this);
        if (savedOdo < 0) {
            savedOdo = Settings.odoStartKm(this);
        }
        odoField = Ui.numberInput(this, savedOdo >= 0 ? formatOdo(savedOdo) : null, 1);
        odoField.setHint("например 245300");
        LinearLayout.LayoutParams odoParams = Ui.matchWrap();
        odoParams.topMargin = Ui.dp(this, 8);
        odoCard.addView(odoField, odoParams);

        LinearLayout odoButtons = new LinearLayout(this);
        odoButtons.setOrientation(LinearLayout.HORIZONTAL);
        odoButtons.addView(Ui.smallButton(this, "Запомнить пробег", v -> saveOdoManual()),
                Ui.smallParams(this));
        odoButtons.addView(Ui.smallButton(this, "Взять со сканера", v -> requestScannerOdometer()),
                Ui.smallParams(this));
        odoCard.addView(odoButtons, Ui.matchWrap());

        odoInfo = Ui.text(this, "", 12, Ui.TEXT);
        odoInfo.setLineSpacing(Ui.dp(this, 3), 1f);
        odoInfo.setPadding(0, Ui.dp(this, 10), 0, 0);
        odoCard.addView(odoInfo, Ui.matchWrap());

        scannerOdo = Ui.text(this, "Стандартный OBD не отдаёт одометр. Кнопка «Взять со сканера» "
                + "проверит счётчики PID 31 (с момента сброса кодов) и PID 21 (при горящей лампе MIL).",
                11.5f, Ui.MUTED);
        scannerOdo.setLineSpacing(Ui.dp(this, 2), 1f);
        scannerOdo.setPadding(0, Ui.dp(this, 8), 0, 0);
        odoCard.addView(scannerOdo, Ui.matchWrap());
        content.addView(odoCard, Ui.matchWrap());

        odoField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateOdoUi();
            }
        });

        addSectionTitle(content, "Разгон по OBD-скорости", 18);
        accelView = Ui.text(this, "", 14.5f, Ui.TEXT);
        accelView.setLineSpacing(Ui.dp(this, 5), 1f);
        accelView.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        accelView.setBackground(Ui.card(this, 16, Ui.SURFACE, Ui.STROKE));
        content.addView(accelView, Ui.matchWrap());

        TextView note = Ui.text(this, "Показатели копятся сразу, пока открыт экран с опросом; "
                + "«Начать поездку» дополнительно не даёт экрану гаснуть и сохраняет цикл в статистику. "
                + "Запись продолжается и на вкладках «Показатели», «Панель», «Графики». Остановка с "
                + "выключением двигателя до 15 минут остаётся в той же поездке; дольше — новый цикл. "
                + "Одометр через стандартный OBD не читается: «Пробег» вводится вручную, PID 31 "
                + "проверяется кнопкой. Путь и расход считаются по скорости (PID 0D) и MAP; расход — "
                + "оценка, поправки город/трасса в настройках.", 11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private LinearLayout.LayoutParams actionParams(boolean left) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 48), 1f);
        int m = Ui.dp(this, 4);
        params.setMargins(left ? 0 : m, 0, left ? m : 0, 0);
        return params;
    }

    private void addSectionTitle(LinearLayout content, String text, int topDp) {
        TextView title = Ui.caption(this, text);
        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.topMargin = Ui.dp(this, topDp);
        params.bottomMargin = Ui.dp(this, 6);
        params.leftMargin = Ui.dp(this, 4);
        content.addView(title, params);
    }

    private void refreshUi() {
        TripTracker tracker = TripTracker.get();
        double distance = tracker.distanceKm();
        double elapsed = tracker.elapsedSec();
        double drivingSec = tracker.drivingMs() / 1000.0;
        double standingSec = tracker.standingSec();
        double avg = tracker.avgSpeed();
        double fuel = tracker.fuelL();
        double avgCons = tracker.avgConsumption();
        panel.setTrip(distance, elapsed, drivingSec, standingSec, fuel, avgCons, avg,
                tracker.instantFuelLph(), tracker.instantConsumption(), recording);
        accelView.setText(tracker.accelerationText());
        updateOdoUi();
    }

    private double parseOdoField() {
        if (odoField == null) {
            return -1;
        }
        String text = odoField.getText().toString().trim().replace(" ", "").replace(',', '.');
        if (text.isEmpty()) {
            return -1;
        }
        try {
            double value = Double.parseDouble(text);
            return value >= 0 && value <= 3000000 ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String formatOdo(double km) {
        if (Math.abs(km - Math.rint(km)) < 0.05) {
            return String.format(Locale.US, "%.0f", km);
        }
        return String.format(Locale.US, "%.1f", km);
    }

    private void updateOdoUi() {
        if (odoInfo == null) {
            return;
        }
        double start = Settings.odoStartKm(this);
        double typed = parseOdoField();
        double liveKm = TripTracker.get().distanceKm();
        double base = start >= 0 ? start : typed;
        StringBuilder text = new StringBuilder();
        if (base >= 0) {
            text.append("Старт: ").append(formatOdo(base)).append(" км");
        } else {
            text.append("Старт не задан: введи пробег и нажми «Запомнить пробег», «Сбросить поездку» "
                    + "или «Начать поездку»");
        }
        if (base >= 0) {
            text.append("\nСейчас: ").append(formatOdo(base + liveKm)).append(" км");
        }
        text.append("\nПройдено по сканеру (PID 0D): ")
                .append(String.format(Locale.US, "%.1f", liveKm))
                .append(" км");
        if (typed >= 0 && start >= 0 && Math.abs(typed - start) >= 0.05) {
            text.append("\nВ поле другое значение: ").append(formatOdo(typed)).append(" км");
        }
        odoInfo.setText(text.toString());
    }

    private void resetTripWithOdo() {
        double odo = parseOdoField();
        TripTracker.get().resetTrip(getApplicationContext());
        if (odo >= 0) {
            Settings.saveOdoStart(this, odo);
            Settings.saveOdoLast(this, odo);
            Toast.makeText(this, "Поездка сброшена, старт пробега: " + formatOdo(odo) + " км",
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Поездка сброшена. Пробег не распознан — введи число, например 245300",
                    Toast.LENGTH_LONG).show();
        }
        refreshUi();
    }

    private void toggleTripRecording() {
        if (recording) {
            stopTripRecording();
        } else {
            startTripRecording();
        }
    }

    private void startTripRecording() {
        double odo = parseOdoField();
        TripTracker.get().start();
        recording = true;
        AppLog.i("trip", "старт записи поездки, старт пробега: " + formatOdo(odo));
        if (odo >= 0) {
            Settings.saveOdoStart(this, odo);
            Settings.saveOdoLast(this, odo);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ui.removeCallbacks(reconnectTask);
        ui.removeCallbacks(restartLive);
        if (link != null) {
            link.stopPolling();
            link = null;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
        }
        TripService.start(this);
        ui.removeCallbacks(uiTicker);
        ui.post(uiTicker);
        status.setText("запись поездки • запуск опроса…");
        updateTripToggle();
        refreshUi();
        Toast.makeText(this, odo >= 0
                        ? "Поездка начата, старт пробега: " + formatOdo(odo) + " км"
                        : "Поездка начата — запись идёт",
                Toast.LENGTH_SHORT).show();
    }

    private void stopTripRecording() {
        recording = false;
        boolean saved = TripTracker.get().stop(getApplicationContext());
        AppLog.i("trip", "запись поездки остановлена, сохранено: " + saved);
        TripService.stop(this);
        ui.removeCallbacks(uiTicker);
        ui.removeCallbacks(restartLive);
        if (resumed) {
            ui.postDelayed(restartLive, 300);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updateTripToggle();
        refreshUi();
        String message;
        if (saved) {
            message = "Поездка сохранена в статистику";
        } else if (Settings.demo(this)) {
            message = "Данных для сохранения нет";
        } else {
            message = "Данных для сохранения нет (нужен хотя бы один цикл опроса)";
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void updateTripToggle() {
        if (tripToggleButton == null) {
            return;
        }
        if (recording) {
            tripToggleButton.setText("Завершить поездку");
            tripToggleButton.setTextColor(Ui.TEXT);
            tripToggleButton.setBackground(Ui.clickable(this, 14, Ui.DANGER, 0, 0x55000000));
        } else {
            tripToggleButton.setText("Начать поездку");
            tripToggleButton.setTextColor(Ui.ON_ACCENT);
            tripToggleButton.setBackground(Ui.clickable(this, 14, Ui.ACCENT, 0, 0x55000000));
        }
    }

    private void saveOdoManual() {
        double odo = parseOdoField();
        if (odo < 0) {
            Toast.makeText(this, "Введи пробег числом, например 245300", Toast.LENGTH_LONG).show();
            return;
        }
        Settings.saveOdoLast(this, odo);
        if (!TripTracker.get().isRecording()) {
            Settings.saveOdoStart(this, odo);
            TripTracker.get().resetTrip(getApplicationContext());
        }
        updateOdoUi();
        Toast.makeText(this, "Пробег сохранён как старт", Toast.LENGTH_SHORT).show();
    }

    private void requestScannerOdometer() {
        if (scanningOdo) {
            return;
        }
        if (Settings.demo(this)) {
            scannerOdo.setText("Демо-режим: счётчики расстояния со сканера не читаются.");
            return;
        }
        final ObdLink current = link;
        if (current == null) {
            scannerOdo.setText("Нет соединения со сканером.");
            return;
        }
        scanningOdo = true;
        scannerOdo.setText("Спрашиваю сканер: PID 31 и PID 21…");
        current.execute(() -> {
            Double sinceClear = null;
            Double withMil = null;
            String result;
            try {
                ObdLink.DistanceCounters counters = current.readDistanceCounters();
                sinceClear = counters.sinceCodesClearedKm;
                withMil = counters.withMilKm;
                result = buildScannerMessage(sinceClear, withMil);
            } catch (IOException e) {
                result = "Ошибка чтения со сканера: " + e.getMessage();
            }
            final String message = result;
            final Double finalSinceClear = sinceClear;
            runOnUiThread(() -> {
                scanningOdo = false;
                if (link == null || scannerOdo == null) {
                    return;
                }
                scannerOdo.setText(message);
                if (finalSinceClear != null) {
                    odoField.setText(formatOdo(finalSinceClear));
                    Settings.saveOdoLast(TripActivity.this, finalSinceClear);
                    updateOdoUi();
                }
            });
        });
    }

    private static String buildScannerMessage(Double sinceClear, Double withMil) {
        if (sinceClear == null && withMil == null) {
            return "Сканер не отдал пробег: PID 31 и PID 21 ответили NO DATA. "
                    + "На этой машине одометр через стандартный OBD недоступен — вводи вручную.";
        }
        StringBuilder text = new StringBuilder();
        if (sinceClear != null) {
            text.append("PID 31 (с момента сброса кодов): ").append(formatOdo(sinceClear))
                    .append(" км — подставлено в поле. Разницу можно использовать, если коды не сбрасывали.");
        }
        if (withMil != null) {
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append("PID 21 (пробег с горящей лампой MIL): ").append(formatOdo(withMil))
                    .append(" км — это не одометр.");
        }
        return text.toString();
    }

    private void startLink() {
        if (link != null) {
            return;
        }
        final int generation = ++linkGeneration;
        link = ObdLink.shared(this);
        link.startPolling(new ObdLink.PollListener() {
            @Override
            public void onValue(Sensor sensor, double value, long timeMs) {
                // всё считается по полному снимку в onCycle
            }

            @Override
            public void onCycle(Snapshot snapshot) {
                TripTracker.get().onSnapshot(getApplicationContext(), snapshot);
                runOnUiThread(() -> {
                    if (link == null || generation != linkGeneration) {
                        return;
                    }
                    if (recording != TripTracker.get().isRecording()) {
                        recording = TripTracker.get().isRecording();
                        updateTripToggle();
                    }
                    panel.setLive(snapshot);
                    refreshUi();
                    Ui.showWarning(warningView, Alerts.activeWarnings(snapshot));
                    status.setText((Settings.demo(TripActivity.this) ? "демо-режим" : "опрос идёт")
                            + " • " + (recording ? "запись поездки" : "запись выключена")
                            + " • " + android.text.format.DateFormat.format("HH:mm:ss",
                            snapshot.timeMs));
                });
            }

            @Override
            public void onError(String message) {
                AppLog.e("trip", "ошибка опроса: " + message);
                runOnUiThread(() -> {
                    if (link == null || generation != linkGeneration) {
                        return;
                    }
                    status.setText("ошибка: " + message
                            + (recording ? " • переподключение…" : ""));
                    if (recording) {
                        link = null;
                        ui.removeCallbacks(reconnectTask);
                        ui.postDelayed(reconnectTask, RECONNECT_DELAY_MS);
                    }
                });
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        recording = TripTracker.get().isRecording();
        Snapshot last = TripTracker.get().lastSnapshot();
        if (last != null) {
            panel.setLive(last);
        }
        panel.setGps(gpsSpeedKmh, gpsAltitudeM, gpsSlopePercent);
        startLocationUpdates();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED && !locationAsked) {
            locationAsked = true;
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQUEST_LOCATION);
        }
        if (recording) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (link != null) {
                link.stopPolling();
                link = null;
            }
            ui.removeCallbacks(uiTicker);
            ui.post(uiTicker);
        } else {
            TripTracker.get().beginLive();
            startLink();
        }
        updateTripToggle();
        refreshUi();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_LOCATION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates();
            } else {
                Toast.makeText(this, "Без геолокации GPS-скорость, высота и уклон недоступны",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    @SuppressLint("MissingPermission") // проверка ACCESS_FINE_LOCATION внутри
    private void startLocationUpdates() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (locationManager == null) {
            locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        }
        if (locationManager == null) {
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                    1000L, 0f, locationListener);
        } catch (SecurityException | IllegalArgumentException e) {
            lastGps = null;
        }
    }

    private void stopLocationUpdates() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (SecurityException e) {
                // разрешение могли отозвать — обновления уже не приходят
            }
        }
    }

    private void handleLocation(Location location) {
        if (location == null) {
            return;
        }
        float speed = Float.NaN;
        if (location.hasSpeed()) {
            speed = location.getSpeed() * 3.6f;
        } else if (lastGps != null) {
            double dt = (location.getTime() - lastGps.getTime()) / 1000.0;
            if (dt > 0) {
                speed = (float) (lastGps.distanceTo(location) / dt * 3.6);
            }
        }
        float altitude = location.hasAltitude() ? (float) location.getAltitude() : Float.NaN;
        if (!Float.isNaN(altitude)) {
            if (slopeAnchor == null) {
                slopeAnchor = new Location(location);
            } else if (slopeAnchor.hasAltitude()) {
                float dist = slopeAnchor.distanceTo(location);
                float travelSpeed = Float.isNaN(speed) ? 0f : speed;
                if (dist >= SLOPE_STEP_METERS && travelSpeed >= 2f) {
                    float raw = (altitude - (float) slopeAnchor.getAltitude()) / dist * 100f;
                    raw = Math.max(-35f, Math.min(35f, raw));
                    gpsSlopePercent = Float.isNaN(gpsSlopePercent)
                            ? raw : gpsSlopePercent * 0.7f + raw * 0.3f;
                    slopeAnchor = new Location(location);
                }
            }
        }
        if (!Float.isNaN(speed)) {
            gpsSpeedKmh = speed;
        }
        if (!Float.isNaN(altitude)) {
            gpsAltitudeM = altitude;
        }
        lastGps = new Location(location);
        final float fs = gpsSpeedKmh;
        final float fa = gpsAltitudeM;
        final float fsl = gpsSlopePercent;
        runOnUiThread(() -> {
            if (panel != null) {
                panel.setGps(fs, fa, fsl);
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        ui.removeCallbacks(uiTicker);
        ui.removeCallbacks(restartLive);
        stopLocationUpdates();
        ui.removeCallbacks(reconnectTask);
        linkGeneration++;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (isFinishing() && recording) {
            recording = false;
            TripTracker.get().stop(getApplicationContext());
            TripService.stop(this);
        }
        scanningOdo = false;
        double odo = parseOdoField();
        if (odo >= 0) {
            Settings.saveOdoLast(this, odo);
        }
        TripTracker.get().persistAverages(this);
        if (link != null) {
            link.stopPolling();
            link = null;
        }
    }
}
