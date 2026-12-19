package com.opeldiag;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.opeldiag.core.Alerts;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Экран живых показателей: значение, минимум, максимум и среднее по каждому датчику. */
public class LiveDataActivity extends BaseActivity {

    private static final class Row {
        final TextView current;
        final TextView stats;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum;
        long count;

        Row(TextView current, TextView stats) {
            this.current = current;
            this.stats = stats;
        }
    }

    private final Map<Sensor, Row> rows = new EnumMap<>(Sensor.class);
    private ObdLink link;
    private TextView status;
    private TextView warningView;
    private long lastUiUpdate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Показатели");
        setContentView(buildLayout());
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(Ui.smallButton(this, "Сброс статистики", v -> resetStats()),
                Ui.smallParams(this));
        top.addView(Ui.smallButton(this, "Графики", v ->
                startActivity(new Intent(this, GraphActivity.class))), Ui.smallParams(this));
        top.addView(Ui.smallButton(this, "Панель", v ->
                startActivity(new Intent(this, DashboardActivity.class))), Ui.smallParams(this));
        root.addView(top, Ui.matchWrap());

        status = Ui.status(this);
        status.setText(Settings.demo(this) ? "демо-режим, подготовка…" : "подключение к адаптеру…");
        root.addView(status);
        warningView = Ui.warningBanner(this);
        root.addView(warningView, Ui.matchWrap());

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.addView(headerCell("Параметр", 0.38f), weightParams(0.38f));
        header.addView(headerCell("Сейчас", 0.24f), weightParams(0.24f));
        header.addView(headerCell("Мин / Макс / Сред", 0.38f), weightParams(0.38f));
        root.addView(header, Ui.matchWrap());

        ScrollView scroll = new ScrollView(this);
        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        for (Sensor sensor : Sensor.values()) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));

            TextView name = Ui.text(this, sensor.label, 13.5f, Ui.TEXT);
            name.setTypeface(Ui.medium(this));
            name.setGravity(Gravity.CENTER_VERTICAL);
            rowLayout.addView(name, weightParams(0.38f));

            TextView value = Ui.text(this, "— " + sensor.unit, 17, Ui.ACCENT);
            value.setTypeface(Ui.display(this));
            rowLayout.addView(value, weightParams(0.24f));

            TextView stats = Ui.text(this, "—", 10.5f, Ui.MUTED);
            stats.setTypeface(Ui.mono(this));
            rowLayout.addView(stats, weightParams(0.38f));

            rows.put(sensor, new Row(value, stats));
            table.addView(rowLayout, Ui.matchWrap());
        }
        scroll.setBackground(Ui.card(this, 16, Ui.SURFACE, Ui.STROKE));
        scroll.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        scroll.addView(table, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tableParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        tableParams.topMargin = Ui.dp(this, 4);
        root.addView(scroll, tableParams);
        return root;
    }

    private LinearLayout.LayoutParams weightParams(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    private TextView headerCell(String text, float weight) {
        TextView view = Ui.caption(this, text);
        view.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 4));
        return view;
    }

    private void resetStats() {
        for (Row row : rows.values()) {
            row.min = Double.POSITIVE_INFINITY;
            row.max = Double.NEGATIVE_INFINITY;
            row.sum = 0;
            row.count = 0;
            row.stats.setText("—");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        link = ObdLink.shared(this);
        link.startPolling(new ObdLink.PollListener() {
            @Override
            public void onValue(Sensor sensor, double value, long timeMs) {
                runOnUiThread(() -> {
                    if (link != null) {
                        applyValue(sensor, value);
                    }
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
                runOnUiThread(() -> {
                    if (link != null) {
                        status.setText("ошибка: " + message);
                    }
                });
            }
        });
    }

    private void applyValue(Sensor sensor, double value) {
        Row row = rows.get(sensor);
        if (row == null) {
            return;
        }
        row.current.setText(Ui.value(sensor, value) + " " + sensor.unit);
        row.current.setTextColor(Alerts.isCritical(sensor, value) ? Ui.DANGER_TEXT : Ui.ACCENT);
        row.min = Math.min(row.min, value);
        row.max = Math.max(row.max, value);
        row.sum += value;
        row.count++;
        String fmt = "%." + sensor.decimals + "f";
        row.stats.setText(String.format(Locale.US, fmt, row.min) + " / "
                + String.format(Locale.US, fmt, row.max) + " / "
                + String.format(Locale.US, fmt, row.sum / row.count));
        long now = System.currentTimeMillis();
        if (now - lastUiUpdate > 500) {
            lastUiUpdate = now;
            status.setText(Settings.demo(this)
                    ? "демо-режим • обновление " + android.text.format.DateFormat.format("HH:mm:ss", now)
                    : "опрос идёт • обновление " + android.text.format.DateFormat.format("HH:mm:ss", now));
        }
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
