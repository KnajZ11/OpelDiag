package com.opeldiag;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Диагностика: состояние связи, последняя ошибка и журнал работы.
 * Здесь же кнопка «Отправить отчёт» — файл уходит в Telegram или почту.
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
        LinearLayout root = Ui.screen(this);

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
        root.addView(stateCard, Ui.matchWrap());

        Button share = Ui.primaryButton(this, "Отправить отчёт",
                v -> ReportShare.share(this));
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        shareParams.topMargin = Ui.dp(this, 10);
        root.addView(share, shareParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(Ui.smallButton(this, "Обновить", v -> refresh()),
                Ui.smallParams(this));
        actions.addView(Ui.smallButton(this, "Очистить", v -> confirmClear()),
                Ui.smallParams(this));
        root.addView(actions, Ui.matchWrap());

        TextView note = Ui.text(this,
                "Журнал пишется сам: запуск, подключение, ошибки и сбои. "
                        + "Отчёт собирается из последнего сбоя и хвоста журнала. "
                        + "Отправка — через Telegram «Избранное» или почту. "
                        + "CSV-логи записи здесь не удаляются. "
                        + "База кодов DTC: obdex (CC0-1.0) и свои русские расшифровки.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        root.addView(note, Ui.matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(Ui.card(this, 14, Ui.PANEL, Ui.STROKE));
        logView = Ui.text(this, "", 10.5f, Ui.TEXT);
        logView.setTypeface(Ui.mono(this));
        logView.setTextIsSelectable(true);
        logView.setLineSpacing(Ui.dp(this, 2), 1f);
        logView.setPadding(Ui.dp(this, 10), Ui.dp(this, 8),
                Ui.dp(this, 10), Ui.dp(this, 8));
        scroll.addView(logView, Ui.matchWrap());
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
        detailView.setText(state.fullDetail()
                + "\nАдаптер: " + Settings.deviceName(this) + " · "
                + (address == null ? "не выбран" : address)
                + "\nРежим: " + (Settings.demo(this) ? "демо" : "обычный")
                + "\nВерсия: " + AppLog.version(this)
                + "\nПоследняя ошибка: "
                + (lastError.isEmpty() ? "нет" : lastError));
        logView.setText(AppLog.tail(this, 250));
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
