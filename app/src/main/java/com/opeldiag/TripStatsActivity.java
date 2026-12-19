package com.opeldiag;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/** Статистика по записанным циклам поездок: карточки, периоды и график по дням/месяцам. */
public class TripStatsActivity extends BaseActivity {

    private static final String[] PERIODS = {
            "Сегодня", "Вчера", "Неделя", "7 дней", "Месяц", "30 дней",
            "90 дней", "180 дней", "Год", "365 дней", "Всё время", "Выбрать"
    };
    private static final int PERIOD_TODAY = 0;
    private static final int PERIOD_YESTERDAY = 1;
    private static final int PERIOD_WEEK = 2;
    private static final int PERIOD_MONTH = 4;
    private static final int PERIOD_YEAR = 8;
    private static final int PERIOD_ALL = 10;
    private static final int PERIOD_CUSTOM = 11;
    private static final long DAY_MS = 24 * 60 * 60 * 1000L;

    private Button periodButton;
    private TextView summaryView;
    private TextView distanceValue;
    private TextView speedValue;
    private TextView fuelValue;
    private TextView consumptionValue;
    private TextView costValue;
    private TextView totalTimeValue;
    private TextView drivingTimeValue;
    private TextView standingTimeValue;
    private TripStatsChartView chart;

    private int periodIndex = 5;
    private long customFrom;
    private long customTo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Статистика");
        setContentView(buildLayout());
        updatePeriodButton();
        loadStats();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadStats();
    }

    private LinearLayout buildLayout() {
        LinearLayout root = Ui.screen(this);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        periodButton = Ui.button(this, "", v -> choosePeriod());
        LinearLayout.LayoutParams periodParams = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 44), 1f);
        periodParams.rightMargin = Ui.dp(this, 6);
        top.addView(periodButton, periodParams);
        Button shareButton = Ui.smallButton(this, "Файл", v -> shareCycles());
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 74), Ui.dp(this, 44));
        top.addView(shareButton, shareParams);
        root.addView(top, Ui.matchWrap());

        summaryView = Ui.status(this);
        root.addView(summaryView);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView[] rowTwo = new TextView[2];
        LinearLayout cardOne = metricCard(
                new String[]{"Расстояние", "Ср. скорость"},
                new String[]{"км", "км/ч"}, rowTwo);
        distanceValue = rowTwo[0];
        speedValue = rowTwo[1];
        addCard(content, cardOne);

        TextView[] rowThree = new TextView[3];
        LinearLayout cardTwo = metricCard(
                new String[]{"Топливо", "Расход", "Стоимость"},
                new String[]{"л", "л/100 км", "BYN"}, rowThree);
        fuelValue = rowThree[0];
        consumptionValue = rowThree[1];
        costValue = rowThree[2];
        addCard(content, cardTwo);

        TextView[] rowTimes = new TextView[3];
        LinearLayout cardThree = metricCard(
                new String[]{"Общее время", "В движении", "Остановки"},
                new String[]{"", "", ""}, rowTimes);
        totalTimeValue = rowTimes[0];
        drivingTimeValue = rowTimes[1];
        standingTimeValue = rowTimes[2];
        addCard(content, cardThree);

        TextView chartTitle = Ui.caption(this, "Расстояние + средний расход");
        LinearLayout.LayoutParams chartTitleParams = Ui.matchWrap();
        chartTitleParams.topMargin = Ui.dp(this, 6);
        chartTitleParams.bottomMargin = Ui.dp(this, 6);
        chartTitleParams.leftMargin = Ui.dp(this, 4);
        content.addView(chartTitle, chartTitleParams);

        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.HORIZONTAL);
        legend.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 8));
        TextView legendDistance = Ui.text(this, "●  Расстояние", 11.5f, Ui.ACCENT);
        legendDistance.setTypeface(Ui.medium(this));
        TextView legendCons = Ui.text(this, "●  Расход, л/100 км", 11.5f, Ui.WARN);
        legendCons.setTypeface(Ui.medium(this));
        legendCons.setPadding(Ui.dp(this, 16), 0, 0, 0);
        legend.addView(legendDistance);
        legend.addView(legendCons);
        content.addView(legend, Ui.matchWrap());

        chart = new TripStatsChartView(this);
        LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 260));
        content.addView(chart, chartParams);

        TextView note = Ui.text(this,
                "Циклы пишутся на экране «Поездка» при включённой записи. Остановка с выключением "
                        + "двигателя до 15 минут считается стоянкой в той же поездке, дольше — новый цикл. "
                        + "Стоимость считается по текущей цене топлива из калибровки. Файл: drive_cycles.csv.",
                11.5f, Ui.MUTED);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        content.addView(note, Ui.matchWrap());

        scroll.addView(content, Ui.matchWrap());
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void addCard(LinearLayout content, LinearLayout card) {
        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.bottomMargin = Ui.dp(this, 10);
        content.addView(card, params);
    }

    private LinearLayout metricCard(String[] labels, String[] units, TextView[] valuesOut) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        card.setBackground(Ui.card(this, 18, Ui.SURFACE, Ui.STROKE));
        for (int i = 0; i < labels.length; i++) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 4), 0);
            TextView label = Ui.text(this, labels[i], 11.5f, Ui.MUTED);
            label.setTypeface(Ui.medium(this));
            column.addView(label, Ui.matchWrap());
            TextView value = Ui.text(this, "0", labels.length >= 3 ? 21 : 25, Ui.TEXT);
            value.setTypeface(Ui.display(this));
            value.setPadding(0, Ui.dp(this, 4), 0, 0);
            column.addView(value, Ui.matchWrap());
            TextView unit = Ui.text(this, units[i], 10.5f, Ui.MUTED);
            column.addView(unit, Ui.matchWrap());
            valuesOut[i] = value;
            card.addView(column, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        return card;
    }

    private void updatePeriodButton() {
        String label;
        if (periodIndex == PERIOD_CUSTOM) {
            SimpleDateFormat format = new SimpleDateFormat("dd.MM.yy", Locale.US);
            label = format.format(new Date(customFrom)) + " – " + format.format(new Date(customTo));
        } else {
            label = PERIODS[periodIndex];
        }
        periodButton.setText("Период: " + label + "  ▾");
    }

    private void choosePeriod() {
        new AlertDialog.Builder(this)
                .setTitle("Период")
                .setItems(PERIODS, (dialog, which) -> {
                    if (which == PERIOD_CUSTOM) {
                        pickCustomRange();
                    } else {
                        periodIndex = which;
                        updatePeriodButton();
                        loadStats();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void pickCustomRange() {
        Calendar init = Calendar.getInstance();
        new DatePickerDialog(this, (view, year, month, day) -> {
            Calendar start = Calendar.getInstance();
            start.set(year, month, day, 0, 0, 0);
            start.set(Calendar.MILLISECOND, 0);
            final long startMs = start.getTimeInMillis();
            Calendar endInit = Calendar.getInstance();
            endInit.setTimeInMillis(startMs);
            new DatePickerDialog(this, (view2, year2, month2, day2) -> {
                Calendar end = Calendar.getInstance();
                end.set(year2, month2, day2, 0, 0, 0);
                end.set(Calendar.MILLISECOND, 0);
                long endMs = end.getTimeInMillis() + DAY_MS - 1;
                long from = startMs;
                if (endMs < from) {
                    from = end.getTimeInMillis();
                    endMs = startMs + DAY_MS - 1;
                }
                customFrom = from;
                customTo = endMs;
                periodIndex = PERIOD_CUSTOM;
                updatePeriodButton();
                loadStats();
            }, endInit.get(Calendar.YEAR), endInit.get(Calendar.MONTH),
                    endInit.get(Calendar.DAY_OF_MONTH)).show();
        }, init.get(Calendar.YEAR), init.get(Calendar.MONTH),
                init.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void loadStats() {
        long[] range = currentRange();
        long from = range[0];
        long toExclusive = range[1];
        List<TripCycle> all = DriveCycles.load(this);
        List<TripCycle> filtered = new ArrayList<>();
        for (TripCycle cycle : all) {
            if (cycle.startedMs >= from && cycle.startedMs < toExclusive) {
                filtered.add(cycle);
            }
        }

        double distance = 0;
        double fuel = 0;
        long totalMs = 0;
        long drivingMs = 0;
        long standingMs = 0;
        for (TripCycle cycle : filtered) {
            distance += cycle.distanceKm;
            fuel += cycle.fuelL;
            long total = cycle.totalMs();
            totalMs += total;
            long driving = Math.max(0, Math.min(cycle.drivingMs, total));
            drivingMs += driving;
            standingMs += Math.max(0, cycle.standingMs);
        }
        double avgSpeed = drivingMs > 0 ? distance / (drivingMs / 3600000.0) : 0;
        double consumption = distance > 0.05 ? fuel / distance * 100.0 : 0;
        double cost = fuel * Settings.price(this);

        distanceValue.setText(String.format(Locale.US, "%.2f", distance));
        speedValue.setText(String.format(Locale.US, "%.1f", avgSpeed));
        fuelValue.setText(String.format(Locale.US, "%.2f", fuel));
        consumptionValue.setText(String.format(Locale.US, "%.2f", consumption));
        costValue.setText(String.format(Locale.US, "%.2f", cost));
        totalTimeValue.setText(formatHoursMinutes(totalMs));
        drivingTimeValue.setText(formatHoursMinutes(drivingMs));
        standingTimeValue.setText(formatHoursMinutes(standingMs));
        summaryView.setText("Записей: " + filtered.size()
                + " • перерыв до 15 мин — та же поездка • цена "
                + String.format(Locale.US, "%.2f", Settings.price(this)) + " BYN/л");
        chart.setBuckets(buildBuckets(filtered));
    }

    private long[] currentRange() {
        long now = System.currentTimeMillis();
        long today = startOfDay(now);
        Calendar calendar = Calendar.getInstance();
        switch (periodIndex) {
            case PERIOD_TODAY:
                return new long[]{today, now + 1000};
            case PERIOD_YESTERDAY:
                return new long[]{addDays(today, -1), today};
            case PERIOD_WEEK: {
                int dow = calendar.get(Calendar.DAY_OF_WEEK);
                int sinceMonday = (dow + 5) % 7;
                return new long[]{addDays(today, -sinceMonday), now + 1000};
            }
            case 3:
                return new long[]{addDays(today, -6), now + 1000};
            case PERIOD_MONTH:
                calendar.setTimeInMillis(today);
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                return new long[]{calendar.getTimeInMillis(), now + 1000};
            case 5:
                return new long[]{addDays(today, -29), now + 1000};
            case 6:
                return new long[]{addDays(today, -89), now + 1000};
            case 7:
                return new long[]{addDays(today, -179), now + 1000};
            case PERIOD_YEAR:
                calendar.setTimeInMillis(today);
                calendar.set(Calendar.DAY_OF_YEAR, 1);
                return new long[]{calendar.getTimeInMillis(), now + 1000};
            case 9:
                return new long[]{addDays(today, -364), now + 1000};
            case PERIOD_ALL:
                return new long[]{0, Long.MAX_VALUE};
            case PERIOD_CUSTOM:
                return new long[]{customFrom, customTo + 1};
            default:
                return new long[]{addDays(today, -29), now + 1000};
        }
    }

    private static long startOfDay(long ms) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(ms);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private static long addDays(long ms, int days) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(ms);
        calendar.add(Calendar.DAY_OF_YEAR, days);
        return calendar.getTimeInMillis();
    }

    private static String formatHoursMinutes(long ms) {
        long totalMinutes = Math.max(0, Math.round(ms / 60000.0));
        return String.format(Locale.US, "%d:%02d", totalMinutes / 60, totalMinutes % 60);
    }

    private List<TripStatsChartView.Bucket> buildBuckets(List<TripCycle> cycles) {
        List<TripStatsChartView.Bucket> buckets = new ArrayList<>();
        if (cycles.isEmpty()) {
            return buckets;
        }
        long earliest = Long.MAX_VALUE;
        long latest = 0;
        for (TripCycle cycle : cycles) {
            earliest = Math.min(earliest, cycle.startedMs);
            latest = Math.max(latest, cycle.startedMs);
        }
        long firstDay = startOfDay(earliest);
        long lastDay = startOfDay(latest);
        Calendar walk = Calendar.getInstance();
        walk.setTimeInMillis(firstDay);
        int days = 1;
        while (walk.getTimeInMillis() < lastDay && days < 100000) {
            walk.add(Calendar.DAY_OF_YEAR, 1);
            days++;
        }
        if (days <= 31) {
            TreeMap<Long, double[]> byDay = new TreeMap<>();
            Calendar cursor = Calendar.getInstance();
            cursor.setTimeInMillis(firstDay);
            for (int i = 0; i < days; i++) {
                byDay.put(startOfDay(cursor.getTimeInMillis()), new double[2]);
                cursor.add(Calendar.DAY_OF_YEAR, 1);
            }
            for (TripCycle cycle : cycles) {
                long day = startOfDay(cycle.startedMs);
                double[] acc = byDay.get(day);
                if (acc == null) {
                    acc = new double[2];
                    byDay.put(day, acc);
                }
                acc[0] += cycle.distanceKm;
                acc[1] += cycle.fuelL;
            }
            SimpleDateFormat labelFormat = new SimpleDateFormat("dd.MM", Locale.US);
            for (java.util.Map.Entry<Long, double[]> entry : byDay.entrySet()) {
                double distance = entry.getValue()[0];
                double fuel = entry.getValue()[1];
                buckets.add(new TripStatsChartView.Bucket(
                        labelFormat.format(new Date(entry.getKey())),
                        distance, distance > 0.01 ? fuel / distance * 100.0 : 0));
            }
        } else {
            TreeMap<Integer, double[]> byMonth = new TreeMap<>();
            Calendar cursor = Calendar.getInstance();
            cursor.setTimeInMillis(firstDay);
            int firstKey = cursor.get(Calendar.YEAR) * 12 + cursor.get(Calendar.MONTH);
            cursor.setTimeInMillis(lastDay);
            int lastKey = cursor.get(Calendar.YEAR) * 12 + cursor.get(Calendar.MONTH);
            for (int key = firstKey; key <= lastKey; key++) {
                byMonth.put(key, new double[2]);
            }
            for (TripCycle cycle : cycles) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(cycle.startedMs);
                int key = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH);
                double[] acc = byMonth.get(key);
                if (acc == null) {
                    acc = new double[2];
                    byMonth.put(key, acc);
                }
                acc[0] += cycle.distanceKm;
                acc[1] += cycle.fuelL;
            }
            SimpleDateFormat labelFormat = new SimpleDateFormat("MM.yy", Locale.US);
            for (java.util.Map.Entry<Integer, double[]> entry : byMonth.entrySet()) {
                int key = entry.getKey();
                Calendar labelCal = Calendar.getInstance();
                labelCal.set(key / 12, key % 12, 1);
                double distance = entry.getValue()[0];
                double fuel = entry.getValue()[1];
                buckets.add(new TripStatsChartView.Bucket(
                        labelFormat.format(labelCal.getTime()),
                        distance, distance > 0.01 ? fuel / distance * 100.0 : 0));
            }
        }
        return buckets;
    }

    private void shareCycles() {
        File file = DriveCycles.file(this);
        if (!file.isFile() || file.length() == 0) {
            Toast.makeText(this, "Записанных поездок пока нет", Toast.LENGTH_LONG).show();
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/csv");
        Uri uri = LogProvider.uriFor(file);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, file.getName());
        send.setClipData(ClipData.newRawUri(file.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Куда отправить drive_cycles.csv"));
    }
}
