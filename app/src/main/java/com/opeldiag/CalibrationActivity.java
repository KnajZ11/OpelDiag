package com.opeldiag;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.opeldiag.core.EngineConfig;
import com.opeldiag.core.EnginePreset;
import com.opeldiag.core.FuelCalibration;

import java.util.List;
import java.util.Locale;

/** Калибровка двигателя и расхода топлива, цена топлива и демо-режим. */
public class CalibrationActivity extends BaseActivity {

    private EnginePreset selectedPreset;
    private TextView presetButton;
    private TextView presetSummary;
    private EditText volumeField;
    private EditText cylindersField;
    private EditText powerField;
    private EditText torqueField;
    private EditText veIdleField;
    private EditText veHighField;
    private EditText rpmLowField;
    private EditText rpmHighField;
    private EditText lambdaField;
    private EditText factorCityField;
    private EditText factorHighwayField;
    private EditText priceField;
    private TankBlock cityBlock;
    private TankBlock highwayBlock;
    private CheckBox dieselBox;
    private CheckBox turboBox;
    private CheckBox demoBox;

    /** Один блок калибровки по баку: город или трасса. */
    private static final class TankBlock {
        final boolean city;
        final EditText distance;
        final EditText fuel;
        final TextView actual;
        final TextView shownValue;
        final TextView shownSub;
        double baseShownConsumption = Double.NaN;
        TextView result;
        Button apply;

        TankBlock(boolean city, EditText distance, EditText fuel,
                  TextView actual, TextView shownValue, TextView shownSub) {
            this.city = city;
            this.distance = distance;
            this.fuel = fuel;
            this.actual = actual;
            this.shownValue = shownValue;
            this.shownSub = shownSub;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        selectedPreset = Settings.preset(this);
        setTitle("Калибровка");
        setContentView(buildLayout());
        updatePresetButton();
    }

