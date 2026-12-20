package com.opeldiag;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.opeldiag.core.Sensor;

import java.util.Locale;

/** Общие вещи для экранов: палитра, карточки, кнопки, шрифты и формат значений. */
public final class Ui {

    public static final int BG = Color.rgb(8, 12, 17);
    public static final int SURFACE = Color.rgb(17, 24, 32);
    public static final int SURFACE_HIGH = Color.rgb(24, 34, 45);
    public static final int PANEL = Color.rgb(13, 19, 26);
    public static final int STROKE = Color.rgb(38, 53, 67);
    public static final int TEXT = Color.rgb(241, 246, 250);
    public static final int MUTED = Color.rgb(141, 160, 177);
    public static final int ACCENT = Color.rgb(0, 224, 245);
    public static final int ACCENT_SOFT = Color.rgb(0, 46, 56);
    public static final int ON_ACCENT = Color.rgb(4, 26, 31);
    public static final int GOOD = Color.rgb(88, 235, 158);
    public static final int WARN = Color.rgb(255, 184, 77);
    public static final int DANGER = Color.rgb(255, 99, 99);
    public static final int DANGER_TEXT = Color.rgb(255, 205, 205);
    public static final int WARN_SOFT = Color.rgb(58, 43, 16);
    public static final int DANGER_SOFT = Color.rgb(58, 24, 26);
    public static final int GOOD_SOFT = Color.rgb(15, 46, 33);

    public static final int[] CHART_COLORS = {
            Color.rgb(0, 224, 245), Color.rgb(255, 170, 51), Color.rgb(88, 235, 158),
            Color.rgb(255, 214, 102), Color.rgb(190, 132, 255), Color.rgb(255, 107, 107),
            Color.rgb(92, 169, 255), Color.rgb(184, 222, 138), Color.rgb(255, 145, 120)
    };

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    public static Typeface display(Context context) {
        return Typeface.create("sans-serif-condensed", Typeface.BOLD);
    }

