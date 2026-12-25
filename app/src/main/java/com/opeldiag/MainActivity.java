package com.opeldiag;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.DragEvent;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.opeldiag.core.Obd;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Главный экран: выбор адаптера, проба связи, вход в разделы и запись лога.
 * Соединение с адаптером живёт только пока экран активен; при уходе в другой
 * раздел сокет освобождается, чтобы следующий экран мог подключиться.
 */
public class MainActivity extends BaseActivity {

    private static final int PROBE_TIMEOUT_MS = 25000;
    private static final int STEP_TIMEOUT_MS = 8000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private final StringBuilder recent = new StringBuilder();
    private TextView crashBanner;
    private TextView heroDevice;
    private TextView heroDetail;
    private TextView heroCaption;
    private TextView demoBadge;
    private View heroDot;
    private Button heroProbeButton;
    private boolean probing;
    private String lastProbeLabel = "";
    private int lastProbeColor;
    private TextView recordTitle;
    private TextView recordSubtitle;
    private TextView vinSubtitle;
    private ImageView recordIcon;
    private LinearLayout recordRoot;
    private LinearLayout heroActions;
    private ObdLink link;
    private volatile boolean recording;
    private volatile CsvRecorder activeRecorder;
    private final Object recordLock = new Object();
    private int recordGen;
    private String actionsAddress;
    private boolean actionsBuilt;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("OpelDiag 0.46 · Omega B 2.2 DTI");
        loadSections();
        setContentView(buildLayout());
        refreshDynamicSlots();
        updateStatus();
        setupCrashBanner();
        if (Settings.deviceAddress(this) == null) {
            log("выбери адаптер один раз — дальше приложение его запомнит");
            pickAdapter(this::onAdapterChosen);
        } else {
            log("адаптер сохранён: " + Settings.deviceName(this) + " — жми «Подключение»");
        }
    }

    @Override
    protected boolean isRootScreen() {
        return true;
    }

    private static final int STYLE_FEATURE = 0;
    private static final int STYLE_WIDE = 1;
    private static final int STYLE_COMPACT = 2;

    private static final class Section {
        final String id;
        final String title;
        final String subtitle;
        final int iconRes;
        final int tint;

        Section(String id, String title, String subtitle, int iconRes, int tint) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.tint = tint;
        }
    }

    private static final class Tile {
        final LinearLayout root;
        final TextView title;
        final TextView subtitle;
        final ImageView icon;
        final TextView arrow;
        final int style;
        final int slot;

        Tile(LinearLayout root, TextView title, TextView subtitle, ImageView icon,
             TextView arrow, int style, int slot) {
            this.root = root;
            this.title = title;
            this.subtitle = subtitle;
            this.icon = icon;
            this.arrow = arrow;
            this.style = style;
            this.slot = slot;
        }
    }

    private final List<Section> sections = new ArrayList<>();
    private final List<Tile> slots = new ArrayList<>();

    private List<Section> allSections() {
        List<Section> list = new ArrayList<>();
        list.add(new Section("live", "Показатели", "живые значения",
                R.drawable.ic_gauge, Ui.ACCENT));
        list.add(new Section("dashboard", "Панель", "шкалы приборов",
                R.drawable.ic_dashboard, Ui.ACCENT));
        list.add(new Section("graph", "Графики", "кривые онлайн",
                R.drawable.ic_graph, Ui.GOOD));
        list.add(new Section("errors", "Ошибки", "коды и кадры",
                R.drawable.ic_alert, Ui.WARN));
        list.add(new Section("trip", "Поездка", "поездка и статистика",
                R.drawable.ic_route, Ui.GOOD));
        list.add(new Section("logs", "Логи", "CSV-файлы",
                R.drawable.ic_logs, Ui.ACCENT));
        list.add(new Section("snapshot", "Снимок OBD", "разовый опрос",
                R.drawable.ic_scan, Ui.ACCENT));
        list.add(new Section("vin", "VIN", "номер кузова",
                R.drawable.ic_vin, Ui.ACCENT));
        list.add(new Section("record", "Запись лога", "CSV онлайн",
                R.drawable.ic_record, Ui.ACCENT));
        list.add(new Section("settings", "Настройки", "адаптер, диагностика",
                R.drawable.ic_settings, Ui.ACCENT));
        return list;
    }

    /** Загружает сохранённый порядок разделов; новые разделы дописываются в конец. */
    private void loadSections() {
        List<Section> defaults = allSections();
        List<Section> loaded = new ArrayList<>();
        String saved = Settings.mainSectionOrder(this);
        if (saved != null && !saved.trim().isEmpty()) {
            for (String id : saved.split(",")) {
                String wanted = id.trim();
                for (Section section : defaults) {
                    if (section.id.equals(wanted) && !containsSection(loaded, section.id)) {
                        loaded.add(section);
                        break;
                    }
                }
            }
        }
        for (Section section : defaults) {
            if (!containsSection(loaded, section.id)) {
                loaded.add(section);
            }
        }
        sections.clear();
        sections.addAll(loaded);
    }

    private static boolean containsSection(List<Section> list, String id) {
        for (Section section : list) {
            if (section.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private void saveSectionOrder() {
        StringBuilder order = new StringBuilder();
        for (Section section : sections) {
            if (order.length() > 0) {
                order.append(',');
            }
            order.append(section.id);
        }
        Settings.saveMainSectionOrder(this, order.toString());
    }

    private LinearLayout buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 8));

        crashBanner = Ui.warningBanner(this);
        crashBanner.setOnClickListener(v -> ReportShare.share(this));
        LinearLayout.LayoutParams crashParams = Ui.matchWrap();
        crashParams.bottomMargin = Ui.dp(this, 6);
        root.addView(crashBanner, crashParams);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 12));
        hero.setBackground(Ui.card(this, 20, Ui.SURFACE, Ui.STROKE));

        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(android.view.Gravity.CENTER_VERTICAL);
        heroDot = new View(this);
        heroDot.setBackground(Ui.rounded(this, 5, Ui.MUTED, 0, 0));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 8), Ui.dp(this, 8));
        dotParams.rightMargin = Ui.dp(this, 8);
        heroTop.addView(heroDot, dotParams);
        heroCaption = Ui.caption(this, "Жду подключения");
        heroTop.addView(heroCaption,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        demoBadge = Ui.text(this, "ДЕМО", 10, Ui.WARN);
        demoBadge.setTypeface(Ui.medium(this));
        demoBadge.setLetterSpacing(0.12f);
        demoBadge.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        demoBadge.setBackground(Ui.rounded(this, 100, Ui.WARN_SOFT, 0, 0));
        demoBadge.setVisibility(View.GONE);
        heroTop.addView(demoBadge);
        hero.addView(heroTop, Ui.matchWrap());

        heroDevice = Ui.text(this, "Адаптер не выбран", 22, Ui.TEXT);
        heroDevice.setTypeface(Ui.display(this));
        heroDevice.setSingleLine(true);
        heroDevice.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroDevice.setPadding(0, Ui.dp(this, 5), 0, 0);
        hero.addView(heroDevice, Ui.matchWrap());

        heroDetail = Ui.text(this, "ELM327 Bluetooth SPP", 11.5f, Ui.MUTED);
        heroDetail.setTypeface(Ui.medium(this));
        heroDetail.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
        hero.addView(heroDetail, Ui.matchWrap());

        heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        hero.addView(heroActions, Ui.matchWrap());
        root.addView(hero, Ui.matchWrap());

        addSection(root, "Разделы", 10);
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tilesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(tiles, tilesParams);

        slots.clear();
        addSlotRow(tiles, new int[]{STYLE_FEATURE}, new float[]{1f});
        addSlotRow(tiles, new int[]{STYLE_COMPACT, STYLE_COMPACT, STYLE_COMPACT},
                new float[]{1f, 1f, 1f});
        addSlotRow(tiles, new int[]{STYLE_WIDE, STYLE_COMPACT}, new float[]{2f, 1f});
        addSlotRow(tiles, new int[]{STYLE_WIDE, STYLE_COMPACT}, new float[]{2f, 1f});
        addSlotRow(tiles, new int[]{STYLE_WIDE, STYLE_COMPACT}, new float[]{2f, 1f});
        for (int i = 0; i < slots.size() && i < sections.size(); i++) {
            bindSlot(slots.get(i), sections.get(i));
        }

        AuthorCredit credit = new AuthorCredit(this);
        LinearLayout.LayoutParams creditParams = Ui.matchWrap();
        creditParams.topMargin = Ui.dp(this, 4);
        root.addView(credit, creditParams);
        return root;
    }

    private LinearLayout.LayoutParams actionParams(boolean left) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 48), 1f);
        int m = Ui.dp(this, 4);
        params.setMargins(left ? 0 : m, 0, left ? m : 0, 0);
        return params;
    }

    private void addSection(LinearLayout root, String text, int topDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 4), 0, 0, 0);
        row.addView(Ui.caption(this, text));
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 1), 1f);
        lineParams.leftMargin = Ui.dp(this, 10);
        row.addView(line, lineParams);
        TextView hint = Ui.text(this, "удерживай и тяни", 9, Ui.MUTED);
        hint.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(hint);
        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.topMargin = Ui.dp(this, topDp);
        params.bottomMargin = Ui.dp(this, 2);
        root.addView(row, params);
    }

    /** Слот главного экрана: вид зависит от места, содержимое — от раздела. */
    private Tile createSlot(int style) {
        final int index = slots.size();
        LinearLayout tile = new LinearLayout(this);
        ImageView icon;
        TextView titleView;
        TextView subtitleView;
        TextView arrow;
        if (style == STYLE_COMPACT) {
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 9), Ui.dp(this, 8));
            icon = iconView(0, Ui.ACCENT, 32, 6, 10);
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(android.view.Gravity.CENTER_VERTICAL);
            top.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
            top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            arrow = chevron(15, Ui.MUTED, false);
            top.addView(arrow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tile.addView(top, Ui.matchWrap());
            tile.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
            titleView = Ui.text(this, "", 13.5f, Ui.TEXT);
            titleView.setTypeface(Ui.display(this));
            titleView.setSingleLine(true);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            subtitleView = Ui.text(this, "", 9.5f, Ui.MUTED);
            subtitleView.setSingleLine(true);
            subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.addView(titleView, Ui.matchWrap());
            tile.addView(subtitleView, Ui.matchWrap());
        } else {
            boolean feature = style == STYLE_FEATURE;
            int iconSize = feature ? 42 : 36;
            int iconPad = feature ? 8 : 7;
            int iconRadius = feature ? 12 : 11;
            float titleSize = feature ? 17.5f : 15.5f;
            float subtitleSize = feature ? 11f : 10.5f;
            int arrowSize = feature ? 28 : 24;
            float arrowText = feature ? 20 : 16;
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(android.view.Gravity.CENTER_VERTICAL);
            tile.setPadding(Ui.dp(this, feature ? 14 : 12), Ui.dp(this, feature ? 10 : 8),
                    Ui.dp(this, feature ? 12 : 10), Ui.dp(this, feature ? 10 : 8));
            icon = iconView(0, Ui.ACCENT, iconSize, iconPad, iconRadius);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                    Ui.dp(this, iconSize), Ui.dp(this, iconSize));
            iconParams.rightMargin = Ui.dp(this, feature ? 12 : 10);
            tile.addView(icon, iconParams);

            LinearLayout textColumn = new LinearLayout(this);
            textColumn.setOrientation(LinearLayout.VERTICAL);
            titleView = Ui.text(this, "", titleSize, Ui.TEXT);
            titleView.setTypeface(Ui.display(this));
            titleView.setSingleLine(true);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            subtitleView = Ui.text(this, "", subtitleSize, Ui.MUTED);
            subtitleView.setSingleLine(true);
            subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            textColumn.addView(titleView, Ui.matchWrap());
            textColumn.addView(subtitleView, Ui.matchWrap());
            tile.addView(textColumn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            arrow = chevron(arrowText, Ui.ACCENT, true);
            tile.addView(arrow, new LinearLayout.LayoutParams(
                    Ui.dp(this, arrowSize), Ui.dp(this, arrowSize)));
        }
        final Tile result = new Tile(tile, titleView, subtitleView, icon, arrow, style, index);
        tile.setOnClickListener(v -> {
            if (result.slot < sections.size()) {
                performSectionAction(sections.get(result.slot).id);
            }
        });
        tile.setOnLongClickListener(v -> startSectionDrag(result));
        attachDragListener(result);
        slots.add(result);
        return result;
    }

    private void bindSlot(Tile slot, Section section) {
        slot.title.setText(section.title);
        slot.subtitle.setText(section.subtitle);
        slot.icon.setImageResource(section.iconRes);
        slot.icon.setColorFilter(section.tint);
        float iconRadius = slot.style == STYLE_FEATURE ? 12f
                : slot.style == STYLE_WIDE ? 11f : 10f;
        slot.icon.setBackground(Ui.rounded(this, iconRadius, softFor(section.tint), 0, 0));
        if (slot.arrow != null) {
            slot.arrow.setTextColor(slot.style == STYLE_COMPACT ? Ui.MUTED : section.tint);
        }
        if (slot.style == STYLE_COMPACT) {
            slot.root.setBackground(Ui.clickableGradient(this, 18,
                    new int[]{Ui.SURFACE_HIGH, Ui.SURFACE}, Ui.STROKE, 0x33FFFFFF));
        } else {
            float radius = slot.style == STYLE_FEATURE ? 20f : 18f;
            slot.root.setBackground(Ui.clickableGradient(this, radius,
                    new int[]{softFor(section.tint), Ui.SURFACE}, Ui.STROKE, 0x33FFFFFF));
        }
    }

    private boolean startSectionDrag(Tile tile) {
        ClipData data = ClipData.newPlainText("section-slot", String.valueOf(tile.slot));
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(tile.root);
        tile.root.startDragAndDrop(data, shadow, tile.slot, 0);
        tile.root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        return true;
    }

    private void attachDragListener(Tile tile) {
        tile.root.setOnDragListener((view, event) -> {
            Object state = event.getLocalState();
            int action = event.getAction();
            if (action == DragEvent.ACTION_DRAG_STARTED) {
                if (state instanceof Integer) {
                    tile.root.setAlpha((Integer) state == tile.slot ? 0.45f : 1f);
                    tile.root.setScaleX(1f);
                    tile.root.setScaleY(1f);
                    return true;
                }
                return false;
            }
            if (action == DragEvent.ACTION_DRAG_ENTERED) {
                if (state instanceof Integer && (Integer) state != tile.slot) {
                    tile.root.setAlpha(0.82f);
                    tile.root.setScaleX(1.02f);
                    tile.root.setScaleY(1.02f);
                }
                return true;
            }
            if (action == DragEvent.ACTION_DRAG_EXITED) {
                if (!(state instanceof Integer) || (Integer) state != tile.slot) {
                    tile.root.setAlpha(1f);
                    tile.root.setScaleX(1f);
                    tile.root.setScaleY(1f);
                }
                return true;
            }
            if (action == DragEvent.ACTION_DROP) {
                if (state instanceof Integer) {
                    int from = (Integer) state;
                    if (from != tile.slot) {
                        swapSections(from, tile.slot);
                    }
                }
                return true;
            }
            if (action == DragEvent.ACTION_DRAG_ENDED) {
                for (Tile item : slots) {
                    item.root.setAlpha(1f);
                    item.root.setScaleX(1f);
                    item.root.setScaleY(1f);
                }
                return true;
            }
            return true;
        });
    }

    private void swapSections(int from, int to) {
        if (from < 0 || to < 0 || from >= sections.size() || to >= sections.size()
                || from == to) {
            return;
        }
        Section first = sections.get(from);
        sections.set(from, sections.get(to));
        sections.set(to, first);
        bindSlot(slots.get(from), sections.get(from));
        bindSlot(slots.get(to), sections.get(to));
        saveSectionOrder();
        refreshDynamicSlots();
    }

    private void refreshDynamicSlots() {
        Tile record = slotForSection("record");
        if (record != null) {
            recordTitle = record.title;
            recordSubtitle = record.subtitle;
            recordIcon = record.icon;
            recordRoot = record.root;
            setRecordingUi(recording);
        }
        Tile vin = slotForSection("vin");
        vinSubtitle = vin == null ? null : vin.subtitle;
        updateStatus();
    }

    private Tile slotForSection(String id) {
        for (int i = 0; i < sections.size() && i < slots.size(); i++) {
            if (sections.get(i).id.equals(id)) {
                return slots.get(i);
            }
        }
        return null;
    }

    private void performSectionAction(String id) {
        switch (id) {
            case "live":
                openScreen(LiveDataActivity.class);
                break;
            case "dashboard":
                openScreen(DashboardActivity.class);
                break;
            case "graph":
                openScreen(GraphActivity.class);
                break;
            case "errors":
                openScreen(ErrorsActivity.class);
                break;
            case "trip":
                openScreen(TripActivity.class);
                break;
            case "logs":
                openScreen(LogsActivity.class);
                break;
            case "snapshot":
                runObdData();
                break;
            case "vin":
                openScreen(VinActivity.class);
                break;
            case "record":
                toggleRecording();
                break;
            case "settings":
                openScreen(SettingsActivity.class);
                break;
            default:
                break;
        }
    }

    private ImageView iconView(int iconRes, int tint, int sizeDp, int padDp, float radiusDp) {
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(tint);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Ui.dp(this, padDp);
        icon.setPadding(pad, pad, pad, pad);
        icon.setBackground(Ui.rounded(this, radiusDp, softFor(tint), 0, 0));
        return icon;
    }

    private TextView chevron(float textSize, int tint, boolean circle) {
        TextView arrow = Ui.text(this, "›", textSize, circle ? tint : Ui.MUTED);
        arrow.setTypeface(Ui.medium(this));
        arrow.setGravity(android.view.Gravity.CENTER);
        if (circle) {
            arrow.setBackground(Ui.rounded(this, 100, Ui.SURFACE_HIGH, Ui.STROKE, 1f));
        } else {
            arrow.setPadding(0, 0, Ui.dp(this, 2), 0);
        }
        return arrow;
    }

    private int softFor(int tint) {
        if (tint == Ui.WARN) {
            return Ui.WARN_SOFT;
        }
        if (tint == Ui.GOOD) {
            return Ui.GOOD_SOFT;
        }
        if (tint == Ui.MUTED) {
            return Ui.SURFACE_HIGH;
        }
        return Ui.ACCENT_SOFT;
    }

    private void addSlotRow(LinearLayout parent, int[] styles, float[] weights) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < styles.length; i++) {
            Tile slot = createSlot(styles[i]);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, weights[i]);
            int m = Ui.dp(this, 4);
            params.setMargins(m, m, m, m);
            row.addView(slot.root, params);
        }
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private void openScreen(Class<?> activityClass) {
        if (recording) {
            toast("Идёт запись лога — сначала останови её");
            return;
        }
        startActivity(new Intent(this, activityClass));
    }

    private void onAdapterChosen() {
        updateStatus();
        String address = Settings.deviceAddress(this);
        log("выбран: " + Settings.deviceName(this)
                + (address == null ? "" : " (" + address + ")"));
    }

    private void setupCrashBanner() {
        if (crashBanner == null || !AppLog.hasUnseenCrash(this)) {
            return;
        }
        crashBanner.setText("⚠  Прошлый запуск завершился сбоем. Нажми, чтобы отправить отчёт");
        crashBanner.setVisibility(View.VISIBLE);
        AppLog.markCrashesSeen(this);
        new AlertDialog.Builder(this)
                .setTitle("Прошлый запуск завершился сбоем")
                .setMessage("Отчёт сохранён. Отправить его разработчику?")
                .setPositiveButton("Отправить", (dialog, which) -> ReportShare.share(this))
                .setNeutralButton("Открыть диагностику", (dialog, which) ->
                        startActivity(new Intent(this, DiagnosticsActivity.class)))
                .setNegativeButton("Позже", null)
                .show();
    }

    private void updateStatus() {
        if (heroDevice == null) {
            return;
        }
        String address = Settings.deviceAddress(this);
        LinkStatus.Snapshot state = LinkStatus.get();
        if (heroCaption != null) {
            heroCaption.setText(state.label());
            heroCaption.setTextColor(state.color());
        }
        heroDot.setBackground(Ui.rounded(this, 5, state.color(), 0, 0));
        if (address != null) {
            heroDevice.setText(Settings.deviceName(this));
            heroDetail.setText("Bluetooth SPP · " + address + " · " + state.label());
            heroDetail.setTextColor(state.color());
        } else {
            heroDevice.setText("Адаптер не выбран");
            heroDetail.setText("ELM327 Bluetooth SPP · " + state.label());
            heroDetail.setTextColor(state.color());
        }
        demoBadge.setVisibility(Settings.demo(this) ? View.VISIBLE : View.GONE);
        if (vinSubtitle != null) {
            String vin = Settings.vin(this);
            vinSubtitle.setText(vin.isEmpty() ? "номер кузова" : vin);
        }
        if (heroActions == null) {
            return;
        }
        boolean same = actionsAddress == null ? address == null : actionsAddress.equals(address);
        if (!actionsBuilt || !same) {
            actionsBuilt = true;
            actionsAddress = address;
            heroActions.removeAllViews();
            if (address != null) {
                heroProbeButton = Ui.primaryButton(this, "", v -> runProbe());
                heroActions.addView(heroProbeButton, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
            } else {
                Button pick = Ui.primaryButton(this, "Выбрать адаптер",
                        v -> pickAdapter(this::onAdapterChosen));
                heroProbeButton = Ui.button(this, "", v -> runProbe());
                heroActions.addView(pick, actionParams(true));
                heroActions.addView(heroProbeButton, actionParams(false));
            }
            lastProbeLabel = "";
            lastProbeColor = 0;
        }
        styleProbeButton(state);
    }

    /** Кнопка «Подключение» повторяет состояние связи: ждём — нейтральная, идёт — жёлтая, готово — зелёная. */
    private void styleProbeButton(LinkStatus.Snapshot state) {
        if (heroProbeButton == null) {
            return;
        }
        String label = state.label();
        int color = state.color();
        if (label.equals(lastProbeLabel) && color == lastProbeColor) {
            return;
        }
        lastProbeLabel = label;
        lastProbeColor = color;
        heroProbeButton.setText(label);
        if (state.stale || state.state == LinkStatus.State.ERROR
                || state.state == LinkStatus.State.OFFLINE) {
            heroProbeButton.setTextColor(Ui.DANGER_TEXT);
            heroProbeButton.setBackground(Ui.clickable(this, 14,
                    Ui.DANGER_SOFT, Ui.STROKE, 0x55FFFFFF));
        } else if (state.state == LinkStatus.State.CONNECTING) {
            heroProbeButton.setTextColor(Ui.ON_ACCENT);
            heroProbeButton.setBackground(Ui.clickable(this, 14, Ui.WARN, 0, 0x55000000));
        } else if (state.state == LinkStatus.State.CONNECTED) {
            heroProbeButton.setTextColor(Ui.ON_ACCENT);
            heroProbeButton.setBackground(Ui.clickable(this, 14, Ui.GOOD, 0, 0x55000000));
        } else if (state.state == LinkStatus.State.PAUSED
                || state.state == LinkStatus.State.DEMO) {
            heroProbeButton.setTextColor(Ui.WARN);
            heroProbeButton.setBackground(Ui.clickable(this, 14,
                    Ui.WARN_SOFT, Ui.STROKE, 0x33FFFFFF));
        } else {
            heroProbeButton.setTextColor(Ui.TEXT);
            heroProbeButton.setBackground(Ui.clickable(this, 14,
                    Ui.SURFACE_HIGH, Ui.STROKE, 0x33FFFFFF));
        }
    }

    @Override
    protected void onLinkStatusTick() {
        updateStatus();
    }

    private void toast(String message) {
        AppLog.i("main", message);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void setRecordingUi(boolean active) {
        if (recordTitle == null) {
            return;
        }
        recordTitle.setText(active ? "Стоп записи" : "Запись лога");
        recordTitle.setTextColor(active ? Ui.DANGER : Ui.TEXT);
        recordSubtitle.setText(active ? "идёт запись CSV" : "CSV онлайн");
        recordIcon.setColorFilter(active ? Ui.DANGER : Ui.ACCENT);
        recordIcon.setBackground(Ui.rounded(this, 11,
                active ? Ui.DANGER_SOFT : Ui.ACCENT_SOFT, 0, 0));
        if (recordRoot != null) {
            recordRoot.setBackground(Ui.clickableGradient(this, 18,
                    active ? new int[]{Ui.DANGER_SOFT, Ui.SURFACE}
                            : new int[]{softFor(Ui.ACCENT), Ui.SURFACE},
                    Ui.STROKE, 0x33FFFFFF));
        }
    }

    // --- Подключение ---

    private void runProbe() {
        ObdLink current = link;
        if (current == null || probing) {
            return;
        }
        if (current.isPolling()) {
            // Идёт запись/опрос — не шлём 0100 поверх очереди, просто
            // обновляем состояние на экране.
            updateStatus();
            return;
        }
        if (!requireDevice()) {
            return;
        }
        probing = true;
        clearRecent();
        LinkStatus.connecting("подключение…");
        updateStatus();
        current.execute(() -> {
            try {
                if (current.isProtocolReady()) {
                    log("адаптер уже подключён, протокол " + Settings.obdProtocol(this));
                    String answer = current.send("0100");
                    if (answer.contains("41")) {
                        LinkStatus.connected("протокол " + Settings.obdProtocol(this));
                        log("*** шина отвечает на стандартный OBD-запрос ***");
                    } else {
                        LinkStatus.error("0100 не ответил");
                        log("0100 не ответил");
                    }
                    return;
                }
                current.connect();
                current.setTimeout(PROBE_TIMEOUT_MS);
                current.resetAdapter();
                if (probeGenericObd(current)) {
                    LinkStatus.connected("протокол " + Settings.obdProtocol(this));
                    current.autoReadVinIfNeeded();
                    return;
                }
                current.setTimeout(STEP_TIMEOUT_MS);
                if (attempt(current, "ISO 9141-2 · адрес 10 · KW0 · 68 6A F1",
                        "ATKW0", "ATSP3", "ATIIA 10", "ATIB 10", "ATSH 68 6A F1", "1A 90")) {
                    return;
                }
                if (attempt(current, "ISO 9141-2 · адрес 33 · KW0 · 68 6A F1",
                        "ATKW0", "ATSP3", "ATIIA 33", "ATIB 10", "ATSH 68 6A F1", "1A 90")) {
                    return;
                }
                if (attempt(current, "ISO 9141-2 · адрес 10 · KW0 · 81 10 F1",
                        "ATKW0", "ATSP3", "ATIIA 10", "ATSH 81 10 F1", "1A 90")) {
                    return;
                }
                if (attempt(current, "KWP 5 бод · адрес 10 · 81 10 F1",
                        "ATKW0", "ATSP4", "ATIIA 10", "ATSH 81 10 F1", "1A 90")) {
                    return;
                }
                if (attempt(current, "KWP fast · 81 10 F1",
                        "ATKW0", "ATSP5", "ATSH 81 10 F1", "1A 90")) {
                    return;
                }
                log("=== ни один вариант не ответил ===");
                LinkStatus.error("0100 не ответил — протокол не определён");
            } catch (IOException e) {
                log("ошибка соединения: " + e.getMessage());
                LinkStatus.error("проба: " + e.getMessage());
                AppLog.e("probe", "ошибка соединения", e);
            } catch (RuntimeException e) {
                log("сбой пробы: " + e.getMessage());
                LinkStatus.error("проба: " + e.getMessage());
                AppLog.e("probe", "сбой пробы", e);
            } finally {
                ui.post(() -> {
                    probing = false;
                    updateStatus();
                    showResult("Подключение");
                });
            }
        });
    }

    private boolean probeGenericObd(ObdLink current) throws IOException {
        String pinned = Settings.obdProtocol(this);
        if (!pinned.isEmpty()) {
            log("--- OBD-II: протокол " + pinned + " + 0100 ---");
            current.send("ATSP" + pinned);
            String answer = current.send("0100");
            if (!answer.contains("41")) {
                log("протокол " + pinned + " не ответил — повтор");
                current.pause(500);
                answer = current.send("0100");
            }
            if (answer.contains("41")) {
                log("*** шина отвечает на стандартный OBD-запрос (протокол " + pinned + ") ***");
                current.markAdapterConfigured();
                return true;
            }
            log("протокол " + pinned + " не ответил — автоопределение");
        }
        log("--- OBD-II: автоопределение + 0100 ---");
        current.send("ATSP0");
        String answer = current.send("0100");
        if (answer.contains("41")) {
            log("*** шина отвечает на стандартный OBD-запрос ***");
            saveDetectedProtocol(current);
            return true;
        }
        current.pause(500);
        answer = current.send("0100");
        if (answer.contains("41")) {
            log("*** шина отвечает на стандартный OBD-запрос ***");
            saveDetectedProtocol(current);
            return true;
        }
        return false;
    }

    private void saveDetectedProtocol(ObdLink current) throws IOException {
        String raw = current.send("ATDPN");
        String option = Settings.normalizeObdProtocol(raw);
        if (!option.isEmpty()) {
            Settings.saveObdProtocol(this, option);
            log("протокол: " + option);
            AppLog.i("obd", "протокол из пробы: " + option);
            current.markAdapterConfigured();
        }
    }

    private boolean attempt(ObdLink current, String title, String... commands) throws IOException {
        log("--- " + title + " ---");
        current.send("ATPC");
        for (String command : commands) {
            String answer = current.send(command);
            if ("1A 90".equals(command)) {
                String vin = Obd.vinFromKwp(answer);
                if (Obd.isValidVin(vin)) {
                    Settings.saveVin(this, vin, Settings.VIN_SOURCE_KWP);
                    log("VIN (KWP2000, 1A 90): " + vin);
                    AppLog.i("vin", "1A 90 → " + vin);
                }
            }
            if (answer.contains("5A 90") || answer.contains("5A ")) {
                log("*** рабочий вариант: " + title + " ***");
                LinkStatus.connected("KWP2000 · " + title);
                log("--- чтение кодов ---");
                current.send("18 00 00 FF 00");
                return true;
            }
        }
        return false;
    }

    // --- Разовые сценарии ---

    private void runObdData() {
        ObdLink current = link;
        if (current == null || !requireDevice()) {
            return;
        }
        clearRecent();
        current.execute(() -> {
            try {
                if (!current.prepareObd()) {
                    log("нет связи: 0100 не ответил");
                    return;
                }
                List<Integer> first = current.queryPid(0x00);
                if (first.size() < 2) {
                    log("блок не ответил на 0100");
                    return;
                }
                List<Integer> supported = Obd.supported(first.subList(1, first.size()), 0x00);
                List<Integer> second = current.queryPid(0x20);
                if (second.size() > 1) {
                    supported.addAll(Obd.supported(second.subList(1, second.size()), 0x20));
                }
                log("поддержано PID: " + supported.size());
                Snapshot snapshot = current.readSnapshot(Arrays.asList(Sensor.values()));
                for (Sensor sensor : Sensor.values()) {
                    Double value = snapshot.get(sensor);
                    log(sensor.label + ": " + (value == null ? "—"
                            : Ui.value(sensor, value) + " " + sensor.unit));
                }
                log("расход — оценка по MAP, оборотам и температуре воздуха");
            } catch (IOException e) {
                log("ошибка соединения: " + e.getMessage());
                AppLog.e("snapshot", "ошибка соединения", e);
            } catch (RuntimeException e) {
                log("сбой: " + e.getMessage());
                AppLog.e("snapshot", "сбой", e);
            } finally {
                ui.post(() -> showResult("Снимок OBD"));
            }
        });
    }

    // --- Запись CSV ---

    private void toggleRecording() {
        if (recording) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    private void startRecording() {
        ObdLink current = link;
        if (current == null) {
            return;
        }
        if (!Settings.demo(this) && !requireDevice()) {
            return;
        }
        if (Settings.demo(this)) {
            log("включён демо-режим — пишу сгенерированные данные");
        }
        final int gen;
        synchronized (recordLock) {
            if (recording) {
                return;
            }
            recording = true;
            gen = ++recordGen;
        }
        setRecordingUi(true);
        CsvRecorder recorder = new CsvRecorder();
        current.execute(() -> {
            try {
                File file = recorder.start(this);
                synchronized (recordLock) {
                    if (!recording || gen != recordGen) {
                        // запись успели остановить, пока открывался файл
                        recorder.close();
                        return;
                    }
                    activeRecorder = recorder;
                    ui.post(() -> log("запись: " + file.getAbsolutePath()));
                    current.startPolling(new ObdLink.PollListener() {
                        private long lastScreen;

                        @Override
                        public void onValue(Sensor sensor, double value, long timeMs) {
                            // строки пишутся по циклу в onCycle
                        }

                        @Override
                        public void onCycle(Snapshot snapshot) {
                            if (!recording) {
                                return;
                            }
                            recorder.write(snapshot);
                            long now = System.currentTimeMillis();
                            if (now - lastScreen > 900) {
                                lastScreen = now;
                                Double rpm = snapshot.get(Sensor.RPM);
                                Double coolant = snapshot.get(Sensor.COOLANT);
                                Double fuel = snapshot.get(Sensor.FUEL);
                                log((rpm == null ? "—" : Ui.value(Sensor.RPM, rpm)) + " об/мин  "
                                        + (coolant == null ? "—" : Ui.value(Sensor.COOLANT, coolant))
                                        + " °C  " + (fuel == null ? "—" : Ui.value(Sensor.FUEL, fuel))
                                        + " л/ч");
                            }
                        }

                        @Override
                        public void onError(String message) {
                            if (!recording) {
                                return;
                            }
                            recording = false;
                            recorder.close();
                            activeRecorder = null;
                            ui.post(() -> {
                                setRecordingUi(false);
                                log("запись прервана: " + message);
                            });
                        }
                    });
                }
            } catch (IOException e) {
                recording = false;
                ui.post(() -> {
                    setRecordingUi(false);
                    log("не смог начать запись: " + e.getMessage());
                });
            } catch (RuntimeException e) {
                recording = false;
                recorder.close();
                ui.post(() -> {
                    setRecordingUi(false);
                    log("не смог начать запись: " + e.getMessage());
                });
            }
        });
    }

    private void stopRecording() {
        ObdLink current = link;
        synchronized (recordLock) {
            recording = false;
            recordGen++;
            if (current != null) {
                current.stopPolling();
            }
        }
        setRecordingUi(false);
        if (current != null) {
            // закрываем файл в том же потоке, где идёт запись
            current.execute(() -> {
                CsvRecorder recorder = activeRecorder;
                if (recorder != null) {
                    recorder.close();
                    activeRecorder = null;
                    File file = recorder.file();
                    log("запись остановлена: " + (file == null ? "—" : file.getAbsolutePath()));
                }
            });
        } else {
            CsvRecorder recorder = activeRecorder;
            if (recorder != null) {
                recorder.close();
                activeRecorder = null;
            }
        }
    }

    private boolean requireDevice() {
        if (recording) {
            toast("Идёт запись — сначала останови её");
            return false;
        }
        if (Settings.deviceAddress(this) == null) {
            toast("Сначала выбери адаптер");
            return false;
        }
        return true;
    }

    private void clearRecent() {
        synchronized (recent) {
            recent.setLength(0);
        }
    }

    private void log(String message) {
        AppLog.i("main", message);
        synchronized (recent) {
            recent.append(clock.format(new Date())).append("  ").append(message).append('\n');
            if (recent.length() > 16000) {
                recent.delete(0, recent.length() - 12000);
            }
        }
    }

    private void showResult(String title) {
        if (!resumed || isFinishing() || isDestroyed()) {
            return;
        }
        String text;
        synchronized (recent) {
            text = recent.toString();
        }
        if (text.trim().isEmpty()) {
            return;
        }
        TextView body = Ui.text(this, text, 10.5f, Ui.TEXT);
        body.setTypeface(Ui.mono(this));
        body.setTextIsSelectable(true);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        ScrollView scroll = new ScrollView(this);
        scroll.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton("Ок", null)
                .setNeutralButton("Диагностика", (dialog, which) ->
                        startActivity(new Intent(this, DiagnosticsActivity.class)))
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        link = ObdLink.shared(this);
        link.setSink(this::log);
        AppLog.i("main", "главный экран открыт");
        if (Settings.demo(this)) {
            LinkStatus.demo("демо-режим");
        } else if (!link.isProtocolReady()) {
            // Свежий запуск — ждём нажатия кнопки. Если вернулись с другого
            // экрана и связь уже установлена, состояние не сбрасываем.
            LinkStatus.waiting("нажми «Подключение»");
        }
        updateStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        AppLog.i("main", "главный экран закрыт");
        if (recording) {
            synchronized (recordLock) {
                recording = false;
                recordGen++;
                if (link != null) {
                    link.stopPolling();
                }
            }
            log("запись остановлена (экран закрыт)");
        }
        if (activeRecorder != null) {
            activeRecorder.close();
            activeRecorder = null;
        }
        if (recordTitle != null) {
            setRecordingUi(false);
        }
        if (link != null) {
            link.setSink(null);
            link = null;
        }
    }
}
