package com.opeldiag;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ошибки: поиск DTC (стандартный OBD 03/07/0A и Opel KWP2000 18), стоп-кадр (02), готовность (01 01), стирание (04 / KWP 14). */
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
        row1.addView(Ui.smallButton(this, "Найти ошибки", v -> runTask(this::findFaults)),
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
        Button clear = Ui.smallButton(this, "Стереть коды", v -> confirmClearCodes());
        clear.setTextColor(Ui.DANGER_TEXT);
        clear.setBackground(Ui.clickable(this, 10, Ui.DANGER_SOFT, Ui.STROKE, 0x55FFFFFF));
        row2.addView(clear, Ui.smallParams(this));
        root.addView(row2, Ui.matchWrap());
        status = Ui.status(this);
        status.setText("Поиск кодов: стандартный OBD 03/07/0A, затем Opel KWP2000 18. Стирание — только по подтверждению.");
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
            } catch (RuntimeException e) {
                append(current, "сбой: " + e.getMessage());
                AppLog.e("errors", "сбой задачи ошибок", e);
            }
        });
    }

    private interface Task {
        void run(ObdLink current) throws IOException;
    }

    private void append(ObdLink current, String message) {
        AppLog.i("errors", message);
        runOnUiThread(() -> {
            if (link == current) {
                logView.append(message + "\n");
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    /**
     * Поиск ошибок: сначала стандартные OBD 03/07/0A; если блок их не отдаёт
     * (на EDC15M NO DATA), читаем DTC по Opel KWP2000 (18 00 FF 00) с сессией
     * 10 92 и перебором адресов.
     */
    private void findFaults(ObdLink current) throws IOException {
        append(current, "=== поиск ошибок ===");
        append(current, "--- стандартный OBD (03/07/0A) ---");
        boolean storedNoData = readDtcMode(current, 0x03, 0x43, "сохранённые (Mode 03)");
        boolean pendingNoData = readDtcMode(current, 0x07, 0x47, "ожидающие (Mode 07)");
        boolean permanentNoData = readDtcMode(current, 0x0A, 0x4A, "постоянные (Mode 0A)");
        if (!(storedNoData && pendingNoData && permanentNoData)) {
            append(current, "Стандартный OBD ответил — KWP2000 не требуется.");
            append(current, "Сброс не выполнялся.");
            return;
        }
        append(current, "Стандартный OBD коды не отдаёт (NO DATA) — пробую Opel KWP2000...");
        try {
            ObdLink.FaultResult result = current.readFaultsKwp();
            appendKwpDetail(current, result.detail);
            if (result.ok) {
                append(current, "--- KWP2000 · блок 0x"
                        + String.format(Locale.US, "%02X", result.address) + " ---");
                if (result.dtcs.isEmpty()) {
                    append(current, "  кодов нет (положительный ответ 58)");
                } else {
                    for (Obd.DtcRecord record : result.dtcs) {
                        append(current, "  " + DtcDatabase.withDescription(record.code)
                                + dtcStatus(record.status));
                    }
                }
            } else {
                append(current, "KWP2000 не отдал DTC ни по одному адресу (см. строки попыток).");
            }
        } finally {
            restoreAfterKwp(current);
        }
        append(current, "Сброс не выполнялся.");
    }

    private void appendKwpDetail(ObdLink current, String detail) {
        if (detail == null) {
            return;
        }
        for (String line : detail.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                append(current, "  " + trimmed);
            }
        }
    }

    private static String dtcStatus(int status) {
        StringBuilder text = new StringBuilder("  [статус 0x")
                .append(String.format(Locale.US, "%02X", status & 0xFF)).append("]");
        if ((status & 0x80) != 0) {
            text.append(" активна");
        } else if ((status & 0x30) != 0) {
            text.append(" сохранена");
        }
        return text.toString();
    }

    private void restoreAfterKwp(ObdLink current) {
        append(current, "--- возвращаю стандартный OBD ---");
        try {
            boolean restored = current.restoreStandardObd();
            append(current, restored
                    ? "Адаптер снова в стандартном OBD."
                    : "Адаптер не восстановлен после KWP.");
        } catch (IOException e) {
            append(current, "ошибка восстановления после KWP: " + e.getMessage());
            AppLog.e("kwp", "ошибка восстановления после KWP", e);
        } catch (RuntimeException e) {
            append(current, "сбой восстановления после KWP: " + e.getMessage());
            AppLog.e("kwp", "сбой восстановления после KWP", e);
        }
    }

    private boolean readDtcMode(ObdLink current, int mode, int response, String title)
            throws IOException {
        String command = String.format(Locale.US, "%02X", mode);
        String answer = current.sendQuiet(command);
        if (Obd.isNoData(answer)) {
            current.pause(150);
            answer = current.sendQuiet(command);
        }
        append(current, title + " → " + printable(answer));
        if (Obd.isNoData(answer)) {
            return true;
        }
        if (isNegative(answer)) {
            append(current, "  блок отклонил запрос (отрицательный ответ)");
            return false;
        }
        List<Integer> payload = Obd.payload(answer, response);
        if (payload.isEmpty() && !answer.toUpperCase(Locale.US).contains(String.format("%02X", response))) {
            append(current, "  ответ без маркера " + String.format("%02X", response));
            return false;
        }
        List<String> codes = Obd.dtcs(payload);
        if (codes.isEmpty()) {
            append(current, "  кодов нет");
            return false;
        }
        for (String code : codes) {
            append(current, "  " + DtcDatabase.withDescription(code));
        }
        return false;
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

    private void confirmClearCodes() {
        if (link == null) {
            return;
        }
        if (Settings.demo(this)) {
            append(link, "Демо-режим: стирание кодов (Mode 04) недоступно.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Стереть коды ошибок?")
                .setMessage("Будет отправлена команда Mode 04, а если стандартный OBD "
                        + "не отвечает — Opel KWP2000 14 FF 00: удалятся сохранённые коды, "
                        + "стоп-кадр и сбросится готовность мониторов. Лучше при включённом "
                        + "зажигании и заглушённом двигателе. Если неисправность "
                        + "не устранена, чек вернётся. Продолжить?")
                .setPositiveButton("Стереть", (dialog, which) -> runTask(this::clearCodes))
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** Стирание DTC: стандартный Mode 04, при отказе — Opel KWP2000 14 FF 00. */
    private void clearCodes(ObdLink current) throws IOException {
        append(current, "=== стереть коды ===");
        String answer = current.sendQuiet("04");
        if (Obd.isNoData(answer) || answer == null || answer.trim().isEmpty()) {
            current.pause(200);
            answer = current.sendQuiet("04");
        }
        append(current, "Стандартный OBD 04 → " + printable(answer));
        if (isPositive(answer, 0x44)) {
            append(current, "Коды стёрты (Mode 04). Стоп-кадр и готовность мониторов сброшены.");
            return;
        }
        if (isNegative(answer)) {
            append(current, "Стандартный OBD отказал: " + negativeReason(answer));
        }
        append(current, "Пробую Opel KWP2000 (ClearDiagnosticInformation 14 FF 00)...");
        try {
            ObdLink.FaultResult result = current.clearFaultsKwp();
            appendKwpDetail(current, result.detail);
            if (result.ok) {
                append(current, "Коды стёрты (KWP2000 14 FF 00, блок 0x"
                        + String.format(Locale.US, "%02X", result.address) + ").");
            } else {
                append(current, "KWP2000 не подтвердил стирание (нужен положительный ответ 54).");
            }
        } finally {
            restoreAfterKwp(current);
        }
    }

    private static boolean isPositive(String answer, int responseSid) {
        if (answer == null) {
            return false;
        }
        String marker = String.format(Locale.US, "%02X", responseSid);
        for (String line : answer.toUpperCase(Locale.US).split("\\r?\\n")) {
            String cleaned = line.trim();
            if (cleaned.equals(marker) || cleaned.startsWith(marker + " ")) {
                return true;
            }
        }
        return false;
    }

    private static String negativeReason(String answer) {
        if (answer == null) {
            return "неизвестная ошибка";
        }
        Matcher matcher = Pattern.compile("7F\\s?04\\s?([0-9A-F]{2})")
                .matcher(answer.toUpperCase(Locale.US));
        if (!matcher.find()) {
            return "неизвестная ошибка";
        }
        switch (matcher.group(1)) {
            case "12":
                return "подзапрос не поддерживается";
            case "13":
                return "неверная длина запроса";
            case "22":
                return "условия не выполнены (проверь зажигание/двигатель)";
            case "31":
                return "запрос вне диапазона";
            case "33":
                return "блок занят";
            case "78":
                return "ответ задерживается";
            default:
                return "код NRC " + matcher.group(1);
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
        link = ObdLink.shared(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        link = null;
    }
}
