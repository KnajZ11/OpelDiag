package com.opeldiag;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Настройки — хаб из подразделов: адаптер, калибровка, пробег для калибровки.
 * Каждый подраздел открывается отдельным экраном.
 */
public class SettingsActivity extends BaseActivity {

    private TextView adapterSubtitle;
    private TextView calibrationSubtitle;
    private TextView odometerSubtitle;
    private TextView diagnosticsSubtitle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Настройки");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24));

        adapterSubtitle = addHubCard(content, "Адаптер ELM327", R.drawable.ic_scan, Ui.ACCENT,
                v -> startActivity(new Intent(this, AdapterSettingsActivity.class)));
        calibrationSubtitle = addHubCard(content, "Калибровка", R.drawable.ic_settings, Ui.ACCENT,
                v -> startActivity(new Intent(this, CalibrationActivity.class)));
        odometerSubtitle = addHubCard(content, "Пробег для калибровки", R.drawable.ic_route, Ui.GOOD,
                v -> startActivity(new Intent(this, OdometerSettingsActivity.class)));
        diagnosticsSubtitle = addHubCard(content, "Диагностика", R.drawable.ic_logs, Ui.WARN,
                v -> startActivity(new Intent(this, DiagnosticsActivity.class)));

        TextView note = Ui.text(this,
                "Каждый подраздел открывается отдельно, возврат — кнопкой «←». "
                        + "В калибровке есть пробег для калибровки, VE, lambda, поправки город/трасса, "
                        + "топливо и демо-режим. В диагностике — журнал работы, ошибки и отчёт. "
                        + "Паспортные данные двигателей — из таблиц Википедии "
                        + "(CC BY-SA 4.0); PID и формулы OBD-II — публичный SAE J1979.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), 0);
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSubtitles();
    }

    private TextView addHubCard(LinearLayout parent, String title, int iconRes, int tint,
                                android.view.View.OnClickListener action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        card.setBackground(Ui.clickable(this, 16, Ui.SURFACE, Ui.STROKE, 0x33FFFFFF));
        card.setOnClickListener(action);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(tint);
        icon.setPadding(Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7), Ui.dp(this, 7));
        int soft = tint == Ui.GOOD ? Ui.GOOD_SOFT
                : tint == Ui.WARN ? Ui.WARN_SOFT : Ui.ACCENT_SOFT;
        icon.setBackground(Ui.rounded(this, 12, soft, 0, 0));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 40), Ui.dp(this, 40));
        iconParams.rightMargin = Ui.dp(this, 12);
        card.addView(icon, iconParams);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = Ui.text(this, title, 15.5f, Ui.TEXT);
        titleView.setTypeface(Ui.display(this));
        TextView subtitle = Ui.text(this, "", 11.5f, Ui.MUTED);
        subtitle.setLineSpacing(Ui.dp(this, 2), 1f);
        textColumn.addView(titleView, Ui.matchWrap());
        textColumn.addView(subtitle, Ui.matchWrap());
        card.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = Ui.text(this, "›", 24, Ui.ACCENT);
        arrow.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 2), 0);
        card.addView(arrow);

        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.bottomMargin = Ui.dp(this, 10);
        parent.addView(card, params);
        return subtitle;
    }

    private void refreshSubtitles() {
        if (adapterSubtitle == null) {
            return;
        }
        String address = Settings.deviceAddress(this);
        if (address != null) {
            adapterSubtitle.setText(Settings.deviceName(this) + " · " + address);
        } else {
            adapterSubtitle.setText("не выбран — выбрать один раз");
        }
        calibrationSubtitle.setText(String.format(Locale.US, "%s · город %.2f / трасса %.2f",
                Settings.preset(this).id, Settings.factorCity(this), Settings.factorHighway(this)));

        double start = Settings.odoStartKm(this);
        double last = Settings.odoLastKm(this);
        if (start >= 0 && last >= 0) {
            odometerSubtitle.setText("Старт: " + OdometerCard.formatOdo(start)
                    + " км · сейчас: " + OdometerCard.formatOdo(last) + " км");
        } else if (start >= 0) {
            odometerSubtitle.setText("Старт: " + OdometerCard.formatOdo(start) + " км");
        } else if (last >= 0) {
            odometerSubtitle.setText("Пробег: " + OdometerCard.formatOdo(last) + " км");
        } else {
            odometerSubtitle.setText("Одометр, старт/текущий пробег, счётчики PID 31/21");
        }

        LinkStatus.Snapshot state = LinkStatus.get();
        String crash = AppLog.latestCrash(this) == null ? "сбоев нет" : "есть отчёт о сбое";
        diagnosticsSubtitle.setText("Связь: " + state.label() + " · " + crash
                + " · журнал и отправка отчёта");
    }
}
