package com.opeldiag;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Маленький индикатор связи в шапке: точка и подпись.
 * Жёлтый — подключение, зелёный — есть данные, красный — связи нет.
 * Тап открывает «Диагностику».
 */
public class LinkStatusView extends LinearLayout {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final View dot;
    private final TextView label;
    private Runnable onTick;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 500L);
        }
    };

    public LinkStatusView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(8), dp(4), dp(8), dp(4));

        dot = new View(context);
        addView(dot, new LayoutParams(dp(7), dp(7)));

        label = new TextView(context);
        label.setTextSize(10);
        label.setTypeface(Ui.medium(context));
        label.setSingleLine(true);
        label.setPadding(dp(5), 0, 0, 0);
        addView(label);

        setContentDescription("Состояние связи. Открыть диагностику");
        setOnClickListener(v -> {
            if (!(getContext() instanceof DiagnosticsActivity)) {
                getContext().startActivity(new Intent(getContext(), DiagnosticsActivity.class));
            }
        });
        refresh();
    }

    public void setOnTick(Runnable onTick) {
        this.onTick = onTick;
    }

    public void start() {
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    public void stop() {
        handler.removeCallbacks(tick);
    }

    private void refresh() {
        Context context = getContext();
        LinkStatus.Snapshot state = LinkStatus.get();
        int color = state.color();
        label.setText(state.label());
        label.setTextColor(color);
        dot.setBackground(Ui.rounded(context, 4, color, 0, 0));
        setBackground(Ui.rounded(context, 100, state.softColor(), 0, 0));
        if (onTick != null) {
            onTick.run();
        }
    }

    private int dp(float value) {
        return Ui.dp(getContext(), value);
    }
}
