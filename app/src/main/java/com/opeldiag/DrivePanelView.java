package com.opeldiag;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import com.opeldiag.core.Alerts;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.util.Locale;

/**
 * Главная приборная панель поездки: скорость в центре, вокруг — обороты,
 * температура ОЖ, расход/топливо/мгновенный расход, напряжение, воздух,
 * нагрузка; снизу — шкалы дросселя и наддува MAP и сводка пути/времени.
 */
public class DrivePanelView extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigValuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private Snapshot live;
    private boolean recording;
    private double distanceKm;
    private double elapsedSec;
    private double drivingSec;
    private double standingSec;
    private double fuelL;
    private double avgCons;
    private double avgSpeed;
    private double instantLph;
    private double instantCons;
    private float gpsSpeedKmh = Float.NaN;
    private float gpsAltitudeM = Float.NaN;
    private float gpsSlopePercent = Float.NaN;

    public DrivePanelView(Context context) {
        super(context);
        bgPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1));
        borderPaint.setColor(Ui.STROKE);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(android.graphics.Color.rgb(32, 46, 59));
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setColor(android.graphics.Color.rgb(64, 86, 106));
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setColor(android.graphics.Color.rgb(35, 49, 62));
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTypeface(Ui.medium(context));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setColor(Ui.TEXT);
        valuePaint.setTypeface(Ui.display(context));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        bigValuePaint.setColor(Ui.TEXT);
        bigValuePaint.setTypeface(Ui.display(context));
        bigValuePaint.setTextAlign(Paint.Align.CENTER);
        unitPaint.setColor(Ui.MUTED);
        unitPaint.setTypeface(Ui.medium(context));
        unitPaint.setTextAlign(Paint.Align.CENTER);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    public void setLive(Snapshot snapshot) {
        if (snapshot != null) {
            live = snapshot;
            invalidate();
        }
    }

    public void setTrip(double distanceKm, double elapsedSec, double drivingSec,
                        double standingSec, double fuelL, double avgCons,
                        double avgSpeed, double instantLph, double instantCons,
                        boolean recording) {
        this.distanceKm = distanceKm;
        this.elapsedSec = elapsedSec;
        this.drivingSec = drivingSec;
        this.standingSec = standingSec;
        this.fuelL = fuelL;
        this.avgCons = avgCons;
        this.avgSpeed = avgSpeed;
        this.instantLph = instantLph;
        this.instantCons = instantCons;
        this.recording = recording;
        invalidate();
    }

    /** GPS-скорость (км/ч), высота (м) и уклон (%, плюс — в гору); NaN — нет данных. */
    public void setGps(float speedKmh, float altitudeM, float slopePercent) {
        gpsSpeedKmh = speedKmh;
        gpsAltitudeM = altitudeM;
        gpsSlopePercent = slopePercent;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float w = getWidth() / density;
        float h = getHeight() / density;
        if (w < 100 || h < 100) {
            return;
        }
        canvas.save();
        canvas.scale(density, density);

        rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        bgPaint.setShader(new LinearGradient(0, 0, 0, h,
                android.graphics.Color.rgb(21, 33, 44),
                android.graphics.Color.rgb(12, 19, 26), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 22, 22, bgPaint);
        bgPaint.setShader(null);
        canvas.drawRoundRect(rect, 22, 22, borderPaint);

        float liveSpeed = number(Sensor.SPEED, 0);
        float liveRpm = number(Sensor.RPM, 0);
        float liveCoolant = number(Sensor.COOLANT, Double.NaN);
        float liveVoltage = number(Sensor.VOLTAGE, Double.NaN);
        float liveLoad = number(Sensor.LOAD, Double.NaN);
        float liveMap = number(Sensor.MAP, Double.NaN);
        float liveThrottle = number(Sensor.THROTTLE, Double.NaN);
        float liveIntake = number(Sensor.INTAKE, Double.NaN);

        drawTopStrip(canvas, w);
        drawRpmGauge(canvas, w * 0.25f, h * 0.20f, Math.min(w * 0.105f, h * 0.07f),
                liveRpm, h * 0.10f);
        drawCoolantGauge(canvas, w * 0.75f, h * 0.20f, Math.min(w * 0.105f, h * 0.07f),
                liveCoolant, h * 0.10f);
        drawSpeedDial(canvas, w / 2f, h * 0.48f, Math.min(w * 0.23f, h * 0.155f),
                liveSpeed);

        float sideTop = h * 0.35f;
        float sideStep = h * 0.10f;
        float leftX = w * 0.145f;
        float rightX = w * 0.855f;
        drawSideStat(canvas, leftX, sideTop, "РАСХОД",
                Double.isNaN(avgCons) ? "—" : String.format(Locale.US, "%.1f", avgCons),
                "л/100 км", Ui.ACCENT, -1f);
        drawSideStat(canvas, leftX, sideTop + sideStep, "ТОПЛИВО",
                String.format(Locale.US, "%.2f", fuelL), "л", Ui.TEXT, -1f);
        boolean moving = liveSpeed > 5f && !Double.isNaN(instantCons);
        drawSideStat(canvas, leftX, sideTop + sideStep * 2f, "МГНОВ. РАСХОД",
                moving ? String.format(Locale.US, "%.1f", instantCons)
                        : String.format(Locale.US, "%.1f", instantLph),
                moving ? "л/100 км" : "л/ч", Ui.TEXT, -1f);

        boolean vAlert = !Double.isNaN(liveVoltage) && Alerts.isCritical(Sensor.VOLTAGE, liveVoltage);
        drawSideStat(canvas, rightX, sideTop, "НАПРЯЖЕНИЕ",
                fmtOrDash(liveVoltage, "%.1f"), "В",
                vAlert ? Ui.DANGER_TEXT : Ui.GOOD, -1f);
        drawSideStat(canvas, rightX, sideTop + sideStep, "ВОЗДУХ",
                fmtOrDash(liveIntake, "%.0f"), "°C",
                liveIntake >= Alerts.INTAKE_MAX ? Ui.DANGER_TEXT : Ui.TEXT, -1f);
        drawSideStat(canvas, rightX, sideTop + sideStep * 2f, "НАГРУЗКА",
                fmtOrDash(liveLoad, "%.0f"), "%",
                liveLoad >= 95 ? Ui.WARN : Ui.TEXT,
                Double.isNaN(liveLoad) ? -1f : (float) Math.max(0, Math.min(1, liveLoad / 100.0)));

        drawThrottleBoost(canvas, w, h, liveThrottle, liveMap);
        drawFooter(canvas, w, h);
        canvas.restore();
    }

    private Float number(Sensor sensor, double fallback) {
        if (live == null) {
            return Float.NaN;
        }
        Double value = live.get(sensor);
        return value == null ? (float) fallback : value.floatValue();
    }

    private static String fmtOrDash(float value, String pattern) {
        if (Float.isNaN(value)) {
            return "—";
        }
        return String.format(Locale.US, pattern, value);
    }

    private void drawTopStrip(Canvas canvas, float w) {
        labelPaint.setTextAlign(Paint.Align.LEFT);
        labelPaint.setTextSize(8.5f);
        labelPaint.setColor(Ui.MUTED);
        canvas.drawText("OPELDIAG · ПОЕЗДКА", 18, 21, labelPaint);
        if (recording) {
            dotPaint.setColor(Ui.DANGER);
            canvas.drawCircle(w - 98, 17, 3.3f, dotPaint);
            labelPaint.setColor(Ui.DANGER_TEXT);
            canvas.drawText("ЗАПИСЬ ИДЁТ", w - 90, 20, labelPaint);
        } else {
            dotPaint.setColor(Ui.MUTED);
            canvas.drawCircle(w - 86, 17, 3.0f, dotPaint);
            labelPaint.setColor(Ui.MUTED);
            canvas.drawText("ЗАПИСЬ ВЫКЛ", w - 78, 20, labelPaint);
        }
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    private void drawRpmGauge(Canvas canvas, float cx, float cy, float r, float rpm,
                              float titleY) {
        drawArcBase(canvas, cx, cy, r, 7f);
        drawArcZone(canvas, cx, cy, r, 7f, 0.75f, 1f, Ui.DANGER);
        float fraction = (float) Math.max(0, Math.min(1, rpm / 6000.0));
        int color = rpm > Alerts.RPM_REDLINE ? Ui.DANGER : Ui.ACCENT;
        if (fraction > 0.002f) {
            drawProgressArc(canvas, cx, cy, r, 7f, fraction, color);
        }
        drawGaugeTitle(canvas, "ОБОРОТЫ", cx, titleY);
        valuePaint.setColor(rpm > Alerts.RPM_REDLINE ? Ui.DANGER_TEXT : Ui.TEXT);
        valuePaint.setTextSize(20);
        canvas.drawText(Float.isNaN(rpm) ? "—" : String.format(Locale.US, "%.0f", rpm),
                cx, cy + 5, valuePaint);
        unitPaint.setTextSize(8.5f);
        canvas.drawText("об/мин", cx, cy + 19, unitPaint);
    }

    private void drawCoolantGauge(Canvas canvas, float cx, float cy, float r, float coolant,
                                  float titleY) {
        drawArcBase(canvas, cx, cy, r, 7f);
        drawArcZone(canvas, cx, cy, r, 7f, 0.8125f, 1f, Ui.DANGER);
        float fraction = Float.isNaN(coolant) ? 0f
                : (float) Math.max(0, Math.min(1, (coolant - 40.0) / 80.0));
        int color;
        if (coolant >= Alerts.COOLANT_MAX) {
            color = Ui.DANGER;
        } else if (coolant >= 95) {
            color = Ui.WARN;
        } else {
            color = Ui.GOOD;
        }
        if (fraction > 0.002f) {
            drawProgressArc(canvas, cx, cy, r, 7f, fraction, color);
        }
        drawGaugeTitle(canvas, "ОХЛАЖДЕНИЕ", cx, titleY);
        valuePaint.setColor(coolant >= Alerts.COOLANT_MAX ? Ui.DANGER_TEXT : Ui.TEXT);
        valuePaint.setTextSize(20);
        canvas.drawText(Float.isNaN(coolant) ? "—" : String.format(Locale.US, "%.0f", coolant),
                cx, cy + 5, valuePaint);
        unitPaint.setTextSize(8.5f);
        canvas.drawText("°C", cx, cy + 19, unitPaint);
    }

    private void drawSpeedDial(Canvas canvas, float cx, float cy, float r, float speed) {
        drawArcBase(canvas, cx, cy, r, 10f);
        for (int i = 0; i <= 10; i++) {
            double angle = Math.toRadians(135 + 270.0 * i / 10.0);
            float inner = r - 8;
            float outer = r - 3;
            float x1 = cx + (float) (Math.cos(angle) * inner);
            float y1 = cy + (float) (Math.sin(angle) * inner);
            float x2 = cx + (float) (Math.cos(angle) * outer);
            float y2 = cy + (float) (Math.sin(angle) * outer);
            canvas.drawLine(x1, y1, x2, y2, tickPaint);
        }
        float fraction = (float) Math.max(0, Math.min(1, speed / 200.0));
        if (fraction > 0.002f) {
            drawProgressArc(canvas, cx, cy, r, 10f, fraction, Ui.ACCENT);
        }
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(8.5f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("СКОРОСТЬ", cx, cy - r * 0.56f, labelPaint);
        bigValuePaint.setColor(speed > 180 ? Ui.WARN : Ui.TEXT);
        bigValuePaint.setTextSize(r * 0.76f);
        canvas.drawText(Float.isNaN(speed) ? "—" : String.format(Locale.US, "%.0f", speed),
                cx, cy + r * 0.20f, bigValuePaint);
        unitPaint.setTextSize(9.5f);
        unitPaint.setColor(Ui.MUTED);
        canvas.drawText("км/ч", cx, cy + r * 0.40f, unitPaint);
        labelPaint.setTextSize(8.5f);
        canvas.drawText(String.format(Locale.US, "средняя %.1f км/ч", avgSpeed),
                cx, cy + r * 0.63f, labelPaint);
    }

    private void drawSideStat(Canvas canvas, float cx, float top, String caption,
                              String value, String unit, int valueColor, float barFraction) {
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(7.6f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(caption, cx, top + 8, labelPaint);
        valuePaint.setColor(valueColor);
        valuePaint.setTextSize(20);
        canvas.drawText(value, cx, top + 28, valuePaint);
        unitPaint.setColor(Ui.MUTED);
        unitPaint.setTextSize(8f);
        canvas.drawText(unit, cx, top + 40, unitPaint);
        if (barFraction >= 0) {
            float barW = 52;
            float x = cx - barW / 2f;
            float y = top + 46;
            fillTrack.setColor(android.graphics.Color.rgb(32, 46, 59));
            fillTrack.setStyle(Paint.Style.FILL);
            rect.set(x, y, x + barW, y + 2.8f);
            canvas.drawRoundRect(rect, 2, 2, fillTrack);
            fillArc.setColor(barFraction > 0.8f ? Ui.WARN : Ui.ACCENT);
            fillArc.setStyle(Paint.Style.FILL);
            rect.set(x, y, x + barW * Math.max(0.03f, barFraction), y + 2.8f);
            canvas.drawRoundRect(rect, 2, 2, fillArc);
        }
    }

    private void drawArcBase(Canvas canvas, float cx, float cy, float r, float stroke) {
        rect.set(cx - r, cy - r, cx + r, cy + r);
        trackPaint.setStrokeWidth(stroke);
        canvas.drawArc(rect, 135, 270, false, trackPaint);
    }

    private void drawProgressArc(Canvas canvas, float cx, float cy, float r, float stroke,
                                 float fraction, int color) {
        rect.set(cx - r, cy - r, cx + r, cy + r);
        glowPaint.setColor((color & 0x00FFFFFF) | 0x28000000);
        glowPaint.setStrokeWidth(stroke + 5);
        canvas.drawArc(rect, 135, 270 * fraction, false, glowPaint);
        arcPaint.setColor(color);
        arcPaint.setStrokeWidth(stroke);
        canvas.drawArc(rect, 135, 270 * fraction, false, arcPaint);
    }

    private void drawArcZone(Canvas canvas, float cx, float cy, float r, float stroke,
                             float from, float to, int color) {
        rect.set(cx - r, cy - r, cx + r, cy + r);
        arcPaint.setColor((color & 0x00FFFFFF) | 0x66000000);
        arcPaint.setStrokeWidth(stroke * 0.55f);
        canvas.drawArc(rect, 135 + 270 * from, 270 * (to - from), false, arcPaint);
    }

    private void drawGaugeTitle(Canvas canvas, String title, float cx, float y) {
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(7.8f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(title, cx, y, labelPaint);
    }

    private void drawThrottleBoost(Canvas canvas, float w, float h, float throttle, float map) {
        float left = 14;
        float right = w - 14;
        float top = h * 0.65f;
        float bottom = h * 0.905f;
        rect.set(left, top, right, bottom);
        fillTrack.setColor(android.graphics.Color.rgb(13, 21, 29));
        fillTrack.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, 14, 14, fillTrack);
        borderPaint.setStrokeWidth(1);
        borderPaint.setColor(Ui.STROKE);
        canvas.drawRoundRect(rect, 14, 14, borderPaint);

        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(7.6f);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("ТЯГА · ДРОССЕЛЬ И НАДДУВ", left + 12, top + 13, labelPaint);

        float x1 = left + 8;
        float x2 = right - 8;
        float fractionThrottle = Float.isNaN(throttle) ? 0f
                : (float) Math.max(0, Math.min(1, throttle / 100.0));
        int throttleColor = throttle >= 90 ? Ui.WARN : Ui.ACCENT;
        drawBarRow(canvas, x1, x2, top + 29, "ДРОССЕЛЬ",
                Float.isNaN(throttle) ? "—" : String.format(Locale.US, "%.0f %%", throttle),
                fractionThrottle, throttleColor, -1f);

        float fractionMap = Float.isNaN(map) ? 0f
                : (float) Math.max(0, Math.min(1, map / 250.0));
        int mapColor = map > Alerts.MAP_MAX ? Ui.DANGER : Ui.GOOD;
        drawBarRow(canvas, x1, x2, top + 52, "ВПУСК MAP",
                Float.isNaN(map) ? "—" : String.format(Locale.US, "%.0f кПа", map),
                fractionMap, mapColor, (float) (Alerts.MAP_MAX / 250.0));

        float dividerY = top + 70;
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setColor(android.graphics.Color.rgb(31, 45, 58));
        gridPaint.setStrokeWidth(1);
        canvas.drawLine(x1, dividerY, x2, dividerY, gridPaint);

        float gap = 5;
        float tileTop = top + 76;
        float tileHeight = 39;
        float tileWidth = (x2 - x1 - gap * 2f) / 3f;

        boolean hasSpeed = !Float.isNaN(gpsSpeedKmh);
        drawGpsTile(canvas, x1, tileTop, tileWidth, tileHeight, "GPS",
                hasSpeed ? String.format(Locale.US, "%.0f км/ч", gpsSpeedKmh) : "—",
                hasSpeed ? Ui.ACCENT : Ui.MUTED, Ui.ACCENT);

        boolean hasAlt = !Float.isNaN(gpsAltitudeM);
        drawGpsTile(canvas, x1 + (tileWidth + gap), tileTop, tileWidth, tileHeight, "ВЫСОТА",
                hasAlt ? String.format(Locale.US, "%.0f м", gpsAltitudeM) : "—",
                hasAlt ? Ui.TEXT : Ui.MUTED, Ui.GOOD);

        int slopeColor;
        String slopeText;
        if (Float.isNaN(gpsSlopePercent)) {
            slopeColor = Ui.MUTED;
            slopeText = "—";
        } else {
            float absSlope = Math.abs(gpsSlopePercent);
            slopeColor = absSlope >= 8 ? Ui.WARN : Ui.GOOD;
            String sign = gpsSlopePercent > 0.05f ? "+" : "";
            slopeText = String.format(Locale.US, "%s%.1f %%", sign, gpsSlopePercent);
        }
        drawGpsTile(canvas, x1 + (tileWidth + gap) * 2f, tileTop, tileWidth, tileHeight, "УКЛОН",
                slopeText, slopeColor, slopeColor);
    }

    private void drawGpsTile(Canvas canvas, float left, float top, float width, float height,
                             String caption, String value, int valueColor, int dotColor) {
        rect.set(left, top, left + width, top + height);
        fillTrack.setColor(android.graphics.Color.rgb(19, 33, 44));
        fillTrack.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, 9, 9, fillTrack);
        borderPaint.setStrokeWidth(1);
        borderPaint.setColor(android.graphics.Color.rgb(34, 53, 67));
        canvas.drawRoundRect(rect, 9, 9, borderPaint);

        dotPaint.setColor(dotColor);
        canvas.drawCircle(left + 8, top + 10, 1.9f, dotPaint);
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(6.8f);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        drawFittedText(canvas, caption, left + 13, top + 12.5f,
                labelPaint, Math.max(10, width - 20));

        valuePaint.setColor(valueColor);
        valuePaint.setTextSize(12.5f);
        valuePaint.setTextAlign(Paint.Align.LEFT);
        drawFittedText(canvas, value, left + 8, top + 30,
                valuePaint, Math.max(10, width - 16));
        valuePaint.setTextAlign(Paint.Align.CENTER);
    }

    /** Рисует текст и при необходимости уменьшает кегль, чтобы он влез в ширину. */
    private void drawFittedText(Canvas canvas, String text, float x, float baseline,
                                Paint paint, float maxWidth) {
        float original = paint.getTextSize();
        float measured = paint.measureText(text);
        if (measured > maxWidth && measured > 0) {
            paint.setTextSize(Math.max(4f, original * maxWidth / measured));
        }
        canvas.drawText(text, x, baseline, paint);
        paint.setTextSize(original);
    }

    private void drawBarRow(Canvas canvas, float x1, float x2, float labelY, String label,
                            String value, float fraction, int color, float dangerFrom) {
        labelPaint.setColor(Ui.MUTED);
        labelPaint.setTextSize(8.4f);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(label, x1, labelY, labelPaint);
        labelPaint.setColor(Ui.TEXT);
        labelPaint.setTextSize(9.5f);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(value, x2, labelY, labelPaint);
        float barTop = labelY + 6;
        float barHeight = 8f;
        rect.set(x1, barTop, x2, barTop + barHeight);
        fillTrack.setColor(android.graphics.Color.rgb(32, 46, 59));
        fillTrack.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, 4, 4, fillTrack);
        if (dangerFrom > 0) {
            fillArc.setColor((Ui.DANGER & 0x00FFFFFF) | 0x55000000);
            fillArc.setStyle(Paint.Style.FILL);
            float dx = x1 + (x2 - x1) * dangerFrom;
            rect.set(dx, barTop, x2, barTop + barHeight);
            canvas.drawRoundRect(rect, 4, 4, fillArc);
        }
        if (fraction > 0.005f) {
            fillArc.setColor(color);
            fillArc.setStyle(Paint.Style.FILL);
            rect.set(x1, barTop, x1 + (x2 - x1) * fraction, barTop + barHeight);
            canvas.drawRoundRect(rect, 4, 4, fillArc);
        }
        labelPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawFooter(Canvas canvas, float w, float h) {
        float left = 14;
        float colWidth = (w - 28) / 4f;
        float maxText = Math.max(20f, colWidth - 4f);
        float footerTop = h * 0.905f;
        float footerHeight = Math.max(30f, h - footerTop);
        float labelSize = Math.min(9.4f, Math.max(8.2f, footerHeight * 0.18f));
        float valueSize = Math.min(18.5f, Math.max(14.5f, footerHeight * 0.37f));
        float labelBaseline = footerTop + footerHeight * 0.42f;
        float valueBaseline = footerTop + footerHeight * 0.88f;
        String[] labels = {"ПУТЬ", "ВСЕГО", "В ДВИЖ.", "СТОЯНКА"};
        String[] values = {
                String.format(Locale.US, "%.1f км", distanceKm),
                formatTime(elapsedSec),
                formatTime(drivingSec),
                formatTime(standingSec)
        };
        int[] colors = {Ui.ACCENT, Ui.TEXT, Ui.GOOD, Ui.WARN};
        for (int i = 0; i < 4; i++) {
            float cx = left + colWidth * (i + 0.5f);
            labelPaint.setColor(Ui.MUTED);
            labelPaint.setTextSize(labelSize);
            labelPaint.setTextAlign(Paint.Align.CENTER);
            drawFittedText(canvas, labels[i], cx, labelBaseline, labelPaint, maxText);
            valuePaint.setColor(colors[i]);
            valuePaint.setTextSize(valueSize);
            valuePaint.setTextAlign(Paint.Align.CENTER);
            drawFittedText(canvas, values[i], cx, valueBaseline, valuePaint, maxText);
        }
        labelPaint.setTextAlign(Paint.Align.LEFT);
    }

    private static String formatTime(double seconds) {
        long totalMinutes = Math.max(0, Math.round(seconds / 60.0));
        return String.format(Locale.US, "%d:%02d", totalMinutes / 60, totalMinutes % 60);
    }
}