    private ScrollView buildLayout() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 24));

        // --- Инструкция по калибровке ---
        LinearLayout guideCard = addCard(content, "Калибровка по баку");
        addGuideStep(guideCard, "1", "На полном баке (до отсечки) открой «Поездка», введи "
                + "пробег с одометра и нажми «Начать поездку» (или «Сбросить поездку» при "
                + "уже идущей записи) — значение станет стартом.");
        addGuideStep(guideCard, "2", "Езди как обычно.");
        addGuideStep(guideCard, "3", "На следующей заправке введи новый пробег — приложение покажет "
                + "разницу по одометру и путь, который насчитало по скорости (PID 0D).");
        addGuideStep(guideCard, "4", "Ниже два блока — «Город» и «Трасса». Введи пробег и "
                + "количество топлива: факт и новый расход по приложению посчитаются сами, "
                + "нажми «Записать поправку».");

        cityBlock = createTankBlock(content, true);
        highwayBlock = createTankBlock(content, false);

        // --- Двигатель ---
        LinearLayout engineCard = addCard(content, "Двигатель");
        engineCard.addView(buildPresetPicker(), Ui.matchWrap());

        volumeField = decimalField(Settings.volume(this), 3);
        cylindersField = intField(Settings.cylinders(this));
        addPair(engineCard,
                fieldCell("Объём, л", volumeField),
                fieldCell("Цилиндров", cylindersField));

        powerField = intField(Settings.powerHp(this));
        torqueField = intField(Settings.torqueNm(this));
        addPair(engineCard,
                fieldCell("Мощность, л.с.", powerField),
                fieldCell("Момент, Н·м", torqueField));

        dieselBox = styledCheck("Дизель", Settings.diesel(this));
        turboBox = styledCheck("Турбонаддув", Settings.turbo(this));
        LinearLayout fuelChecks = new LinearLayout(this);
        fuelChecks.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.topMargin = Ui.dp(this, 8);
        fuelChecks.addView(dieselBox, cp);
        fuelChecks.addView(turboBox, cp);
        engineCard.addView(fuelChecks, Ui.matchWrap());

        // --- Наполнение и расчёт ---
        LinearLayout veCard = addCard(content, "Наполнение и расчёт");
        veIdleField = decimalField(Settings.veIdlePct(this), 1);
        veHighField = decimalField(Settings.veHighPct(this), 1);
        addPair(veCard,
                fieldCell("VE холостых, %", veIdleField),
                fieldCell("VE высоких, %", veHighField));

        rpmLowField = decimalField(Settings.veRpmLow(this), 0);
        rpmHighField = decimalField(Settings.veRpmHigh(this), 0);
        addPair(veCard,
                fieldCell("Рост VE, об/мин", rpmLowField),
                fieldCell("Полное VE, об/мин", rpmHighField));

        lambdaField = decimalField(Settings.lambda(this), 2);
        LinearLayout lambdaCell = fieldCell("Lambda под нагрузкой (избыток воздуха)", lambdaField);
        LinearLayout.LayoutParams lambdaParams = Ui.matchWrap();
        lambdaParams.topMargin = Ui.dp(this, 8);
        veCard.addView(lambdaCell, lambdaParams);

        factorCityField = decimalField(Settings.factorCity(this), 2);
        factorHighwayField = decimalField(Settings.factorHighway(this), 2);
        addPair(veCard,
                fieldCell("Поправка город", factorCityField),
                fieldCell("Поправка трасса", factorHighwayField));

        // --- Топливо и прочее ---
        LinearLayout miscCard = addCard(content, "Топливо и демо-режим");
        priceField = decimalField(Settings.price(this), 2);
        LinearLayout priceCell = fieldCell("Цена топлива, BYN/л", priceField);
        LinearLayout.LayoutParams priceParams = Ui.matchWrap();
        priceParams.topMargin = Ui.dp(this, 8);
        miscCard.addView(priceCell, priceParams);
        demoBox = styledCheck("Демо-режим: данные без адаптера и машины", Settings.demo(this));
        LinearLayout.LayoutParams demoParams = Ui.matchWrap();
        demoParams.topMargin = Ui.dp(this, 10);
        miscCard.addView(demoBox, demoParams);

        OdometerCard odometerCard = new OdometerCard(this);
        LinearLayout.LayoutParams odometerParams = Ui.matchWrap();
        odometerParams.bottomMargin = Ui.dp(this, 12);
        content.addView(odometerCard, odometerParams);

        TextView note = Ui.text(this,
                "Паспортные данные двигателей Omega B (объём, цилиндры, мощность, момент, "
                + "топливо, наддув) — из таблиц Википедии (Opel Omega, CC BY-SA 4.0), "
                + "вшиты в приложение и подставляются выбором двигателя без интернета. "
                + "PID и формулы OBD-II — публичный стандарт SAE J1979. VE, обороты роста VE "
                + "и lambda — стартовые оценки для расчёта по MAP, а не паспорт; уточняй их "
                + "по фактическому расходу между заправками. Поправка своя для города и трассы: "
                + "до 60 км/ч действует городская, от 90 км/ч — трассовая, между ними плавный "
                + "переход. Калькулятор по баку — два блока: «Город» и «Трасса»; введи пробег "
                + "и количество топлива — факт посчитается сам, расход по приложению "
                + "подтянется из поездки нужного режима, нажми «Записать поправку». "
                + "Значения блоков хранятся отдельно. "
                + "Цилиндры, мощность и момент в формуле по MAP напрямую не участвуют.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 3), 1f);
        LinearLayout.LayoutParams noteParams = Ui.matchWrap();
        noteParams.topMargin = Ui.dp(this, 10);
        noteParams.leftMargin = Ui.dp(this, 4);
        noteParams.rightMargin = Ui.dp(this, 4);
        content.addView(note, noteParams);

        content.addView(Ui.primaryButton(this, "Сохранить калибровку", v -> save()),
                saveParams());

        scroll.addView(content, Ui.matchWrap());
        return scroll;
    }

    private void addGuideStep(LinearLayout card, String number, String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));

        TextView badge = Ui.text(this, number, 12, Ui.ON_ACCENT);
        badge.setTypeface(Ui.display(this));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(this, 12, Ui.ACCENT, 0, 0));
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 24), Ui.dp(this, 24));
        badgeParams.rightMargin = Ui.dp(this, 10);
        row.addView(badge, badgeParams);

        TextView body = Ui.text(this, text, 12.5f, Ui.TEXT);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        row.addView(body, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row, Ui.matchWrap());
    }

    private LinearLayout addCard(LinearLayout parent, String caption) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        card.setBackground(Ui.card(this, 18, Ui.SURFACE, Ui.STROKE));
        TextView title = Ui.caption(this, caption);
        title.setPadding(0, 0, 0, Ui.dp(this, 8));
        card.addView(title, Ui.matchWrap());
        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.bottomMargin = Ui.dp(this, 12);
        parent.addView(card, params);
        return card;
    }

    private LinearLayout buildPresetPicker() {
        LinearLayout picker = new LinearLayout(this);
        picker.setOrientation(LinearLayout.HORIZONTAL);
        picker.setGravity(Gravity.CENTER_VERTICAL);
        picker.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        picker.setBackground(Ui.clickable(this, 13, Ui.SURFACE_HIGH, Ui.STROKE, 0x33FFFFFF));
        picker.setOnClickListener(v -> choosePreset());

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        presetButton = Ui.text(this, "", 14, Ui.TEXT);
        presetButton.setTypeface(Ui.medium(this));
        presetButton.setLineSpacing(Ui.dp(this, 2), 1f);
        presetSummary = Ui.text(this, "", 11, Ui.MUTED);
        presetSummary.setPadding(0, Ui.dp(this, 3), 0, 0);
        texts.addView(presetButton, Ui.matchWrap());
        texts.addView(presetSummary, Ui.matchWrap());
        picker.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = Ui.text(this, "▾", 20, Ui.ACCENT);
        arrow.setPadding(Ui.dp(this, 8), 0, 0, 0);
        picker.addView(arrow);
        return picker;
    }

    private LinearLayout fieldCell(String label, EditText field) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        if (!label.isEmpty()) {
            TextView caption = Ui.text(this, label, 11, Ui.MUTED);
            caption.setTypeface(Ui.medium(this));
            caption.setPadding(Ui.dp(this, 2), 0, 0, Ui.dp(this, 4));
            cell.addView(caption, Ui.matchWrap());
        } else {
            field.setVisibility(android.view.View.GONE);
        }
        cell.addView(field, Ui.matchWrap());
        return cell;
    }

    private void addPair(LinearLayout card, LinearLayout left, LinearLayout right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = Ui.dp(this, 5);
        lp.topMargin = Ui.dp(this, 8);
        row.addView(left, lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rp.leftMargin = Ui.dp(this, 5);
        rp.topMargin = Ui.dp(this, 8);
        row.addView(right, rp);
        card.addView(row, Ui.matchWrap());
    }

    private LinearLayout.LayoutParams saveParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 50));
        params.topMargin = Ui.dp(this, 4);
        return params;
    }

    private CheckBox styledCheck(String text, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(13.5f);
        box.setChecked(checked);
        box.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.ACCENT, Ui.MUTED}));
        return box;
    }

    private Drawable inputBackground() {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = Ui.rounded(this, 12, Ui.SURFACE_HIGH, Ui.ACCENT, 1.3f);
        GradientDrawable normal = Ui.rounded(this, 12, Ui.SURFACE_HIGH, Ui.STROKE, 1f);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    private void styleField(EditText field) {
        field.setBackground(inputBackground());
        field.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        field.setTextColor(Ui.TEXT);
        field.setTextSize(15);
        field.setSingleLine(true);
        field.setMinHeight(Ui.dp(this, 44));
    }

    private EditText intField(int value) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setText(String.valueOf(value));
        styleField(field);
        return field;
    }

    private EditText decimalField(double value, int decimals) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setText(String.format(Locale.US, "%." + decimals + "f", value));
        styleField(field);
        return field;
    }

    private EditText emptyDecimalField(String hint) {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setHint(hint);
        field.setHintTextColor(Ui.MUTED);
        styleField(field);
        return field;
    }

    private static Double parseOptional(EditText field) {
        if (field == null) {
            return null;
        }
        String text = field.getText().toString().trim().replace(',', '.');
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        persistCalibrationInputs();
    }

    private void persistCalibrationInputs() {
        saveTankBlock(cityBlock);
        saveTankBlock(highwayBlock);
    }

    private void saveTankBlock(TankBlock block) {
        if (block == null) {
            return;
        }
        Settings.saveCalibInputs(this, block.city,
                block.distance.getText().toString().trim(),
                block.fuel.getText().toString().trim(),
                Double.isNaN(block.baseShownConsumption) ? ""
                        : String.format(Locale.US, "%.2f", block.baseShownConsumption));
    }

    /**
     * Блок калибровки по баку для одного режима: город или трасса.
     * Факт по чеку считается сразу при вводе пробега и литров, расход по
     * приложению подтягивается сам из поездки этого режима (не вводится вручную).
     */
    private TankBlock createTankBlock(LinearLayout parent, boolean city) {
        LinearLayout card = addCard(parent,
                city ? "Калибровка по баку · Город" : "Калибровка по баку · Трасса");
        EditText distance = emptyDecimalField("например 320");
        String savedDistance = Settings.calibDistance(this, city);
        if (savedDistance != null) {
            distance.setText(savedDistance);
        } else {
            double lastDistance = lastKnownDistanceKm();
            if (lastDistance > 0) {
                distance.setText(String.format(Locale.US, "%.1f", lastDistance));
            }
        }
        EditText fuel = emptyDecimalField("например 30,5");
        String savedFuel = Settings.calibFuel(this, city);
        if (savedFuel != null) {
            fuel.setText(savedFuel);
        }
        addPair(card,
                fieldCell("Пробег за отрезок, км", distance),
                fieldCell("Количество топлива, л", fuel));

        TextView actual = Ui.text(this, "", 12, Ui.ACCENT);
        actual.setLineSpacing(Ui.dp(this, 2), 1f);
        actual.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(actual, Ui.matchWrap());

        LinearLayout shownCell = new LinearLayout(this);
        shownCell.setOrientation(LinearLayout.VERTICAL);
        TextView shownCaption = Ui.text(this,
                "Расход по приложению (после калибровки), л/100 км", 11, Ui.MUTED);
        shownCaption.setTypeface(Ui.medium(this));
        shownCaption.setPadding(Ui.dp(this, 2), 0, 0, Ui.dp(this, 4));
        shownCell.addView(shownCaption, Ui.matchWrap());
        TextView shownValue = Ui.text(this, "—", 15, Ui.TEXT);
        shownValue.setTypeface(Ui.medium(this));
        shownValue.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        shownValue.setBackground(Ui.rounded(this, 12, Ui.SURFACE_HIGH, Ui.STROKE, 1f));
        shownCell.addView(shownValue, Ui.matchWrap());
        TextView shownSub = Ui.text(this, "", 10.5f, Ui.MUTED);
        shownSub.setLineSpacing(Ui.dp(this, 2), 1f);
        shownSub.setPadding(Ui.dp(this, 2), Ui.dp(this, 5), 0, 0);
        shownCell.addView(shownSub, Ui.matchWrap());
        LinearLayout.LayoutParams shownParams = Ui.matchWrap();
        shownParams.topMargin = Ui.dp(this, 8);
        card.addView(shownCell, shownParams);

        TankBlock block = new TankBlock(city, distance, fuel, actual, shownValue, shownSub);
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateActual(block);
            }
        };
        distance.addTextChangedListener(watcher);
        fuel.addTextChangedListener(watcher);

        block.apply = Ui.primaryButton(this,
                city ? "Записать поправку «Город»" : "Записать поправку «Трасса»",
                v -> applyTankBlock(block));
        LinearLayout.LayoutParams applyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        applyParams.topMargin = Ui.dp(this, 10);
        card.addView(block.apply, applyParams);

        block.result = Ui.text(this, "", 12, Ui.ACCENT);
        block.result.setLineSpacing(Ui.dp(this, 2), 1f);
        block.result.setPadding(0, Ui.dp(this, 8), 0, 0);
        block.result.setVisibility(View.GONE);
        card.addView(block.result, Ui.matchWrap());

        updateActual(block);
        return block;
    }

    private void updateActual(TankBlock block) {
        double baseShown = shownForMode(block.city);
        if (!Double.isNaN(baseShown) && baseShown > 0.1 && baseShown < 100.0) {
            block.baseShownConsumption = baseShown;
        } else {
            block.baseShownConsumption = Double.NaN;
        }
        Double distance = parseOptional(block.distance);
        Double fuel = parseOptional(block.fuel);
        if (distance != null && distance > 0 && fuel != null && fuel > 0) {
            double actual = FuelCalibration.actualConsumption(fuel, distance);
            block.actual.setText(String.format(Locale.US,
                    "Факт по чеку: %.2f л/100 км (%.1f л / %.1f км)", actual, fuel, distance));
            block.actual.setTextColor(Ui.ACCENT);
            if (!Double.isNaN(block.baseShownConsumption)) {
                double currentFactor = currentFactorValue(block.city);
                double newFactor = FuelCalibration.adjustedFactor(
                        currentFactor, actual, block.baseShownConsumption);
                block.shownValue.setText(String.format(Locale.US,
                        "%.2f л/100 км", actual));
                block.shownValue.setTextColor(Ui.TEXT);
                if (Double.isNaN(newFactor)) {
                    block.shownSub.setText(String.format(Locale.US,
                            "сейчас %.2f · поправку не посчитать", block.baseShownConsumption));
                } else {
                    block.shownSub.setText(String.format(Locale.US,
                            "сейчас в приложении %.2f · поправка %.2f → %.2f",
                            block.baseShownConsumption, currentFactor, newFactor));
                }
                block.shownSub.setTextColor(Ui.MUTED);
            } else {
                block.shownValue.setText("нет данных поездки");
                block.shownValue.setTextColor(Ui.WARN);
                block.shownSub.setText("расход по приложению подтянется из поездки этого режима");
                block.shownSub.setTextColor(Ui.MUTED);
            }
        } else {
            block.actual.setText("Факт по чеку: введи пробег и количество топлива");
            block.actual.setTextColor(Ui.MUTED);
            block.shownValue.setText("—");
            block.shownValue.setTextColor(Ui.TEXT);
            block.shownSub.setText(Double.isNaN(block.baseShownConsumption)
                    ? "нет данных поездки этого режима"
                    : String.format(Locale.US, "сейчас в приложении %.2f л/100 км",
                    block.baseShownConsumption));
            block.shownSub.setTextColor(Ui.MUTED);
        }
    }

    private double currentFactorValue(boolean city) {
        EditText field = city ? factorCityField : factorHighwayField;
        if (field != null) {
            try {
                double value = parse(field.getText().toString());
                if (value >= FuelCalibration.MIN_FACTOR
                        && value <= FuelCalibration.MAX_FACTOR) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // ниже — сохранённое значение
            }
        }
        return city ? Settings.factorCity(this) : Settings.factorHighway(this);
    }

    private double shownForMode(boolean city) {
        double live = city ? TripTracker.get().cityAvgConsumption()
                : TripTracker.get().highwayAvgConsumption();
        if (!Double.isNaN(live) && live > 0.1 && live < 100.0) {
            return live;
        }
        double saved = city ? Settings.shownCityConsumption(this)
                : Settings.shownHighwayConsumption(this);
        if (saved > 0.1 && saved < 100.0) {
            return saved;
        }
        return lastKnownShownConsumption();
    }

    private void applyTankBlock(TankBlock block) {
        Double distance = parseOptional(block.distance);
        Double liters = parseOptional(block.fuel);
        double shown = block.baseShownConsumption;
        String mode = block.city ? "город" : "трасса";
        if (distance == null || distance <= 0) {
            invalid("Пробег за отрезок: введи километры больше 0");
            return;
        }
        if (liters == null || liters <= 0) {
            invalid("Количество топлива: введи литры больше 0");
            return;
        }
        if (Double.isNaN(shown) || shown <= 0) {
            invalid("Расход по приложению ещё не подтянулся — проедь с открытой "
                    + "«Поездкой» или запиши поездку этого режима");
            return;
        }
        EditText targetField = block.city ? factorCityField : factorHighwayField;
        double currentFactor;
        try {
            currentFactor = parse(targetField.getText().toString());
        } catch (NumberFormatException e) {
            currentFactor = block.city ? Settings.factorCity(this) : Settings.factorHighway(this);
        }
        if (currentFactor < FuelCalibration.MIN_FACTOR || currentFactor > FuelCalibration.MAX_FACTOR) {
            invalid(String.format(Locale.US, "Текущая поправка %s: от %.2f до %.2f",
                    mode, FuelCalibration.MIN_FACTOR, FuelCalibration.MAX_FACTOR));
            return;
        }
        double actual = FuelCalibration.actualConsumption(liters, distance);
        double newFactor = FuelCalibration.adjustedFactor(currentFactor, actual, shown);
        if (Double.isNaN(actual) || Double.isNaN(newFactor)) {
            invalid("Не удалось рассчитать поправку — проверь числа");
            return;
        }
        double rawFactor = currentFactor * actual / shown;
        targetField.setText(String.format(Locale.US, "%.2f", newFactor));
        if (block.city) {
            Settings.saveFactorCity(this, newFactor);
        } else {
            Settings.saveFactorHighway(this, newFactor);
        }
        double ratio = newFactor / currentFactor;
        double calibratedShown = shown * ratio;
        TripTracker.get().applyFactorRatio(block.city, ratio);
        if (block.city) {
            Settings.saveShownCityConsumption(this, calibratedShown);
        } else {
            Settings.saveShownHighwayConsumption(this, calibratedShown);
        }
        StringBuilder message = new StringBuilder();
        message.append(String.format(Locale.US,
                "Факт: %.2f л/100 км (%.1f л / %.1f км)", actual, liters, distance));
        message.append(String.format(Locale.US, "\nБыло в приложении: %.2f л/100 км", shown));
        message.append(String.format(Locale.US, "\nПоправка «%s»: %.2f → %.2f",
                mode, currentFactor, newFactor));
        if (Math.abs(rawFactor - newFactor) > 0.005) {
            message.append(String.format(Locale.US, "\nОграничена диапазоном %.2f–%.2f",
                    FuelCalibration.MIN_FACTOR, FuelCalibration.MAX_FACTOR));
        }
        message.append(String.format(Locale.US,
                "\nПосле калибровки приложение покажет %.2f л/100 км.", calibratedShown));
        message.append("\nПоправка «" + mode + "» сохранена.");
        block.result.setText(message.toString());
        block.result.setVisibility(View.VISIBLE);
        persistCalibrationInputs();
        updateActual(block);
        AppLog.i("calibration", "поправка " + mode + " " + currentFactor
                + " -> " + newFactor + ", факт " + actual + ", показано " + shown);
        Toast.makeText(this, "Поправка «" + mode + "» сохранена", Toast.LENGTH_SHORT).show();
    }

    private double lastKnownDistanceKm() {
        double start = Settings.odoStartKm(this);
        double last = Settings.odoLastKm(this);
        if (start >= 0 && last > start) {
            return last - start;
        }
        List<TripCycle> cycles = DriveCycles.load(this);
        for (int i = cycles.size() - 1; i >= 0; i--) {
            TripCycle cycle = cycles.get(i);
            if (cycle.distanceKm > 0.05) {
                return cycle.distanceKm;
            }
        }
        return -1;
    }

    private double lastKnownShownConsumption() {
        double live = TripTracker.get().avgConsumption();
        if (!Double.isNaN(live) && live > 0.1 && live < 100.0) {
            return live;
        }
        List<TripCycle> cycles = DriveCycles.load(this);
        for (int i = cycles.size() - 1; i >= 0; i--) {
            double value = cycles.get(i).avgConsumption();
            if (value > 0.1 && value < 100.0) {
                return value;
            }
        }
        return -1;
    }

    private void updatePresetButton() {
        presetButton.setText(selectedPreset.title);
        presetSummary.setText(selectedPreset.summary());
    }

    private void choosePreset() {
        final EnginePreset[] presets = EnginePreset.omegaB();
        String[] titles = new String[presets.length];
        for (int i = 0; i < presets.length; i++) {
            titles[i] = presets[i].title + "\n" + presets[i].summary();
        }
        new AlertDialog.Builder(this)
                .setTitle("Двигатель Opel Omega B")
                .setItems(titles, (dialog, which) -> {
                    selectedPreset = presets[which];
                    applyPreset(selectedPreset);
                    updatePresetButton();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void applyPreset(EnginePreset preset) {
        volumeField.setText(String.format(Locale.US, "%.3f", preset.displacementL));
        cylindersField.setText(String.valueOf(preset.cylinders));
        powerField.setText(String.valueOf(preset.powerHp));
        torqueField.setText(String.valueOf(preset.torqueNm));
        dieselBox.setChecked(preset.diesel);
        turboBox.setChecked(preset.turbo);
        veIdleField.setText(String.format(Locale.US, "%.1f", preset.veIdle * 100.0));
        veHighField.setText(String.format(Locale.US, "%.1f", preset.veHigh * 100.0));
        rpmLowField.setText(String.format(Locale.US, "%.0f", preset.veRpmLow));
        rpmHighField.setText(String.format(Locale.US, "%.0f", preset.veRpmHigh));
        lambdaField.setText(String.format(Locale.US, "%.2f", preset.lambda));
    }

    private static double parse(String text) {
        return Double.parseDouble(text.trim().replace(',', '.'));
    }

    private void save() {
        double volume;
        int cylinders;
        int powerHp;
        int torqueNm;
        double veIdlePct;
        double veHighPct;
        double rpmLow;
        double rpmHigh;
        double lambda;
        double factorCity;
        double factorHighway;
        double price;
        try {
            volume = parse(volumeField.getText().toString());
            cylinders = Integer.parseInt(cylindersField.getText().toString().trim());
            powerHp = Integer.parseInt(powerField.getText().toString().trim());
            torqueNm = Integer.parseInt(torqueField.getText().toString().trim());
            veIdlePct = parse(veIdleField.getText().toString());
            veHighPct = parse(veHighField.getText().toString());
            rpmLow = parse(rpmLowField.getText().toString());
            rpmHigh = parse(rpmHighField.getText().toString());
            lambda = parse(lambdaField.getText().toString());
            factorCity = parse(factorCityField.getText().toString());
            factorHighway = parse(factorHighwayField.getText().toString());
            price = parse(priceField.getText().toString());
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Введи числа, дробные через точку или запятую",
                    Toast.LENGTH_LONG).show();
            return;
        }

        if (volume < 0.5 || volume > 8.0) {
            invalid("Объём двигателя: от 0.5 до 8.0 л");
            return;
        }
        if (cylinders < 2 || cylinders > 16) {
            invalid("Количество цилиндров: от 2 до 16");
            return;
        }
        if (powerHp < 20 || powerHp > 1500) {
            invalid("Мощность: от 20 до 1500 л.с.");
            return;
        }
        if (torqueNm < 40 || torqueNm > 2000) {
            invalid("Момент: от 40 до 2000 Н·м");
            return;
        }
        if (veIdlePct < 5.0 || veIdlePct > 120.0) {
            invalid("VE на холостых: от 5 до 120 %");
            return;
        }
        if (veHighPct < 5.0 || veHighPct > 130.0) {
            invalid("VE на высоких оборотах: от 5 до 130 %");
            return;
        }
        if (rpmLow < 300.0 || rpmLow > 4000.0) {
            invalid("Обороты начала роста VE: от 300 до 4000");
            return;
        }
        if (rpmHigh < 1000.0 || rpmHigh > 8000.0 || rpmHigh <= rpmLow) {
            invalid("Обороты полного наполнения: от 1000 до 8000 и больше начала роста VE");
            return;
        }
        if (lambda < 0.5 || lambda > 3.0) {
            invalid("Lambda под нагрузкой: от 0.50 до 3.00");
            return;
        }
        if (factorCity < 0.2 || factorCity > 3.0) {
            invalid("Поправка город: от 0.20 до 3.00");
            return;
        }
        if (factorHighway < 0.2 || factorHighway > 3.0) {
            invalid("Поправка трасса: от 0.20 до 3.00");
            return;
        }
        if (price < 0.0 || price > 100.0) {
            invalid("Цена топлива: от 0 до 100 BYN/л");
            return;
        }

        EngineConfig config = new EngineConfig(
                volume, cylinders, powerHp, torqueNm,
                dieselBox.isChecked(), turboBox.isChecked(),
                veIdlePct / 100.0, veHighPct / 100.0,
                rpmLow, rpmHigh, lambda, factorCity, factorHighway);
        Settings.save(this, selectedPreset.id, config, price, demoBox.isChecked());
        Toast.makeText(this, "Сохранено", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void invalid(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
