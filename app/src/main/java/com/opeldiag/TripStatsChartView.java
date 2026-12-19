package com.opeldiag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Столбцы расстояния и линия среднего расхода по дням или месяцам. */
public class TripStatsChartView extends View {

    public static final class Bucket {
        public final String label;
        public final double distanceKm;
        public final double consumption;

        public Bucket(String label, double distanceKm, double consumption) {
            this.label = label;
            this.distanceKm = distanceKm;
            this.consumption = consumption;
        }
    }

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final RectF plot = new RectF();
    private final RectF bar = new RectF();
    private final Path linePath = new Path();
    private final List<Bucket> buckets = new ArrayList<>();

    public TripStatsChartView(Context context) {
        super(context);
        bgPaint.setColor(Ui.SURFACE);
        borderPaint.setColor(Ui.STROKE);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1));
        gridPaint.setColor(Color.rgb(34, 48, 61));
        gridPaint.setStrokeWidth(dp(1));
        textPaint.setColor(Ui.MUTED);
        textPaint.setTextSize(sp(9.5f));
        textPaint.setTypeface(Ui.medium(context));
        barPaint.setColor(Ui.ACCENT);
        linePaint.setColor(Ui.WARN);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2));
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        dotPaint.setColor(Ui.WARN);
    }

    public void setBuckets(List<Bucket> data) {
        buckets.clear();
        if (data != null) {
            buckets.addAll(data);
        }
        invalidate();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        card.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        canvas.drawRoundRect(card, dp(16), dp(16), bgPaint);
        canvas.drawRoundRect(card, dp(16), dp(16), borderPaint);

        plot.set(dp(42), dp(28), w - dp(44), h - dp(30));
        if (plot.width() <= 10 || plot.height() <= 10) {
            return;
        }
        if (buckets.isEmpty()) {
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(sp(12));
            canvas.drawText("нет данных за период", plot.centerX(), plot.centerY(), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTextSize(sp(9.5f));
            return;
        }

        double maxDistance = 0.5;
        double maxConsumption = 0.5;
        for (Bucket bucket : buckets) {
            maxDistance = Math.max(maxDistance, bucket.distanceKm);
            maxConsumption = Math.max(maxConsumption, bucket.consumption);
        }
        maxDistance = niceCeil(maxDistance);
        maxConsumption = niceCeil(maxConsumption);

        for (int i = 0; i <= 4; i++) {
            float y = plot.top + plot.height() * i / 4f;
            canvas.drawLine(plot.left, y, plot.right, y, gridPaint);
        }
        textPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.format(Locale.US, "%.1f", maxDistance),
                plot.left - dp(4), plot.top + dp(3), textPaint);
        canvas.drawText("0", plot.left - dp(4), plot.bottom + dp(3), textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(String.format(Locale.US, "%.1f", maxConsumption),
                plot.right + dp(4), plot.top + dp(3), textPaint);
        canvas.drawText("0", plot.right + dp(4), plot.bottom + dp(3), textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("км", plot.left - dp(6), dp(16), textPaint);
        canvas.drawText("л/100", plot.right + dp(6), dp(16), textPaint);

        int count = buckets.size();
        float slot = plot.width() / count;
        float barWidth = Math.min(dp(26), Math.max(dp(4), slot * 0.5f));

        linePath.reset();
        boolean lineStarted = false;
        for (int i = 0; i < count; i++) {
            Bucket bucket = buckets.get(i);
            float cx = plot.left + slot * (i + 0.5f);
            float barHeight = (float) (bucket.distanceKm / maxDistance * plot.height());
            if (barHeight > 0) {
                bar.set(cx - barWidth / 2f, plot.bottom - barHeight,
                        cx + barWidth / 2f, plot.bottom);
                canvas.drawRoundRect(bar, dp(3), dp(3), barPaint);
            }
            float cy = (float) (plot.bottom - bucket.consumption / maxConsumption * plot.height());
            if (!lineStarted) {
                linePath.moveTo(cx, cy);
                lineStarted = true;
            } else {
                linePath.lineTo(cx, cy);
            }
            canvas.drawCircle(cx, cy, dp(2.6f), dotPaint);
        }
        canvas.drawPath(linePath, linePaint);

        int step = Math.max(1, (int) Math.ceil(count / 6.0));
        for (int i = 0; i < count; i += step) {
            float cx = plot.left + slot * (i + 0.5f);
            canvas.drawText(buckets.get(i).label, cx, plot.bottom + dp(17), textPaint);
        }
        if ((count - 1) % step != 0) {
            float cx = plot.left + slot * (count - 0.5f);
            canvas.drawText(buckets.get(count - 1).label, cx, plot.bottom + dp(17), textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private static double niceCeil(double value) {
        if (value <= 1) {
            return Math.max(0.5, Math.ceil(value * 10.0) / 10.0);
        }
        double power = Math.pow(10, Math.floor(Math.log10(value)));
        double steps = value / power;
        double nice = steps <= 1 ? 1 : steps <= 2 ? 2 : steps <= 5 ? 5 : 10;
        return nice * power;
    }
}
