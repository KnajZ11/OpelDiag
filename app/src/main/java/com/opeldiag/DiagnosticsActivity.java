package com.opeldiag;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Диагностика: состояние связи, последняя ошибка и журнал работы.
 * Кнопки закреплены сверху, весь текст прокручивается одним ScrollView,
 * чтобы длинный стек ошибки не прятал кнопки и не ломал экран.
 */
public class DiagnosticsActivity extends BaseActivity {

    private TextView stateView;
    private TextView detailView;
    private TextView logView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Диагностика");
        AppLog.markCrashesSeen(this);
        setContentView(buildLayout());
        refresh();
    }

    private LinearLayout buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        int side = Ui.dp(this, 12);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(Ui.BG);
        top.setPadding(side, Ui.dp(this, 8), side, Ui.dp(this, 6));

        Button share = Ui.primaryButton(this, "Отправить отчёт",
                v -> ReportShare.share(this));
        top.addView(share, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, Ui.dp(this, 4), 0, 0);
        actions.addView(Ui.smallButton(this, "Обновить", v -> refresh()),
                Ui.smallParams(this));
        actions.addView(Ui.smallButton(this, "Очистить", v -> confirmClear()),
                Ui.smallParams(this));
        top.addView(actions, Ui.matchWrap());
        root.addView(top, Ui.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(side, Ui.dp(this, 6), side, Ui.dp(this, 20));

        LinearLayout stateCard = new LinearLayout(this);
        stateCard.setOrientation(LinearLayout.VERTICAL);
        stateCard.setPadding(Ui.dp(this, 14), Ui.dp(this, 12),
                Ui.dp(this, 14), Ui.dp(this, 12));
        stateCard.setBackground(Ui.card(this, 16, Ui.SURFACE, Ui.STROKE));

        stateView = Ui.text(this, "Связь: —", 16, Ui.TEXT);
        stateView.setTypeface(Ui.medium(this));
        stateCard.addView(stateView, Ui.matchWrap());

        detailView = Ui.text(this, "", 11.5f, Ui.MUTED);
        detailView.setLineSpacing(Ui.dp(this, 3), 1f);
        detailView.setPadding(0, Ui.dp(this, 5), 0, 0);
        stateCard.addView(detailView, Ui.matchWrap());
        content.addView(stateCard, Ui.matchWrap());

        TextView note = Ui.text(this,
                "Журнал пишется сам: запуск, подключение, ошибки и сбои. "
                        + "Отчёт собирается из последнего сбоя и хвоста журнала. "
                        + "Отправка — через Telegram «Избранное» или почту. "
                        + "CSV-логи записи здесь не удаляются. "
                        + "База кодов DTC: obdex (CC0-1.0) и свои русские расшифровки.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        content.addView(note, Ui.matchWrap());

        LinearLayout logCard = new LinearLayout(this);
        logCard.setOrientation(LinearLayout.VERTICAL);
        logCard.setBackground(Ui.card(this, 14, Ui.PANEL, Ui.STROKE));
        logView = Ui.text(this, "", 10.5f, Ui.TEXT);
        logView.setTypeface(Ui.mono(this));
        logView.setTextIsSelectable(true);
        logView.setLineSpacing(Ui.dp(this, 2), 1f);
        logView.setPadding(Ui.dp(this, 10), Ui.dp(this, 8),
                Ui.dp(this, 10), Ui.dp(this, 8));
        logCard.addView(logView, Ui.matchWrap());
        content.addView(logCard, Ui.matchWrap());

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (stateView == null) {
            return;
        }
        LinkStatus.Snapshot state = LinkStatus.get();
        stateView.setText("Связь: " + state.label());
        stateView.setTextColor(state.color());

        String address = Settings.deviceAddress(this);
        String lastError = AppLog.lastError();
        String errorLine = firstLine(lastError);
        detailView.setText(state.fullDetail()
                + "\nАдаптер: " + Settings.deviceName(this) + " · "
                + (address == null ? "не выбран" : address)
                + "\nРежим: " + (Settings.demo(this) ? "демо" : "обычный")
                + "\nВерсия: " + AppLog.version(this)
                + "\nПоследняя ошибка: "
                + (errorLine.isEmpty() ? "нет" : errorLine)
                + connectionHint(lastError, errorLine));
        logView.setText(AppLog.tail(this, 250));
    }

    private static String firstLine(String text) {
        if (text == null) {
            return "";
        }
        int end = text.indexOf('\n');
        return (end < 0 ? text : text.substring(0, end)).trim();
    }

    private static String connectionHint(String fullError, String errorLine) {
        if (errorLine.isEmpty()) {
            return "";
        }
        String lower = errorLine.toLowerCase(Locale.US);
        boolean socketProblem = lower.contains("сокет") || lower.contains("socket")
                || fullError.toLowerCase(Locale.US).contains("bluetoothsocket");
        if (socketProblem) {
            return "\nСовет: проверь, что адаптер вставлен в разъём, включён и не подключён "
                    + "к другому телефону, затем нажми «Подключение» на главном экране.";
        }
        return fullError.indexOf('\n') >= 0
                ? "\nПолный стек — в журнале ниже и в отчёте." : "";
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Очистить журнал?")
                .setMessage("Будут удалены журнал работы, отчёты и crash-файлы. "
                        + "CSV-логи записи поездок останутся.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Очистить", (dialog, which) -> {
                    AppLog.clear(this);
                    refresh();
                })
                .show();
    }
}