    public static Typeface medium(Context context) {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface mono(Context context) {
        return Typeface.MONOSPACE;
    }

    /** Скруглённый прямоугольник без ripple. */
    public static GradientDrawable rounded(Context context, float radiusDp, int fill,
                                           int strokeColor, float strokeDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radiusDp));
        if (strokeDp > 0) {
            shape.setStroke(dp(context, strokeDp), strokeColor);
        }
        return shape;
    }

    public static GradientDrawable card(Context context, float radiusDp, int fill, int strokeColor) {
        return rounded(context, radiusDp, fill, strokeColor, 1f);
    }

    /** Карточка/кнопка с ripple, обрезанным по скруглению. */
    public static Drawable clickable(Context context, float radiusDp, int fill,
                                     int strokeColor, int rippleColor) {
        GradientDrawable content = rounded(context, radiusDp, fill, strokeColor, 1f);
        GradientDrawable mask = rounded(context, radiusDp, Color.WHITE, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    /** То же, но с мягким градиентом colors (сверху-слева → снизу-справа). */
    public static Drawable clickableGradient(Context context, float radiusDp, int[] colors,
                                             int strokeColor, int rippleColor) {
        GradientDrawable content = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, colors);
        content.setCornerRadius(dp(context, radiusDp));
        content.setStroke(dp(context, 1), strokeColor);
        GradientDrawable mask = rounded(context, radiusDp, Color.WHITE, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static GradientDrawable pill(Context context, int fill, int textColor) {
        return rounded(context, 100f, fill, 0, 0);
    }

    public static TextView text(Context context, String text, float size, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    public static TextView caption(Context context, String text) {
        TextView view = text(context, text, 11, MUTED);
        view.setTypeface(medium(context));
        view.setLetterSpacing(0.12f);
        view.setAllCaps(true);
        return view;
    }

    public static TextView title(Context context, String text) {
        TextView view = text(context, text, 19, TEXT);
        view.setTypeface(display(context));
        view.setLetterSpacing(0.03f);
        view.setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 4));
        return view;
    }

    public static Button button(Context context, String text, View.OnClickListener listener) {
        return styleButton(context, text, listener, false);
    }

    public static Button primaryButton(Context context, String text, View.OnClickListener listener) {
        return styleButton(context, text, listener, true);
    }

    private static Button styleButton(Context context, String text,
                                      View.OnClickListener listener, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(primary ? 15 : 14);
        button.setTypeface(primary ? display(context) : medium(context));
        button.setTextColor(primary ? ON_ACCENT : TEXT);
        button.setMinHeight(dp(context, primary ? 48 : 44));
        button.setMinimumHeight(dp(context, primary ? 48 : 44));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6));
        button.setGravity(Gravity.CENTER);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setElevation(0);
        if (primary) {
            button.setBackground(clickable(context, 14, ACCENT, 0, 0x55000000));
        } else {
            button.setBackground(clickable(context, 13, SURFACE_HIGH, STROKE, 0x33FFFFFF));
        }
        button.setOnClickListener(listener);
        return button;
    }

    public static Button smallButton(Context context, String text, View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setTypeface(medium(context));
        button.setTextColor(TEXT);
        button.setMinHeight(dp(context, 36));
        button.setMinimumHeight(dp(context, 36));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 4), dp(context, 2), dp(context, 4), dp(context, 2));
        button.setGravity(Gravity.CENTER);
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setBackground(clickable(context, 10, SURFACE_HIGH, STROKE, 0x33FFFFFF));
        button.setOnClickListener(listener);
        return button;
    }

    /** Фон поля ввода: обычный и с бирюзовой рамкой в фокусе. */
    public static Drawable inputBackground(Context context) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = rounded(context, 12, SURFACE_HIGH, ACCENT, 1.3f);
        GradientDrawable normal = rounded(context, 12, SURFACE_HIGH, STROKE, 1f);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    public static void styleInput(Context context, EditText field) {
        field.setBackground(inputBackground(context));
        field.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        field.setTextColor(TEXT);
        field.setHintTextColor(MUTED);
        field.setTextSize(15);
        field.setSingleLine(true);
        field.setMinHeight(dp(context, 44));
    }

    public static EditText numberInput(Context context, String text, int decimals) {
        EditText field = new EditText(context);
        int type = InputType.TYPE_CLASS_NUMBER;
        if (decimals > 0) {
            type |= InputType.TYPE_NUMBER_FLAG_DECIMAL;
        }
        field.setInputType(type);
        if (text != null) {
            field.setText(text);
        }
        styleInput(context, field);
        return field;
    }

    public static void styleCheckBox(CheckBox box) {
        box.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{ACCENT, MUTED}));
        box.setTextColor(TEXT);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams smallParams(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        int m = dp(context, 3);
        params.setMargins(m, m, m, m);
        return params;
    }

    public static LinearLayout.LayoutParams weight(int weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    public static LinearLayout row(Context context, View... views) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (View view : views) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            params.setMargins(dp(context, 2), dp(context, 2), dp(context, 2), dp(context, 2));
            row.addView(view, params);
        }
        return row;
    }

    public static String value(Sensor sensor, Double value) {
        if (value == null || Double.isNaN(value)) {
            return "—";
        }
        return String.format(Locale.US, "%." + sensor.decimals + "f", value);
    }

    public static LinearLayout screen(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 12));
        return root;
    }

    public static TextView status(Context context) {
        TextView view = text(context, "", 12, MUTED);
        view.setTypeface(medium(context));
        view.setPadding(dp(context, 4), 0, dp(context, 4), dp(context, 8));
        return view;
    }

    public static TextView centered(Context context, String text, float size, int color) {
        TextView view = text(context, text, size, color);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    /** Красная плашка предупреждений; по умолчанию скрыта. */
    public static TextView warningBanner(Context context) {
        TextView view = text(context, "", 12.5f, DANGER_TEXT);
        view.setTypeface(medium(context));
        view.setLineSpacing(dp(context, 2), 1f);
        view.setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9));
        view.setBackground(rounded(context, 12, DANGER_SOFT, DANGER, 1f));
        view.setVisibility(View.GONE);
        return view;
    }

    public static void showWarning(TextView banner, String warnings) {
        if (banner == null) {
            return;
        }
        if (warnings == null || warnings.trim().isEmpty()) {
            banner.setVisibility(View.GONE);
        } else {
            banner.setText("⚠  " + warnings);
            banner.setVisibility(View.VISIBLE);
        }
    }
}
