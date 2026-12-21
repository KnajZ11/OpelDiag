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

/** Ошибки: чтение DTC (03/07/0A), стоп-кадр (02), готовность (01 01) и стирание кодов (04). Только чтение, кроме 04. */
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
        row2.addView(Ui.smallButton(this, "Тест KWP2000", v -> runKwpTest()),
                Ui.smallParams(this));
        Button clear = Ui.smallButton(this, "Стереть коды 04", v -> confirmClearCodes());
        clear.setTextColor(Ui.DANGER_TEXT);
        clear.setBackground(Ui.clickable(this, 10, Ui.DANGER_SOFT, Ui.STROKE, 0x55FFFFFF));
        row2.addView(clear, Ui.smallParams(this));
        root.addView(row2, Ui.matchWrap());
        status = Ui.status(this);
        status.setText("Чтение кодов. Стирание (Mode 04) — только по подтверждению.");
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
        AppLog.i("errors", message);
        runOnUiThread(() -> {
            if (link == current) {
                logView.append(message + "\n");
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    /**
     * Диагностический тест Opel KWP2000: перебирает варианты инициализации
     * K-линии и показывает сырые ответы, затем возвращает адаптер в
     * стандартный OBD. Только чтение (1A 90 и чтение кодов 18).
     */
    private void runKwpTest() {
        ObdLink current = link;
        if (current == null) {
            return;
        }
        if (Settings.demo(this)) {
            append(current, "Демо-режим: тест KWP2000 идёт только с реальным адаптером.");
            return;
        }
        current.execute(() -> {
            try {
                append(current, "=== тест Opel KWP2000 ===");
                current.setTimeout(8000);
                current.resetAdapter();
                String[][] variants = {
                        {"ISO 9141-2 · адрес 33 · 68 6A F1", "ATKW0", "ATSP3", "ATIIA 33",
                                "ATIB 10", "ATSH 68 6A F1", "1A 90"},
                        {"ISO 9141-2 · адрес 33 · 68 10 F1", "ATKW0", "ATSP3", "ATIIA 33",
                                "ATIB 10", "ATSH 68 10 F1", "1A 90"},
                        {"ISO 9141-2 · адрес 33 · 81 10 F1", "ATKW0", "ATSP3", "ATIIA 33",
                                "ATIB 10", "ATSH 81 10 F1", "1A 90"},
                        {"ISO 9141-2 · адрес 33 · 83 10 F1", "ATKW0", "ATSP3", "ATIIA 33",
                                "ATIB 10", "ATSH 83 10 F1", "1A 90"},
                        {"ISO 14230 5 бод · адрес 33 · 81 10 F1", "ATKW0", "ATSP4", "ATIIA 33",
                                "ATIB 10", "ATSH 81 10 F1", "1A 90"}
                };
                boolean answered = false;
                for (String[] variant : variants) {
                    append(current, "--- " + variant[0] + " ---");
                    current.send("ATPC");
                    String answer = "";
                    for (int i = 1; i < variant.length; i++) {
                        answer = current.send(variant[i]);
                        append(current, "  " + variant[i] + " → " + printable(answer));
                        if (answer.contains("5A 90") || answer.contains("5A ")) {
                            break;
                        }
                    }
                    if (answer.contains("5A 90") || answer.contains("5A ")) {
                        answered = true;
                        append(current, "*** вариант ответил: " + variant[0] + " ***");
                        String vin = Obd.vinFromKwp(answer);
                        if (Obd.isValidVin(vin)) {
                            append(current, "VIN (KWP): " + vin);
                        }
                        String dtc = current.send("18 00 00 FF 00");
                        append(current, "18 00 00 FF 00 → " + printable(dtc));
                        break;
                    }
                }
                if (!answered) {
                    append(current, "=== KWP2000 не ответил ни на один вариант ===");
                }
            } catch (IOException e) {
                append(current, "ошибка теста KWP: " + e.getMessage());
                AppLog.e("kwp", "ошибка теста KWP2000", e);
            } catch (RuntimeException e) {
                append(current, "сбой теста KWP: " + e.getMessage());
                AppLog.e("kwp", "сбой теста KWP2000", e);
            } finally {
                try {
                    append(current, "=== восстанавливаю стандартный OBD ===");
                    current.setTimeout(15000);
                    current.resetAdapter();
                    boolean restored = current.prepareObd(false);
                    append(current, restored
                            ? "=== адаптер снова в стандартном OBD ==="
                            : "=== адаптер не восстановлен после KWP ===");
                } catch (IOException e) {
                    append(current, "ошибка восстановления после KWP: " + e.getMessage());
                } catch (RuntimeException e) {
                    append(current, "сбой восстановления после KWP: " + e.getMessage());
                }
            }
        });
    }

    private void readAllCodes(ObdLink current) throws IOException {
        append(current, "=== чтение кодов ===");
        boolean storedNoData = readDtcMode(current, 0x03, 0x43, "сохранённые (Mode 03)");
        boolean pendingNoData = readDtcMode(current, 0x07, 0x47, "ожидающие (Mode 07)");
        boolean permanentNoData = readDtcMode(current, 0x0A, 0x4A, "постоянные (Mode 0A)");
        if (storedNoData && pendingNoData && permanentNoData) {
            append(current, "Стандартные запросы кодов 03/07/0A этот блок не поддерживает (NO DATA). "
                    + "На Bosch EDC15M коды доступны только через Opel KWP2000 — он пока не запущен.");
        }
        append(current, "Сброс не выполнялся.");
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
                .setMessage("Команда Mode 04 удалит сохранённые коды и стоп-кадр "
                        + "и сбросит готовность мониторов. Лучше при включённом "
                        + "зажигании и заглушённом двигателе. Если неисправность "
                        + "не устранена, чек вернётся. Продолжить?")
                .setPositiveButton("Стереть", (dialog, which) -> runTask(this::clearCodes))
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** Mode 04: стирание сохранённых DTC, стоп-кадра и готовности мониторов. */
    private void clearCodes(ObdLink current) throws IOException {
        append(current, "=== Стереть коды (Mode 04) ===");
        String answer = current.sendQuiet("04");
        if (Obd.isNoData(answer) || answer == null || answer.trim().isEmpty()) {
            current.pause(200);
            answer = current.sendQuiet("04");
        }
        append(current, "  04 → " + printable(answer));
        if (isPositive(answer, 0x44)) {
            append(current, "  Коды стёрты. Стоп-кадр и готовность мониторов сброшены.");
        } else if (isNegative(answer)) {
            append(current, "  Блок отказал в стирании: " + negativeReason(answer));
        } else {
            append(current, "  Нет положительного ответа 44 — коды не стёрты.");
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
