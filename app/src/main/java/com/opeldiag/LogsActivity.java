package com.opeldiag;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.opeldiag.core.CsvLog;
import com.opeldiag.core.Sensor;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Список CSV-логов и просмотр: совмещённый график или отдельные, зум, курсор. */
public class LogsActivity extends BaseActivity {

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SimpleDateFormat stamp = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
    private final Set<Sensor> selected = EnumSet.noneOf(Sensor.class);
    private final List<LineChartView> charts = new ArrayList<>();

    private LinearLayout listContainer;
    private LinearLayout viewerContainer;
    private LinearLayout fileList;
    private LinearLayout chartHost;
    private LinearLayout checksRow;
    private TextView viewerStatus;
    private Button modeButton;
    private CsvLog currentLog;
    private boolean separate;
    private boolean parsing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Логи");
        setContentView(buildLayout());
        refreshList();
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout listTop = new LinearLayout(this);
        listTop.setOrientation(LinearLayout.HORIZONTAL);
        listTop.addView(Ui.smallButton(this, "Обновить", v -> refreshList()), Ui.smallParams(this));
        listTop.addView(Ui.smallButton(this, "Последний лог", v -> openLatest()), Ui.smallParams(this));
        listTop.addView(Ui.smallButton(this, "Поделиться", v -> shareLatest()), Ui.smallParams(this));
        listContainer.addView(listTop, Ui.matchWrap());
        TextView hint = Ui.text(this, "CSV лежат в Android/data/com.opeldiag/files/logs/. "
                + "Нажми «Открыть» — график, тап по графику — курсор. "
                + "«Поделиться» отправит файл в Telegram или почту.", 12, Ui.MUTED);
        hint.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 6));
        listContainer.addView(hint, Ui.matchWrap());
        ScrollView listScroll = new ScrollView(this);
        fileList = new LinearLayout(this);
        fileList.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(fileList, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listContainer.addView(listScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        viewerContainer = new LinearLayout(this);
        viewerContainer.setOrientation(LinearLayout.VERTICAL);
        viewerContainer.setVisibility(View.GONE);

        LinearLayout viewTop = new LinearLayout(this);
        viewTop.setOrientation(LinearLayout.HORIZONTAL);
        viewTop.addView(Ui.smallButton(this, "К списку", v -> showList()), Ui.smallParams(this));
        viewTop.addView(Ui.smallButton(this, "Последний", v -> openLatest()), Ui.smallParams(this));
        modeButton = Ui.smallButton(this, "Отдельно", v -> toggleMode());
        viewTop.addView(modeButton, Ui.smallParams(this));
        viewerContainer.addView(viewTop, Ui.matchWrap());

        LinearLayout viewZoom = new LinearLayout(this);
        viewZoom.setOrientation(LinearLayout.HORIZONTAL);
        viewZoom.addView(Ui.smallButton(this, "Y+", v -> zoomY(1.5f)), Ui.smallParams(this));
        viewZoom.addView(Ui.smallButton(this, "Y−", v -> zoomY(1f / 1.5f)), Ui.smallParams(this));
        viewZoom.addView(Ui.smallButton(this, "Сброс масштаба", v -> resetZoom()), Ui.smallParams(this));
        viewerContainer.addView(viewZoom, Ui.matchWrap());

        viewerStatus = Ui.status(this);
        viewerContainer.addView(viewerStatus);

        HorizontalScrollView checksScroll = new HorizontalScrollView(this);
        checksScroll.setHorizontalScrollBarEnabled(false);
        checksRow = new LinearLayout(this);
        checksRow.setOrientation(LinearLayout.HORIZONTAL);
        checksScroll.addView(checksRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        viewerContainer.addView(checksScroll, Ui.matchWrap());

        ScrollView chartScroll = new ScrollView(this);
        chartHost = new LinearLayout(this);
        chartHost.setOrientation(LinearLayout.VERTICAL);
        chartScroll.addView(chartHost, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        viewerContainer.addView(chartScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(listContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(viewerContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void refreshList() {
        fileList.removeAllViews();
        List<File> files = LogFiles.list(this);
        if (files.isEmpty()) {
            TextView empty = Ui.text(this, "логов пока нет — запиши лог на главном экране", 14, Ui.MUTED);
            empty.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8), 0);
            fileList.addView(empty, Ui.matchWrap());
            return;
        }
        for (File file : files) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
            row.setBackground(Ui.card(this, 14, Ui.SURFACE, Ui.STROKE));
            TextView info = Ui.text(this, file.getName() + "\n"
                    + stamp.format(new Date(file.lastModified())) + " • "
                    + (file.length() / 1024) + " КБ", 12, Ui.TEXT);
            info.setLineSpacing(Ui.dp(this, 2), 1f);
            row.addView(info, Ui.matchWrap());
            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setPadding(0, Ui.dp(this, 6), 0, 0);
            buttons.addView(Ui.smallButton(this, "Открыть", v -> openFile(file)),
                    Ui.smallParams(this));
            buttons.addView(Ui.smallButton(this, "Поделиться",
                    v -> LogShare.share(this, file)), Ui.smallParams(this));
            buttons.addView(Ui.smallButton(this, "Удалить", v -> confirmDelete(file)),
                    Ui.smallParams(this));
            row.addView(buttons, Ui.matchWrap());
            LinearLayout.LayoutParams rowParams = Ui.matchWrap();
            rowParams.bottomMargin = Ui.dp(this, 8);
            fileList.addView(row, rowParams);
        }
    }

    private void shareLatest() {
        File latest = LogFiles.latest(this);
        if (latest == null) {
            Toast.makeText(this, "Логов нет — сначала запиши лог", Toast.LENGTH_LONG).show();
            return;
        }
        LogShare.share(this, latest);
    }

    private void confirmDelete(File file) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить лог?")
                .setMessage(file.getName())
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    if (file.delete()) {
                        refreshList();
                    }
                })
                .show();
    }

    private void openLatest() {
        File latest = LogFiles.latest(this);
        if (latest == null) {
            refreshList();
            return;
        }
        openFile(latest);
    }

    private void openFile(File file) {
        if (parsing) {
            return;
        }
        parsing = true;
        final String name = file.getName();
        runOnUiThread(() -> {
            listContainer.setVisibility(View.GONE);
            viewerContainer.setVisibility(View.VISIBLE);
            viewerStatus.setText("читаю " + name + "…");
            chartHost.removeAllViews();
            checksRow.removeAllViews();
        });
        worker.execute(() -> {
            try {
                CsvLog parsed = CsvLog.parse(file);
                runOnUiThread(() -> {
                    parsing = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (parsed.present.isEmpty()) {
                        viewerStatus.setText("в файле не найдено знакомых колонок");
                        return;
                    }
                    showLog(parsed, name);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    parsing = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    viewerStatus.setText("ошибка чтения: " + e.getMessage());
                });
            }
        });
    }

    private void showLog(CsvLog log, String name) {
        currentLog = log;
        selected.clear();
        for (Sensor preferred : new Sensor[]{Sensor.RPM, Sensor.SPEED, Sensor.MAP}) {
            if (log.present.contains(preferred)) {
                selected.add(preferred);
            }
        }
        if (selected.isEmpty()) {
            for (int i = 0; i < Math.min(3, log.present.size()); i++) {
                selected.add(log.present.get(i));
            }
        }
        viewerStatus.setText(name + " • строк: " + log.times.length + " • "
                + String.format(Locale.US, "%.1f", log.durationSec)
                + " с • тап — курсор, щипок — ось X, перетаскивание — сдвиг");
        checksRow.removeAllViews();
        for (Sensor sensor : log.present) {
            CheckBox box = new CheckBox(this);
            box.setText(sensor.shortLabel);
            box.setTextSize(13);
            Ui.styleCheckBox(box);
            box.setChecked(selected.contains(sensor));
            box.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    selected.add(sensor);
                } else {
                    selected.remove(sensor);
                }
                renderCharts();
            });
            checksRow.addView(box);
        }
        separate = false;
        modeButton.setText("Отдельно");
        renderCharts();
    }

    private void toggleMode() {
        separate = !separate;
        modeButton.setText(separate ? "Совмещённый" : "Отдельно");
        renderCharts();
    }

    private void renderCharts() {
        chartHost.removeAllViews();
        charts.clear();
        if (currentLog == null) {
            return;
        }
        List<Sensor> order = new ArrayList<>();
        for (Sensor sensor : currentLog.present) {
            if (selected.contains(sensor)) {
                order.add(sensor);
            }
        }
        if (order.isEmpty()) {
            TextView empty = Ui.centered(this, "нет выбранных параметров", 14, Ui.MUTED);
            empty.setPadding(0, Ui.dp(this, 40), 0, 0);
            chartHost.addView(empty, Ui.matchWrap());
            return;
        }
        if (separate) {
            for (Sensor sensor : order) {
                LineChartView chart = new LineChartView(this);
                chart.setStaticData(java.util.Collections.singletonList(buildSeries(sensor)));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 175));
                params.setMargins(0, 0, 0, Ui.dp(this, 8));
                chartHost.addView(chart, params);
                charts.add(chart);
            }
        } else {
            List<LineChartView.Series> list = new ArrayList<>();
            for (Sensor sensor : order) {
                list.add(buildSeries(sensor));
            }
            LineChartView chart = new LineChartView(this);
            chart.setStaticData(list);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 390));
            chartHost.addView(chart, params);
            charts.add(chart);
        }
    }

    private LineChartView.Series buildSeries(Sensor sensor) {
        LineChartView.Series s = new LineChartView.Series(sensor.shortLabel, sensor.unit,
                sensor.decimals, Ui.CHART_COLORS[sensor.ordinal() % Ui.CHART_COLORS.length]);
        double[] values = currentLog.series.get(sensor);
        if (values == null) {
            return s;
        }
        for (int i = 0; i < values.length && i < currentLog.times.length; i++) {
            s.add((float) currentLog.times[i], (float) values[i]);
        }
        return s;
    }

    private void zoomY(float factor) {
        for (LineChartView chart : charts) {
            chart.zoomY(factor);
        }
    }

    private void resetZoom() {
        for (LineChartView chart : charts) {
            chart.resetZoom();
        }
    }

    private void showList() {
        currentLog = null;
        viewerContainer.setVisibility(View.GONE);
        listContainer.setVisibility(View.VISIBLE);
        refreshList();
    }

    @Override
    public void onBackPressed() {
        if (viewerContainer.getVisibility() == View.VISIBLE) {
            showList();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }
}
