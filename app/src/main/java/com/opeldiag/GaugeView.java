package com.opeldiag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.Locale;

/** Прибор панели: карточка с дугой, крупным значением и подписью. */
public class GaugeView extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final RectF arcRect = new RectF();

    private final String title;
    private final String unit;
    private final double min;
    private final double max;
    private final int decimals;
    private final int accent;
    private double value = Double.NaN;
    private boolean alert;

    public GaugeView(Context context, String title, String unit, double min, double max,
                     int decimals, int accent) {
        super(context);
        this.title = title.toUpperCase(Locale.US);
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.decimals = decimals;
        this.accent = accent;
        bgPaint.setColor(Ui.SURFACE);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1));
        borderPaint.setColor(Ui.STROKE);
        titlePaint.setColor(Ui.MUTED);
        titlePaint.setTextSize(sp(10));
        titlePaint.setTypeface(Ui.medium(context));
        valuePaint.setColor(Ui.TEXT);
        valuePaint.setTextSize(sp(31));
        valuePaint.setTypeface(Ui.display(context));
        unitPaint.setColor(Ui.MUTED);
        unitPaint.setTextSize(sp(10));
        unitPaint.setTypeface(Ui.medium(context));
        arcBgPaint.setColor(Color.rgb(35, 49, 62));
        arcBgPaint.setStyle(Paint.Style.STROKE);
        arcBgPaint.setStrokeWidth(dp(6));
        arcBgPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(accent);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(dp(6));
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcGlowPaint.setColor((accent & 0x00FFFFFF) | 0x30000000);
        arcGlowPaint.setStyle(Paint.Style.STROKE);
        arcGlowPaint.setStrokeWidth(dp(12));
        arcGlowPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setColor(Color.rgb(64, 86, 106));
        tickPaint.setStrokeWidth(dp(1.2f));
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    public void setValue(Double newValue) {
        if (newValue == null || Double.isNaN(newValue)) {
            value = Double.NaN;
        } else {
            value = newValue;
        }
        invalidate();
    }

    /** Красная зона: дуга, рамка и число становятся красными. */
    public void setAlert(boolean active) {
        if (alert == active) {
            return;
        }
        alert = active;
        int activeColor = alert ? Ui.DANGER : accent;
        arcPaint.setColor(activeColor);
        arcGlowPaint.setColor((activeColor & 0x00FFFFFF) | 0x30000000);
        borderPaint.setColor(alert ? Ui.DANGER : Ui.STROKE);
        titlePaint.setColor(alert ? Ui.DANGER_TEXT : Ui.MUTED);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();

        cardRect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        canvas.drawRoundRect(cardRect, dp(18), dp(18), bgPaint);
        canvas.drawRoundRect(cardRect, dp(18), dp(18), borderPaint);

        float pad = dp(12);
        canvas.drawText(title, pad, pad + titlePaint.getTextSize() * 0.95f, titlePaint);

        boolean empty = Double.isNaN(value);
        String text = empty ? "—" : String.format(Locale.US, "%." + decimals + "f", value);
        valuePaint.setColor(empty ? Ui.MUTED : (alert ? Ui.DANGER_TEXT : Ui.TEXT));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        float valueY = h * 0.37f;
        canvas.drawText(text, w / 2f, valueY, valuePaint);
        unitPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(unit, w / 2f, valueY + sp(14), unitPaint);

        float radius = Math.min(w * 0.33f, h * 0.20f);
        float cx = w / 2f;
        float cy = h * 0.72f;
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(arcRect, 135f, 270f, false, arcBgPaint);

        float fraction = 0f;
        if (!empty) {
            fraction = (float) ((value - min) / (max - min));
            fraction = Math.max(0f, Math.min(1f, fraction));
        }
        if (fraction > 0.002f) {
            canvas.drawArc(arcRect, 135f, 270f * fraction, false, arcGlowPaint);
            canvas.drawArc(arcRect, 135f, 270f * fraction, false, arcPaint);
        }
        for (int i = 0; i <= 6; i++) {
            double angle = Math.toRadians(135 + 270.0 * i / 6.0);
            float inner = radius + dp(4);
            float outer = radius + dp(7);
            float x1 = cx + (float) (Math.cos(angle) * inner);
            float y1 = cy + (float) (Math.sin(angle) * inner);
            float x2 = cx + (float) (Math.cos(angle) * outer);
            float y2 = cy + (float) (Math.sin(angle) * outer);
            canvas.drawLine(x1, y1, x2, y2, tickPaint);
        }
        valuePaint.setTextAlign(Paint.Align.LEFT);
        unitPaint.setTextAlign(Paint.Align.LEFT);
    }
}
