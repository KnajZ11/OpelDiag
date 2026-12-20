package com.opeldiag;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.opeldiag.core.Alerts;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Графики в реальном времени: несколько серий, окно 10/30/60 секунд, пауза. */
public class GraphActivity extends BaseActivity {

    private final Map<Sensor, LineChartView.Series> allSeries = new EnumMap<>(Sensor.class);
    private final Set<Sensor> visible = EnumSet.noneOf(Sensor.class);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable noDataCheck = new Runnable() {
        @Override
        public void run() {
            if (link != null && valuesReceived == 0 && !Settings.demo(GraphActivity.this)) {
                status.setText("нет данных за 12 с — проверь зажигание, адаптер и протокол");
                AppLog.w("graph", "нет данных за 12 с: " + LinkStatus.get().fullDetail());
            }
        }
    };
    private int valuesReceived;
    private LineChartView chart;
    private TextView status;
    private TextView warningView;
    private Button pauseButton;
    private ObdLink link;
    private int windowSec = 30;
    private long startMs;
    private long lastTimeMs;
    private long pauseStartMs;
    private boolean paused;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadGraphSelection();
        setTitle("Графики");
        setContentView(buildLayout());
        startMs = System.currentTimeMillis();
        lastTimeMs = startMs;
        resetSeries();
    }

    private void loadGraphSelection() {
        visible.clear();
        String saved = Settings.graphVisible(this);
        if (saved == null) {
            visible.add(Sensor.RPM);
            visible.add(Sensor.SPEED);
            visible.add(Sensor.MAP);
        } else if (!saved.trim().isEmpty()) {
            for (String name : saved.split(",")) {
                try {
                    visible.add(Sensor.valueOf(name.trim()));
                } catch (IllegalArgumentException ignored) {
                    // неизвестное имя из старой версии пропускаем
                }
            }
        }
        windowSec = Settings.graphWindowSec(this);
    }

    private void saveGraphSelection() {
        StringBuilder text = new StringBuilder();
        for (Sensor sensor : Sensor.values()) {
            if (visible.contains(sensor)) {
                if (text.length() > 0) {
                    text.append(',');
                }
                text.append(sensor.name());
            }
        }
        Settings.saveGraphVisible(this, text.toString());
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);

        LinearLayout windows = new LinearLayout(this);
        windows.setOrientation(LinearLayout.HORIZONTAL);
        windows.addView(Ui.smallButton(this, "10 с", v -> setWindow(10)), Ui.smallParams(this));
        windows.addView(Ui.smallButton(this, "30 с", v -> setWindow(30)), Ui.smallParams(this));
        windows.addView(Ui.smallButton(this, "60 с", v -> setWindow(60)), Ui.smallParams(this));
        root.addView(windows, Ui.matchWrap());

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        pauseButton = Ui.smallButton(this, "Пауза", v -> togglePause());
        actions.addView(pauseButton, Ui.smallParams(this));
        actions.addView(Ui.smallButton(this, "Очистить", v -> clearGraph()), Ui.smallParams(this));
        root.addView(actions, Ui.matchWrap());

        status = Ui.status(this);
        status.setText(Settings.demo(this) ? "демо-режим" : "подключение…");
        root.addView(status);
        warningView = Ui.warningBanner(this);
        root.addView(warningView, Ui.matchWrap());

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout checks = new LinearLayout(this);
        checks.setOrientation(LinearLayout.HORIZONTAL);
        for (Sensor sensor : Sensor.values()) {
            CheckBox box = new CheckBox(this);
            box.setText(sensor.shortLabel);
            box.setTextSize(13);
            Ui.styleCheckBox(box);
            box.setChecked(visible.contains(sensor));
            box.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    visible.add(sensor);
                } else {
                    visible.remove(sensor);
                }
                saveGraphSelection();
                updateChart();
            });
            checks.addView(box);
        }
        scroll.addView(checks, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, Ui.matchWrap());

        chart = new LineChartView(this);
        root.addView(chart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView note = Ui.text(this, "Несколько серий — каждая в своём масштабе. "
                + "Точки ставятся по фактическому времени ответа.", 11, Ui.MUTED);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), 0);
        root.addView(note, Ui.matchWrap());
        return root;
    }

    private void resetSeries() {
        allSeries.clear();
        for (Sensor sensor : Sensor.values()) {
            LineChartView.Series s = new LineChartView.Series(
                    sensor.shortLabel, sensor.unit, sensor.decimals,
                    Ui.CHART_COLORS[sensor.ordinal() % Ui.CHART_COLORS.length]);
            allSeries.put(sensor, s);
        }
    }

    private void setWindow(int seconds) {
        windowSec = seconds;
        Settings.saveGraphWindowSec(this, seconds);
        updateChart();
    }

    private void clearGraph() {
        resetSeries();
        startMs = System.currentTimeMillis();
        lastTimeMs = startMs;
        updateChart();
    }

    private void togglePause() {
        if (link == null) {
            return;
        }
        paused = !paused;
        if (paused) {
            pauseStartMs = System.currentTimeMillis();
            ui.removeCallbacks(noDataCheck);
            link.stopPolling();
            status.setText("пауза • окно " + windowSec + " с");
        } else {
            long shift = System.currentTimeMillis() - pauseStartMs;
            startMs += shift;
            lastTimeMs += shift;
            valuesReceived = 0;
            link.startPolling(listener());
            ui.removeCallbacks(noDataCheck);
            ui.postDelayed(noDataCheck, 12000L);
            status.setText("опрос идёт • окно " + windowSec + " с");
        }
        updateButtonText();
    }

    private void updateButtonText() {
        if (pauseButton != null) {
            pauseButton.setText(paused ? "Продолжить" : "Пауза");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        startMs = System.currentTimeMillis();
        lastTimeMs = startMs;
        resetSeries();
        updateButtonText();
        valuesReceived = 0;
        link = ObdLink.shared(this);
        link.startPolling(listener());
        ui.removeCallbacks(noDataCheck);
        ui.postDelayed(noDataCheck, 12000L);
    }

    private ObdLink.PollListener listener() {
        return new ObdLink.PollListener() {
            @Override
            public void onValue(Sensor sensor, double value, long timeMs) {
                runOnUiThread(() -> {
                    if (link == null || paused) {
                        return;
                    }
                    valuesReceived++;
                    if (startMs == 0) {
                        startMs = timeMs;
                    }
                    float sec = (timeMs - startMs) / 1000f;
                    lastTimeMs = timeMs;
                    LineChartView.Series s = allSeries.get(sensor);
                    if (s != null) {
                        s.add(sec, (float) value);
                        prune(s, sec);
                    }
                    updateChart();
                });
            }

            @Override
            public void onCycle(Snapshot snapshot) {
                TripTracker.get().onSnapshot(getApplicationContext(), snapshot);
                runOnUiThread(() -> {
                    if (link != null) {
                        Ui.showWarning(warningView, Alerts.activeWarnings(snapshot));
                    }
                });
            }

            @Override
            public void onError(String message) {
                AppLog.e("graph", "ошибка графика: " + message);
                runOnUiThread(() -> {
                    if (link != null) {
                        status.setText("ошибка: " + message);
                    }
                });
            }
        };
    }

    private void prune(LineChartView.Series s, float nowSec) {
        int remove = 0;
        float cutoff = nowSec - 75f;
        while (remove < s.xs.size() && s.xs.get(remove) < cutoff) {
            remove++;
        }
        if (remove > 0) {
            s.xs.subList(0, remove).clear();
            s.ys.subList(0, remove).clear();
        }
    }

    private void updateChart() {
        if (chart == null) {
            return;
        }
        float nowSec = lastTimeMs == 0 ? 0 : (lastTimeMs - startMs) / 1000f;
        List<LineChartView.Series> shown = new ArrayList<>();
        int points = 0;
        for (Sensor sensor : Sensor.values()) {
            if (visible.contains(sensor)) {
                LineChartView.Series s = allSeries.get(sensor);
                shown.add(s);
                points += s.xs.size();
            }
        }
        chart.setLiveData(shown, nowSec - windowSec, nowSec + 0.5f);
        if (!paused) {
            status.setText((Settings.demo(this) ? "демо-режим" : "опрос идёт")
                    + " • окно " + windowSec + " с • точек: " + points);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(noDataCheck);
        if (link != null) {
            link.stopPolling();
            link = null;
        }
    }
}
