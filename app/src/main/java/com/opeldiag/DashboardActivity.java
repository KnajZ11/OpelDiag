package com.opeldiag;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.opeldiag.core.Alerts;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.util.EnumMap;
import java.util.Map;

/** Панель приборов: несколько страниц с дуговыми шкалами и цифрами. */
public class DashboardActivity extends BaseActivity {

    private static final Sensor[][] PAGES = {
            {Sensor.RPM, Sensor.SPEED, Sensor.COOLANT, Sensor.FUEL, Sensor.LOAD, Sensor.THROTTLE},
            {Sensor.SPEED, Sensor.RPM, Sensor.COOLANT, Sensor.FUEL, Sensor.VOLTAGE},
            {Sensor.MAP, Sensor.LOAD, Sensor.THROTTLE, Sensor.COOLANT, Sensor.INTAKE, Sensor.VOLTAGE}
    };
    private static final String[] PAGE_NAMES = {"Двигатель", "Трасса", "Диагностика"};

    private final Map<Sensor, Double> latest = new EnumMap<>(Sensor.class);
    private final Map<Sensor, GaugeView> gauges = new EnumMap<>(Sensor.class);
    private LinearLayout grid;
    private TextView status;
    private TextView warningView;
    private ObdLink link;
    private Snapshot lastSnapshot;
    private int page;
    private long lastStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Панель приборов");
        setContentView(buildLayout());
        showPage(0);
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < PAGE_NAMES.length; i++) {
            final int index = i;
            tabs.addView(Ui.smallButton(this, PAGE_NAMES[i], v -> showPage(index)),
                    Ui.smallParams(this));
        }
        root.addView(tabs, Ui.matchWrap());
        status = Ui.status(this);
        status.setText(Settings.demo(this) ? "демо-режим" : "подключение…");
        root.addView(status);
        warningView = Ui.warningBanner(this);
        root.addView(warningView, Ui.matchWrap());

        ScrollView scroll = new ScrollView(this);
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void showPage(int index) {
        page = index;
        grid.removeAllViews();
        gauges.clear();
        Sensor[] sensors = PAGES[index];
        for (int i = 0; i < sensors.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            int left = i;
            row.addView(createGauge(sensors[left]), gaugeParams(left));
            if (i + 1 < sensors.length) {
                int right = i + 1;
                row.addView(createGauge(sensors[right]), gaugeParams(right));
            } else {
                android.view.View spacer = new android.view.View(this);
                row.addView(spacer, gaugeParams(0));
            }
            grid.addView(row, Ui.matchWrap());
        }
    }

    private LinearLayout.LayoutParams gaugeParams(int column) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 166), 1f);
        int margin = Ui.dp(this, 5);
        params.setMargins(margin, margin, margin, margin);
        return params;
    }

    private GaugeView createGauge(Sensor sensor) {
        double min;
        double max;
        int decimals;
        int color;
        switch (sensor) {
            case RPM:
                min = 0; max = 6000; decimals = 0; color = Ui.ACCENT; break;
            case SPEED:
                min = 0; max = 200; decimals = 0; color = Ui.ACCENT; break;
            case COOLANT:
                min = 40; max = 120; decimals = 0; color = Color.rgb(255, 170, 51); break;
            case INTAKE:
                min = -20; max = 60; decimals = 0; color = Color.rgb(92, 169, 255); break;
            case MAP:
                min = 0; max = 200; decimals = 0; color = Color.rgb(88, 235, 158); break;
            case LOAD:
                min = 0; max = 100; decimals = 0; color = Color.rgb(255, 214, 102); break;
            case THROTTLE:
                min = 0; max = 100; decimals = 0; color = Color.rgb(190, 132, 255); break;
            case VOLTAGE:
                min = 10; max = 16; decimals = 1; color = Color.rgb(88, 235, 158); break;
            case FUEL:
            default:
                min = 0; max = 15; decimals = 1; color = Color.rgb(0, 224, 245); break;
        }
        GaugeView gauge = new GaugeView(this, sensor.shortLabel, sensor.unit, min, max,
                decimals, color);
        Double current = latest.get(sensor);
        if (current != null) {
            gauge.setValue(current);
            gauge.setAlert(Alerts.isCritical(sensor, current));
        }
        gauges.put(sensor, gauge);
        return gauge;
    }

    @Override
    protected void onResume() {
        super.onResume();
        link = ObdLink.shared(this);
        link.startPolling(new ObdLink.PollListener() {
            @Override
            public void onValue(Sensor sensor, double value, long timeMs) {
                runOnUiThread(() -> {
                    if (link == null) {
                        return;
                    }
                    latest.put(sensor, value);
                    GaugeView gauge = gauges.get(sensor);
                    if (gauge != null) {
                        gauge.setValue(value);
                        gauge.setAlert(Alerts.isCritical(sensor, value));
                    }
                    long now = System.currentTimeMillis();
                    if (now - lastStatus > 500) {
                        lastStatus = now;
                        status.setText((Settings.demo(DashboardActivity.this)
                                ? "демо-режим" : "опрос идёт") + " • страница «"
                                + PAGE_NAMES[page] + "»");
                    }
                });
            }

            @Override
            public void onCycle(Snapshot snapshot) {
                TripTracker.get().onSnapshot(getApplicationContext(), snapshot);
                lastSnapshot = snapshot;
                runOnUiThread(() -> {
                    if (link != null) {
                        Ui.showWarning(warningView, Alerts.activeWarnings(snapshot));
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (link != null) {
                        status.setText("ошибка: " + message);
                    }
                });
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (link != null) {
            link.stopPolling();
            link = null;
        }
    }
}
