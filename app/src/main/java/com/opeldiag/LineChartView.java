package com.opeldiag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * График с несколькими сериями. В живом режиме окно задаёт экран,
 * в статическом — работают щипок (ось X), перетаскивание и курсор по тапу.
 * Несколько серий рисуются каждая в своём масштабе, значения — в легенде.
 */
public class LineChartView extends View {

    public static final class Series {
        public final String name;
        public final String unit;
        public final int decimals;
        public final int color;
        public final List<Float> xs = new ArrayList<>();
        public final List<Float> ys = new ArrayList<>();

        public Series(String name, String unit, int decimals, int color) {
            this.name = name;
            this.unit = unit;
            this.decimals = decimals;
            this.color = color;
        }

        public void add(float x, float y) {
            xs.add(x);
            ys.add(y);
        }

        public void clear() {
            xs.clear();
            ys.clear();
        }
    }

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path fillPath = new Path();
    private final RectF plot = new RectF();
    private final RectF card = new RectF();
    private final ScaleGestureDetector scaleDetector;
    private final int touchSlop;

    private List<Series> series = new ArrayList<>();
    private boolean realtime;
    private float viewStart = 0f;
    private float viewEnd = 60f;
    private float dataMinX = 0f;
    private float dataMaxX = 60f;
    private float yZoom = 1f;
    private boolean cursorSet;
    private float cursorTime;
    private float downX;
    private float downY;
    private float downViewStart;
    private float downViewEnd;
    private boolean moved;

