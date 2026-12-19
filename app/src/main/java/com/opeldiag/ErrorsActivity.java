package com.opeldiag;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.opeldiag.core.DtcDatabase;
import com.opeldiag.core.Obd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Ошибки: чтение DTC (03/07/0A), стоп-кадр (02) и готовность (01 01). Только чтение. */
public class ErrorsActivity extends BaseActivity {

    private ObdLink link;
    private TextView logView;
    private ScrollView scroll;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Ошибки");
        setContentView(buildLayout());
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(Ui.smallButton(this, "Коды 03/07/0A", v -> runTask(this::readAllCodes)),
                Ui.smallParams(this));
        row1.addView(Ui.smallButton(this, "Стоп-кадр 02", v -> runTask(this::readFreezeFrame)),
                Ui.smallParams(this));
        row1.addView(Ui.smallButton(this, "Готовность 01 01", v -> runTask(this::readReadiness)),
                Ui.smallParams(this));
        root.addView(row1, Ui.matchWrap());
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(Ui.smallButton(this, "Очистить экран", v -> logView.setText("")),
                Ui.smallParams(this));
        root.addView(row2, Ui.matchWrap());
        status = Ui.status(this);
        status.setText("Только чтение. Сброс кодов (Mode 04) не выполняется.");
        root.addView(status);

        logView = Ui.text(this, "", 11.5f, Ui.TEXT);
        logView.setTypeface(Ui.mono(this));
        logView.setLineSpacing(Ui.dp(this, 2), 1f);
        logView.setTextIsSelectable(true);
        LinearLayout.LayoutParams logParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        logParams.topMargin = Ui.dp(this, 6);
        scroll = new ScrollView(this);
        scroll.setBackground(Ui.card(this, 16, Ui.SURFACE, Ui.STROKE));
        scroll.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        scroll.addView(logView, Ui.matchWrap());
        root.addView(scroll, logParams);
        return root;
    }

    private void runTask(Task task) {
        ObdLink current = link;
        if (current == null) {
            return;
        }
        if (Settings.demo(this)) {
            append(current, "Включён демо-режим: чтение кодов и стоп-кадр идут только с реального адаптера. "
                    + "Выключи демо-режим в настройках.");
            return;
        }
        current.execute(() -> {
            try {
                if (!current.prepareObd()) {
                    append(current, "нет связи: 0100 не ответил");
                    return;
                }
                task.run(current);
            } catch (IOException e) {
                append(current, "ошибка связи: " + e.getMessage());
            }
        });
    }

    private interface Task {
        void run(ObdLink current) throws IOException;
    }

    private void append(ObdLink current, String message) {
        runOnUiThread(() -> {
            if (link == current) {
                logView.append(message + "\n");
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    private void readAllCodes(ObdLink current) throws IOException {
        append(current, "=== чтение кодов ===");
        readDtcMode(current, 0x03, 0x43, "сохранённые (Mode 03)");
        readDtcMode(current, 0x07, 0x47, "ожидающие (Mode 07)");
        readDtcMode(current, 0x0A, 0x4A, "постоянные (Mode 0A)");
        append(current, "Сброс не выполнялся.");
    }

    private void readDtcMode(ObdLink current, int mode, int response, String title)
            throws IOException {
        String command = String.format(Locale.US, "%02X", mode);
        String answer = current.sendQuiet(command);
        if (Obd.isNoData(answer)) {
            current.pause(150);
            answer = current.sendQuiet(command);
        }
        append(current, title + " → " + printable(answer));
        if (Obd.isNoData(answer)) {
            return;
        }
        if (isNegative(answer)) {
            append(current, "  блок отклонил запрос (отрицательный ответ)");
            return;
        }
        List<Integer> payload = Obd.payload(answer, response);
        if (payload.isEmpty() && !answer.toUpperCase(Locale.US).contains(String.format("%02X", response))) {
            append(current, "  ответ без маркера " + String.format("%02X", response));
            return;
        }
        List<String> codes = Obd.dtcs(payload);
        if (codes.isEmpty()) {
            append(current, "  кодов нет");
            return;
        }
        for (String code : codes) {
            append(current, "  " + DtcDatabase.withDescription(code));
        }
    }

    private void readFreezeFrame(ObdLink current) throws IOException {
        append(current, "=== стоп-кадр (Mode 02, кадр 0) ===");
        String first = current.sendQuiet("020200");
        append(current, "  02 02 00 → " + printable(first));
        if (Obd.isNoData(first) || isNegative(first)) {
            append(current, "  стоп-кадр блок не отдал");
            return;
        }
        List<Integer> firstPayload = Obd.payload(first, 0x42);
        if (firstPayload.size() >= 4) {
            String dtc = Obd.dtcs(Arrays.asList(firstPayload.get(2), firstPayload.get(3))).toString();
            append(current, "  код, вызвавший стоп-кадр: " + dtc);
        }
        int[] pids = {0x04, 0x05, 0x0B, 0x0C, 0x0D, 0x0F, 0x11};
        for (int pid : pids) {
            String command = String.format(Locale.US, "02%02X00", pid);
            String answer = current.sendQuiet(command);
            if (Obd.isNoData(answer) || isNegative(answer)) {
                append(current, "  " + Obd.name(pid) + ": нет данных ("
                        + printable(answer) + ")");
                continue;
            }
            List<Integer> payload = Obd.payload(answer, 0x42);
            if (payload.size() < 3) {
                append(current, "  " + Obd.name(pid) + ": ответ без данных");
                continue;
            }
            List<Integer> data = new ArrayList<>(payload.subList(2, payload.size()));
            String value = Obd.describe(pid, data);
            append(current, "  " + Obd.name(pid) + ": "
                    + (value == null ? printable(answer) : value));
        }
    }

    private void readReadiness(ObdLink current) throws IOException {
        append(current, "=== готовность мониторов (01 01) ===");
        List<Integer> data = current.queryPid(0x01);
        if (data.size() < 2) {
            append(current, "0101 → нет ответа (NO DATA)");
            return;
        }
        List<Integer> afterPid = data.subList(1, data.size());
        String described = Obd.describe(0x01, afterPid);
        append(current, described == null ? "статус не распознан" : described);
        String detailed = Obd.readiness(afterPid);
        if (detailed != null) {
            append(current, detailed);
        }
    }

    private static boolean isNegative(String answer) {
        if (answer == null) {
            return false;
        }
        for (String line : answer.toUpperCase(Locale.US).split("\\r?\\n")) {
            if (line.trim().matches("^7F\\s?[0-9A-F]{2}.*")) {
                return true;
            }
        }
        return false;
    }

    private static String printable(String answer) {
        if (answer == null || answer.trim().isEmpty()) {
            return "(пусто)";
        }
        return answer.replace('\n', ' ').replace('\r', ' ').trim();
    }

    @Override
    protected void onResume() {
        super.onResume();
        link = new ObdLink(this, null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (link != null) {
            link.close();
            link = null;
        }
    }
}
