package com.opeldiag;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.Locale;

/**
 * Карточка «Пробег для калибровки»: ручной одометр (старт/текущий) и попытка
 * прочитать счётчики расстояния PID 31/21 со сканера. Используется в
 * «Настройки → Калибровка» и «Настройки → Пробег для калибровки».
 */
public class OdometerCard extends LinearLayout {

    private final EditText odoField;
    private final TextView info;
    private final TextView scanner;
    private boolean scanning;

    public OdometerCard(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12));
        setBackground(Ui.card(context, 16, Ui.SURFACE, Ui.STROKE));

        TextView caption = Ui.caption(context, "Пробег для калибровки");
        caption.setPadding(0, 0, 0, Ui.dp(context, 6));
        addView(caption, Ui.matchWrap());

        TextView hint = Ui.text(context,
                "Введи пробег с одометра. «Старт с этого» задаёт начало замера; "
                        + "разница покажет фактический путь для калибровки.",
                11.5f, Ui.MUTED);
        hint.setLineSpacing(Ui.dp(context, 2), 1f);
        addView(hint, Ui.matchWrap());

        double saved = Settings.odoLastKm(context);
        if (saved < 0) {
            saved = Settings.odoStartKm(context);
        }
        odoField = Ui.numberInput(context, saved >= 0 ? formatOdo(saved) : null, 1);
        odoField.setHint("например 245300");
        LinearLayout.LayoutParams fieldParams = Ui.matchWrap();
        fieldParams.topMargin = Ui.dp(context, 8);
        addView(odoField, fieldParams);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(HORIZONTAL);
        buttons.addView(Ui.smallButton(context, "Старт с этого", v -> startHere()), Ui.smallParams(context));
        buttons.addView(Ui.smallButton(context, "Запомнить", v -> remember()), Ui.smallParams(context));
        buttons.addView(Ui.smallButton(context, "Сканер", v -> requestScanner()), Ui.smallParams(context));
        addView(buttons, Ui.matchWrap());

        info = Ui.text(context, "", 12, Ui.TEXT);
        info.setLineSpacing(Ui.dp(context, 3), 1f);
        info.setPadding(0, Ui.dp(context, 10), 0, 0);
        addView(info, Ui.matchWrap());

        scanner = Ui.text(context,
                "Стандартный OBD не отдаёт одометр; «Сканер» проверит счётчики PID 31/21.",
                11.5f, Ui.MUTED);
        scanner.setLineSpacing(Ui.dp(context, 2), 1f);
        scanner.setPadding(0, Ui.dp(context, 8), 0, 0);
        addView(scanner, Ui.matchWrap());

        odoField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refresh();
            }
        });
        refresh();
    }

    public void refresh() {
        double start = Settings.odoStartKm(getContext());
        double current = parseOdo();
        StringBuilder text = new StringBuilder();
        if (start >= 0) {
            text.append("Старт: ").append(formatOdo(start)).append(" км");
        } else {
            text.append("Старт не задан: введи пробег и нажми «Старт с этого»");
        }
        if (current >= 0) {
            text.append("\nСейчас: ").append(formatOdo(current)).append(" км");
            if (start >= 0) {
                double diff = current - start;
                if (diff >= 0) {
                    text.append("\nПройдено по одометру: ")
                            .append(String.format(Locale.US, "%.1f", diff)).append(" км");
                } else {
                    text.append("\nСейчас меньше старта — проверь пробег");
                }
            }
        }
        info.setText(text.toString());
    }

    private double parseOdo() {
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

    static String formatOdo(double km) {
        if (Math.abs(km - Math.rint(km)) < 0.05) {
            return String.format(Locale.US, "%.0f", km);
        }
        return String.format(Locale.US, "%.1f", km);
    }

    private void remember() {
        double odo = parseOdo();
        if (odo < 0) {
            Toast.makeText(getContext(), "Введи пробег числом, например 245300", Toast.LENGTH_LONG).show();
            return;
        }
        Settings.saveOdoLast(getContext(), odo);
        refresh();
        Toast.makeText(getContext(), "Пробег сохранён", Toast.LENGTH_SHORT).show();
    }

    private void startHere() {
        double odo = parseOdo();
        if (odo < 0) {
            Toast.makeText(getContext(), "Введи пробег числом, например 245300", Toast.LENGTH_LONG).show();
            return;
        }
        Settings.saveOdoStart(getContext(), odo);
        Settings.saveOdoLast(getContext(), odo);
        refresh();
        Toast.makeText(getContext(), "Старт замера: " + formatOdo(odo) + " км", Toast.LENGTH_SHORT).show();
    }

    private void requestScanner() {
        if (scanning) {
            return;
        }
        Context context = getContext();
        if (Settings.demo(context)) {
            scanner.setText("Демо-режим: счётчики расстояния со сканера не читаются.");
            return;
        }
        if (Settings.deviceAddress(context) == null) {
            scanner.setText("Сначала выбери адаптер: Настройки → Адаптер ELM327.");
            return;
        }
        scanning = true;
        scanner.setText("Спрашиваю сканер: PID 31 и PID 21…");
        final ObdLink link = new ObdLink(context, null);
        link.execute(() -> {
            Double since = null;
            Double mil = null;
            String message;
            try {
                link.connect();
                link.setTimeout(8000);
                if (!link.prepareObd()) {
                    message = "Нет связи: 0100 не ответил.";
                } else {
                    ObdLink.DistanceCounters c = link.readDistanceCounters();
                    since = c.sinceCodesClearedKm;
                    mil = c.withMilKm;
                    message = buildMessage(since, mil);
                }
            } catch (IOException e) {
                message = "Ошибка чтения со сканера: " + e.getMessage();
            }
            final String finalMessage = message;
            final Double finalSince = since;
            post(() -> {
                scanning = false;
                scanner.setText(finalMessage);
                if (finalSince != null) {
                    odoField.setText(formatOdo(finalSince));
                    Settings.saveOdoLast(getContext(), finalSince);
                    refresh();
                }
                link.close();
            });
        });
    }

    private static String buildMessage(Double since, Double withMil) {
        if (since == null && withMil == null) {
            return "Сканер не отдал пробег: PID 31 и PID 21 ответили NO DATA. "
                    + "На этой машине одометр через стандартный OBD недоступен — вводи вручную.";
        }
        StringBuilder text = new StringBuilder();
        if (since != null) {
            text.append("PID 31 (с момента сброса кодов): ").append(formatOdo(since))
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
}