    public LineChartView(Context context) {
        super(context);
        gridPaint.setColor(Color.rgb(34, 48, 61));
        gridPaint.setStrokeWidth(dp(1));
        textPaint.setColor(Ui.MUTED);
        textPaint.setTextSize(sp(10));
        textPaint.setTypeface(Ui.medium(context));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2.2f));
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        bgPaint.setColor(Ui.SURFACE);
        borderPaint.setColor(Ui.STROKE);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1));
        fillPaint.setStyle(Paint.Style.FILL);
        cursorPaint.setColor(Ui.WARN);
        cursorPaint.setStrokeWidth(dp(1.2f));
        cursorPaint.setStyle(Paint.Style.STROKE);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (realtime || plot.width() <= 0) {
                            return false;
                        }
                        zoomAt(detector.getFocusX(), detector.getScaleFactor());
                        return true;
                    }
                });
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    /** Живой режим: окно [windowStart, windowEnd] в секундах, автоскейл по видимым точкам. */
    public void setLiveData(List<Series> liveSeries, float windowStart, float windowEnd) {
        this.series = liveSeries;
        this.realtime = true;
        this.viewStart = windowStart;
        this.viewEnd = windowEnd;
        this.cursorSet = false;
        invalidate();
    }

    /** Статический лог: весь диапазон, затем зум и перетаскивание. */
    public void setStaticData(List<Series> staticSeries) {
        this.series = new ArrayList<>(staticSeries);
        this.realtime = false;
        this.cursorSet = false;
        this.yZoom = 1f;
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (Series s : this.series) {
            for (float x : s.xs) {
                min = Math.min(min, x);
                max = Math.max(max, x);
            }
        }
        if (min == Float.MAX_VALUE) {
            min = 0f;
            max = 1f;
        }
        if (max - min < 0.2f) {
            max = min + 0.2f;
        }
        dataMinX = min;
        dataMaxX = max;
        viewStart = min;
        viewEnd = max;
        invalidate();
    }

    public void zoomY(float factor) {
        yZoom = Math.max(0.25f, Math.min(20f, yZoom * factor));
        invalidate();
    }

    public void resetZoom() {
        yZoom = 1f;
        cursorSet = false;
        if (!realtime) {
            viewStart = dataMinX;
            viewEnd = dataMaxX;
        }
        invalidate();
    }

    private void zoomAt(float focusX, float scale) {
        float span = viewEnd - viewStart;
        float full = dataMaxX - dataMinX;
        float minSpan = Math.max(0.05f, full / 2000f);
        float newSpan = Math.max(minSpan, Math.min(full, span / scale));
        float frac = (focusX - plot.left) / Math.max(1f, plot.width());
        frac = Math.max(0f, Math.min(1f, frac));
        float anchor = viewStart + frac * span;
        viewStart = anchor - frac * newSpan;
        viewEnd = viewStart + newSpan;
        clampWindow();
    }

    private void clampWindow() {
        float span = Math.min(viewEnd - viewStart, dataMaxX - dataMinX);
        if (span <= 0f) {
            span = 0.2f;
        }
        if (viewStart < dataMinX) {
            viewStart = dataMinX;
        }
        if (viewStart + span > dataMaxX) {
            viewStart = dataMaxX - span;
        }
        viewEnd = viewStart + span;
        if (viewStart < dataMinX) {
            viewStart = dataMinX;
            viewEnd = dataMinX + span;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (realtime) {
            return super.onTouchEvent(event);
        }
        scaleDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                downViewStart = viewStart;
                downViewEnd = viewEnd;
                moved = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                moved = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (scaleDetector.isInProgress() || plot.width() <= 0) {
                    return true;
                }
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                    moved = true;
                }
                if (moved && Math.abs(dx) > touchSlop) {
                    float span = downViewEnd - downViewStart;
                    float shift = -dx / plot.width() * span;
                    viewStart = downViewStart + shift;
                    viewEnd = downViewEnd + shift;
                    float clampedStart = Math.max(dataMinX, Math.min(viewStart, dataMaxX - span));
                    viewStart = clampedStart;
                    viewEnd = clampedStart + span;
                    cursorSet = false;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved && event.getPointerCount() == 1 && plot.width() > 0) {
                    float frac = (event.getX() - plot.left) / plot.width();
                    frac = Math.max(0f, Math.min(1f, frac));
                    cursorTime = viewStart + frac * (viewEnd - viewStart);
                    cursorSet = true;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        card.set(0.5f, 0.5f, getWidth() - 0.5f, getHeight() - 0.5f);
        canvas.drawRoundRect(card, dp(16), dp(16), bgPaint);
        canvas.drawRoundRect(card, dp(16), dp(16), borderPaint);
        int count = series.size();
        int rows = Math.max(1, (count + 1) / 2);
        float top = dp(16) + rows * dp(18);
        plot.set(dp(48), top, getWidth() - dp(14), getHeight() - dp(24));
        if (plot.width() <= 10 || plot.height() <= 10) {
            return;
        }
        if (count == 0) {
            drawCenterText(canvas, "нет выбранных параметров");
            return;
        }
        drawGrid(canvas);
        float valueX = cursorSet ? cursorTime : viewEnd;
        if (cursorSet) {
            float cx = mapX(cursorTime);
            if (cx >= plot.left && cx <= plot.right) {
                canvas.drawLine(cx, plot.top, cx, plot.bottom, cursorPaint);
            }
        }
        int[] cursorValues = new int[count];
        for (int i = 0; i < count; i++) {
            cursorValues[i] = nearestIndex(series.get(i), valueX);
        }

        canvas.save();
        canvas.clipRect(plot);
        for (int i = 0; i < count; i++) {
            drawSeries(canvas, series.get(i));
        }
        canvas.restore();

        drawXAxis(canvas);
        drawYAxis(canvas);
        drawLegend(canvas, valueX, cursorValues);
    }

    private void drawCenterText(Canvas canvas, String text) {
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(sp(13));
        canvas.drawText(text, plot.centerX(), plot.centerY(), textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(sp(10));
    }

    private void drawGrid(Canvas canvas) {
        for (int i = 0; i <= 4; i++) {
            float y = plot.top + plot.height() * i / 4f;
            canvas.drawLine(plot.left, y, plot.right, y, gridPaint);
            float x = plot.left + plot.width() * i / 4f;
            canvas.drawLine(x, plot.top, x, plot.bottom, gridPaint);
        }
    }

    private void drawXAxis(Canvas canvas) {
        textPaint.setTextAlign(Paint.Align.CENTER);
        float span = viewEnd - viewStart;
        for (int i = 0; i <= 4; i++) {
            float t = viewStart + span * i / 4f;
            float x = plot.left + plot.width() * i / 4f;
            canvas.drawText(formatTime(t), x, plot.bottom + dp(15), textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawYAxis(Canvas canvas) {
        textPaint.setTextAlign(Paint.Align.RIGHT);
        boolean single = series.size() == 1;
        double min = 0;
        double max = 1;
        if (single) {
            Series s = series.get(0);
            Range range = rangeFor(s, viewStart, viewEnd);
            min = range.min;
            max = range.max;
        }
        for (int i = 0; i <= 2; i++) {
            float y = plot.top + plot.height() * i / 2f;
            String label;
            if (single) {
                double value = max - (max - min) * i / 2.0;
                label = String.format(Locale.US, "%." + series.get(0).decimals + "f", value);
            } else {
                label = (100 - i * 50) + "%";
            }
            canvas.drawText(label, plot.left - dp(4), y + dp(3), textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawSeries(Canvas canvas, Series s) {
        Range range = rangeFor(s, viewStart, viewEnd);
        int start = lowerBound(s.xs, viewStart);
        int end = upperBound(s.xs, viewEnd);
        if (start > 0) {
            start--;
        }
        int visible = end - start + 1;
        int step = Math.max(1, visible / Math.max(1, (int) (plot.width() * 1.5f)));
        linePaint.setColor(s.color);
        fillPaint.setColor((s.color & 0x00FFFFFF) | 0x1E000000);
        boolean single = series.size() == 1;
        path.reset();
        fillPath.reset();
        boolean started = false;
        float lastX = 0;
        for (int i = start; i <= end && i < s.xs.size(); i += step) {
            float xVal = s.xs.get(i);
            float yVal = s.ys.get(i);
            if (Float.isNaN(yVal)) {
                started = false;
                if (single) {
                    fillPath.reset();
                }
                continue;
            }
            float px = mapX(xVal);
            float py = mapY(yVal, range);
            if (!started) {
                path.moveTo(px, py);
                if (single) {
                    fillPath.reset();
                    fillPath.moveTo(px, plot.bottom);
                    fillPath.lineTo(px, py);
                }
                started = true;
            } else {
                path.lineTo(px, py);
                if (single) {
                    fillPath.lineTo(px, py);
                }
            }
            lastX = px;
        }
        if (started) {
            if (single) {
                fillPath.lineTo(lastX, plot.bottom);
                fillPath.close();
                canvas.drawPath(fillPath, fillPaint);
            }
            canvas.drawPath(path, linePaint);
        }
    }

    private float mapX(float x) {
        return plot.left + (x - viewStart) / Math.max(1e-6f, viewEnd - viewStart) * plot.width();
    }

    private float mapY(float value, Range range) {
        return (float) (plot.bottom
                - (value - range.min) / Math.max(1e-6f, range.max - range.min) * plot.height());
    }

    private Range rangeFor(Series s, float from, float to) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (int i = 0; i < s.xs.size(); i++) {
            float x = s.xs.get(i);
            float y = s.ys.get(i);
            if (x < from || x > to || Float.isNaN(y)) {
                continue;
            }
            if (y < min) {
                min = y;
            }
            if (y > max) {
                max = y;
            }
        }
        if (min == Double.MAX_VALUE) {
            min = 0;
            max = 1;
        }
        double center = (min + max) / 2.0;
        double half = Math.max((max - min) / 2.0 / yZoom, 0.5);
        if (max - min < 1e-9) {
            half = Math.max(0.5, Math.abs(max) * 0.1);
        }
        return new Range(center - half, center + half);
    }

    private void drawLegend(Canvas canvas, float valueX, int[] cursorValues) {
        int count = series.size();
        float colWidth = (plot.right - plot.left) / (count == 1 ? 1 : 2);
        for (int i = 0; i < count; i++) {
            Series s = series.get(i);
            int col = count == 1 ? 0 : i % 2;
            int row = count == 1 ? 0 : i / 2;
            float left = plot.left + col * colWidth;
            float baseline = dp(21) + row * dp(18);
            float lineY = baseline - dp(3.5f);
            linePaint.setColor(s.color);
            canvas.drawLine(left, lineY, left + dp(14), lineY, linePaint);
            Double value = valueAt(s, valueX, cursorValues[i]);
            String text = s.name + ": " + (value == null ? "—"
                    : String.format(Locale.US, "%." + s.decimals + "f", value) + " " + s.unit);
            textPaint.setColor(Ui.TEXT);
            canvas.drawText(ellipsize(text, colWidth - dp(20)), left + dp(18), baseline, textPaint);
        }
        textPaint.setColor(Ui.MUTED);
        if (cursorSet) {
            textPaint.setColor(Ui.WARN);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.format(Locale.US, "t = %.2f с", cursorTime),
                    plot.right - dp(8), plot.top + dp(14), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(Ui.MUTED);
        }
    }

    private String ellipsize(String text, float width) {
        if (textPaint.measureText(text) <= width) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && textPaint.measureText(cut + "…") > width) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "…";
    }

    private Double valueAt(Series s, float x, int index) {
        if (index < 0 || index >= s.xs.size()) {
            return null;
        }
        float tolerance = Math.max(0.5f, (viewEnd - viewStart) * 0.05f);
        if (Math.abs(s.xs.get(index) - x) > tolerance && x > viewEnd) {
            return null;
        }
        float y = s.ys.get(index);
        return Float.isNaN(y) ? null : (double) y;
    }

    private int nearestIndex(Series s, float target) {
        if (s.xs.isEmpty()) {
            return -1;
        }
        int lo = 0;
        int hi = s.xs.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (s.xs.get(mid) < target) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        int best = lo;
        if (lo > 0) {
            float d1 = Math.abs(s.xs.get(lo) - target);
            float d0 = Math.abs(s.xs.get(lo - 1) - target);
            if (d0 < d1) {
                best = lo - 1;
            }
        }
        return best;
    }

    private static int lowerBound(List<Float> xs, float value) {
        int lo = 0;
        int hi = xs.size();
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (xs.get(mid) < value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static int upperBound(List<Float> xs, float value) {
        int lo = 0;
        int hi = xs.size();
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (xs.get(mid) <= value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return Math.max(0, lo - 1);
    }

    private static String formatTime(float seconds) {
        if (seconds < 0) {
            seconds = 0;
        }
        if (seconds >= 60f) {
            int total = Math.round(seconds);
            return String.format(Locale.US, "%d:%02d", total / 60, total % 60);
        }
        return String.format(Locale.US, "%.1f с", seconds);
    }

    private static final class Range {
        final double min;
        final double max;

        Range(double min, double max) {
            this.min = min;
            this.max = max;
        }
    }
}
