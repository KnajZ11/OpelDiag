package com.opeldiag;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.opeldiag.core.Obd;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Экран «VIN»: открывается плиткой VIN. Показывает сохранённый VIN, его
 * источник и даёт прочитать заново, скопировать или ввести вручную.
 * Автоматически VIN запрашивается один раз при первом успешном подключении
 * (стандартный запрос 09 02, без Opel KWP2000).
 */
public class VinActivity extends BaseActivity {

    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView vinView;
    private TextView sourceView;
    private TextView statusView;
    private Button readButton;
    private ObdLink link;
    private boolean reading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("VIN");
        setContentView(buildLayout());
        refresh();
    }

    private ScrollView buildLayout() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        card.setBackground(Ui.card(this, 18, Ui.SURFACE, Ui.STROKE));

        TextView caption = Ui.caption(this, "VIN автомобиля");
        caption.setPadding(0, 0, 0, Ui.dp(this, 6));
        card.addView(caption, Ui.matchWrap());

        vinView = Ui.text(this, "—", 23, Ui.TEXT);
        vinView.setTypeface(Ui.mono(this));
        vinView.setLetterSpacing(0.04f);
        vinView.setTextIsSelectable(true);
        card.addView(vinView, Ui.matchWrap());

        sourceView = Ui.text(this, "", 11.5f, Ui.MUTED);
        sourceView.setLineSpacing(Ui.dp(this, 2), 1f);
        sourceView.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
        card.addView(sourceView, Ui.matchWrap());

        readButton = Ui.primaryButton(this, "Прочитать с блока", v -> readFromCar());
        card.addView(readButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, Ui.dp(this, 6), 0, 0);
        actions.addView(Ui.smallButton(this, "Копировать", v -> copyVin()), Ui.smallParams(this));
        actions.addView(Ui.smallButton(this, "Ввести вручную", v -> editManually()),
                Ui.smallParams(this));
        card.addView(actions, Ui.matchWrap());

        statusView = Ui.text(this, "", 11.5f, Ui.MUTED);
        statusView.setLineSpacing(Ui.dp(this, 2), 1f);
        statusView.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(statusView, Ui.matchWrap());

        content.addView(card, Ui.matchWrap());

        TextView note = Ui.text(this,
                "VIN запрашивается автоматически один раз при первом успешном подключении к машине: "
                        + "стандартный OBD-запрос 09 02, Opel KWP2000 для него не нужен. "
                        + "Если блок отвечает NO DATA, поле остаётся пустым — VIN можно ввести вручную. "
                        + "Когда заработает Opel KWP2000, VIN снимут запросом 1A 90 при пробе связи.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        return scroll;
    }

    private void refresh() {
        if (vinView == null) {
            return;
        }
        String vin = Settings.vin(this);
        String source = Settings.vinSource(this);
        long updatedAt = Settings.vinUpdatedAt(this);
        boolean valid = Obd.isValidVin(vin);
        vinView.setText(vin == null || vin.isEmpty() ? "не определён" : vin);
        vinView.setTextColor(valid ? Ui.TEXT : Ui.MUTED);
        if (vin == null || vin.isEmpty()) {
            sourceView.setText("Сканер VIN ещё не читал. Подключись к машине и нажми "
                    + "«Прочитать с блока» или введи VIN вручную.");
            sourceView.setTextColor(Ui.MUTED);
            return;
        }

        String date = updatedAt > 0
                ? new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(new Date(updatedAt))
                : "";
        if (Settings.VIN_SOURCE_OBD.equals(source)) {
            sourceView.setText("Прочитан со сканера: стандартный OBD, запрос 09 02"
                    + (date.isEmpty() ? "" : " · " + date));
            sourceView.setTextColor(Ui.GOOD);
        } else if (Settings.VIN_SOURCE_KWP.equals(source)) {
            sourceView.setText("Прочитан со сканера: Opel KWP2000, запрос 1A 90"
                    + (date.isEmpty() ? "" : " · " + date));
            sourceView.setTextColor(Ui.GOOD);
        } else if (Settings.VIN_SOURCE_MANUAL.equals(source)) {
            sourceView.setText("Введён вручную"
                    + (date.isEmpty() ? "" : " · " + date));
            sourceView.setTextColor(Ui.ACCENT);
        } else {
            sourceView.setText("Источник неизвестен");
            sourceView.setTextColor(Ui.MUTED);
        }
    }

    private void copyVin() {
        String vin = Settings.vin(this);
        if (vin == null || vin.isEmpty()) {
            Toast.makeText(this, "VIN ещё не задан", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager manager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager != null) {
            manager.setPrimaryClip(ClipData.newPlainText("VIN", vin));
        }
        Toast.makeText(this, "VIN скопирован", Toast.LENGTH_SHORT).show();
    }

    private void editManually() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(24)});
        Ui.styleInput(this, field);
        field.setHint("17 символов VIN");
        String current = Settings.vin(this);
        if (current != null && !current.isEmpty()) {
            field.setText(current);
            field.setSelection(field.getText().length());
        }

        LinearLayout box = new LinearLayout(this);
        int side = Ui.dp(this, 16);
        box.setPadding(side, Ui.dp(this, 8), side, 0);
        box.addView(field, Ui.matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("VIN вручную")
                .setMessage("17 латинских букв и цифр, без I, O, Q. Пробелы и дефисы уберутся.")
                .setView(box)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String raw = field.getText().toString()
                            .toUpperCase(Locale.US).replaceAll("[^A-Z0-9]", "");
                    if (!Obd.isValidVin(raw)) {
                        field.setError("Нужно 17 символов: латиница и цифры, без I, O, Q");
                        return;
                    }
                    Settings.saveVin(this, raw, Settings.VIN_SOURCE_MANUAL);
                    dialog.dismiss();
                    refresh();
                    statusView.setTextColor(Ui.MUTED);
                    statusView.setText("VIN сохранён вручную. При первом успешном подключении "
                            + "сканер попробует подтвердить его запросом 09 02.");
                }));
        dialog.show();
    }

    private void readFromCar() {
        if (reading) {
            return;
        }
        if (Settings.demo(this)) {
            statusView.setTextColor(Ui.WARN);
            statusView.setText("Демо-режим: VIN читается только с реального адаптера. "
                    + "Выключи демо-режим в настройках.");
            return;
        }
        if (Settings.deviceAddress(this) == null) {
            statusView.setTextColor(Ui.WARN);
            statusView.setText("Сначала выбери адаптер: главный экран или "
                    + "Настройки → Адаптер ELM327.");
            return;
        }
        reading = true;
        readButton.setEnabled(false);
        readButton.setAlpha(0.6f);
        statusView.setTextColor(Ui.MUTED);
        statusView.setText("Подключаюсь к адаптеру…");
        final ObdLink current = new ObdLink(this, null);
        link = current;
        current.execute(() -> {
            String message;
            boolean ok = false;
            try {
                if (!current.prepareObd(false)) {
                    message = "Нет связи: блок не ответил на 0100.";
                } else {
                    current.setTimeout(8000);
                    String raw = current.sendQuiet("0902");
                    String vin = Obd.vin(raw);
                    if (Obd.isValidVin(vin)) {
                        Settings.saveVin(this, vin, Settings.VIN_SOURCE_OBD);
                        message = "VIN прочитан с блока.";
                        ok = true;
                    } else {
                        message = "Блок не отдал VIN по 09 02 (" + printable(raw) + "). "
                                + "Стандартный OBD его не отдаёт, значение осталось прежним. "
                                + "После запуска Opel KWP2000 попробуем 1A 90.";
                        AppLog.i("vin", "ручное 09 02 без VIN: " + printable(raw));
                    }
                }
            } catch (IOException e) {
                message = "Ошибка связи: " + e.getMessage();
                AppLog.e("vin", "экран VIN: ошибка связи", e);
            } catch (RuntimeException e) {
                message = "Сбой чтения: " + e.getMessage();
                AppLog.e("vin", "экран VIN: сбой", e);
            }
            final String finalMessage = message;
            final boolean finalOk = ok;
            ui.post(() -> {
                if (link == current) {
                    link = null;
                    current.close();
                }
                reading = false;
                if (readButton != null) {
                    readButton.setEnabled(true);
                    readButton.setAlpha(1f);
                }
                refresh();
                if (statusView != null) {
                    statusView.setTextColor(finalOk ? Ui.GOOD : Ui.WARN);
                    statusView.setText(finalMessage);
                }
            });
        });
    }

    private static String printable(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "пусто";
        }
        String text = raw.replace('\n', ' ').replace('\r', ' ').trim();
        return text.length() > 80 ? text.substring(0, 80) + "…" : text;
    }

    @Override
    protected void onPause() {
        super.onPause();
        ObdLink current = link;
        link = null;
        if (current != null) {
            current.close();
        }
    }
}
