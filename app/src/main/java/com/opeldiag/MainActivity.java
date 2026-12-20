package com.opeldiag;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private TextView demoBadge;
    private View heroDot;
    private TextView recordTitle;
    private TextView recordSubtitle;
    private TextView vinSubtitle;
    private ImageView recordIcon;
    private LinearLayout recordRoot;
    private LinearLayout heroActions;
    private ObdLink link;
    private volatile boolean recording;
    private volatile CsvRecorder activeRecorder;
    private volatile File lastLog;
    private final Object recordLock = new Object();
    private int recordGen;
    private String actionsAddress;
    private boolean actionsBuilt;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("OpelDiag 0.34 · Omega B 2.2 DTI");
        setContentView(buildLayout());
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

    private static final class Tile {
        final LinearLayout root;
        final TextView title;
        final TextView subtitle;
        final ImageView icon;

        Tile(LinearLayout root, TextView title, TextView subtitle, ImageView icon) {
            this.root = root;
            this.title = title;
            this.subtitle = subtitle;
            this.icon = icon;
        }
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
        heroTop.addView(Ui.caption(this, "Подключение"),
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

        addTileRow(tiles,
                new View[]{createFeatureTile("Показатели", "живые значения",
                        R.drawable.ic_gauge, Ui.ACCENT,
                        v -> openScreen(LiveDataActivity.class)).root},
                new float[]{1f});
        addTileRow(tiles,
                new View[]{
                        createCompactTile("Панель", "шкалы приборов", R.drawable.ic_dashboard,
                                Ui.ACCENT, v -> openScreen(DashboardActivity.class)).root,
                        createCompactTile("Графики", "кривые онлайн", R.drawable.ic_graph,
                                Ui.GOOD, v -> openScreen(GraphActivity.class)).root,
                        createCompactTile("Ошибки", "коды и кадры", R.drawable.ic_alert,
                                Ui.WARN, v -> openScreen(ErrorsActivity.class)).root
                },
                new float[]{1f, 1f, 1f});
        addTileRow(tiles,
                new View[]{
                        createWideTile("Поездка", "поездка и статистика", R.drawable.ic_route,
                                Ui.GOOD, v -> openScreen(TripActivity.class)).root,
                        createCompactTile("Логи", "CSV-файлы", R.drawable.ic_logs,
                                Ui.ACCENT, v -> openScreen(LogsActivity.class)).root
                },
                new float[]{2f, 1f});
        Tile vinTile = createCompactTile("VIN", "номер кузова", R.drawable.ic_vin,
                Ui.ACCENT, v -> openScreen(VinActivity.class));
        vinSubtitle = vinTile.subtitle;
        addTileRow(tiles,
                new View[]{
                        createCompactTile("Снимок OBD", "разовый опрос", R.drawable.ic_scan,
                                Ui.ACCENT, v -> runObdData()).root,
                        vinTile.root,
                        createCompactTile("Поделиться", "отправить лог", R.drawable.ic_share,
                                Ui.ACCENT, v -> shareLastLog()).root
                },
                new float[]{1f, 1f, 1f});
        Tile recordTile = createWideTile("Запись лога", "CSV онлайн", R.drawable.ic_record,
                Ui.ACCENT, v -> toggleRecording());
        recordTitle = recordTile.title;
        recordSubtitle = recordTile.subtitle;
        recordIcon = recordTile.icon;
        recordRoot = recordTile.root;
        addTileRow(tiles,
                new View[]{
                        recordTile.root,
                        createCompactTile("Настройки", "адаптер, диагностика",
                                R.drawable.ic_settings, Ui.ACCENT,
                                v -> openScreen(SettingsActivity.class)).root
                },
                new float[]{2f, 1f});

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
        LinearLayout.LayoutParams params = Ui.matchWrap();
        params.topMargin = Ui.dp(this, topDp);
        params.bottomMargin = Ui.dp(this, 2);
        root.addView(row, params);
    }

    /** Крупная карточка на всю ширину: главный раздел. */
    private Tile createFeatureTile(String title, String subtitle, int iconRes, int tint,
                                   View.OnClickListener action) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(android.view.Gravity.CENTER_VERTICAL);
        tile.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        tile.setBackground(Ui.clickableGradient(this, 20,
                new int[]{softFor(tint), Ui.SURFACE}, Ui.STROKE, 0x33FFFFFF));
        tile.setOnClickListener(action);

        ImageView icon = iconView(iconRes, tint, 42, 8, 12);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 42), Ui.dp(this, 42));
        iconParams.rightMargin = Ui.dp(this, 12);
        tile.addView(icon, iconParams);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = Ui.text(this, title, 17.5f, Ui.TEXT);
        titleView.setTypeface(Ui.display(this));
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView subtitleView = Ui.text(this, subtitle, 11, Ui.MUTED);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textColumn.addView(titleView, Ui.matchWrap());
        textColumn.addView(subtitleView, Ui.matchWrap());
        tile.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = chevron(20, tint, true);
        tile.addView(arrow, new LinearLayout.LayoutParams(
                Ui.dp(this, 28), Ui.dp(this, 28)));
        return new Tile(tile, titleView, subtitleView, icon);
    }

    /** Широкая карточка 2/3: горизонтальная, как главная, но компактнее. */
    private Tile createWideTile(String title, String subtitle, int iconRes, int tint,
                                View.OnClickListener action) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(android.view.Gravity.CENTER_VERTICAL);
        tile.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        tile.setBackground(Ui.clickableGradient(this, 18,
                new int[]{softFor(tint), Ui.SURFACE}, Ui.STROKE, 0x33FFFFFF));
        tile.setOnClickListener(action);

        ImageView icon = iconView(iconRes, tint, 36, 7, 11);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 36), Ui.dp(this, 36));
        iconParams.rightMargin = Ui.dp(this, 10);
        tile.addView(icon, iconParams);

        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = Ui.text(this, title, 15.5f, Ui.TEXT);
        titleView.setTypeface(Ui.display(this));
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView subtitleView = Ui.text(this, subtitle, 10.5f, Ui.MUTED);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textColumn.addView(titleView, Ui.matchWrap());
        textColumn.addView(subtitleView, Ui.matchWrap());
        tile.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = chevron(16, tint, true);
        tile.addView(arrow, new LinearLayout.LayoutParams(
                Ui.dp(this, 24), Ui.dp(this, 24)));
        return new Tile(tile, titleView, subtitleView, icon);
    }

    /** Компактная вертикальная карточка 1/3: иконка сверху, подпись снизу. */
    private Tile createCompactTile(String title, String subtitle, int iconRes, int tint,
                                   View.OnClickListener action) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 9), Ui.dp(this, 8));
        tile.setBackground(Ui.clickableGradient(this, 18,
                new int[]{Ui.SURFACE_HIGH, Ui.SURFACE}, Ui.STROKE, 0x33FFFFFF));
        tile.setOnClickListener(action);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView icon = iconView(iconRes, tint, 32, 6, 10);
        top.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView arrow = chevron(15, tint, false);
        top.addView(arrow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tile.addView(top, Ui.matchWrap());

        View gap = new View(this);
        tile.addView(gap, new LinearLayout.LayoutParams(1, 0, 1f));

        TextView titleView = Ui.text(this, title, 13.5f, Ui.TEXT);
        titleView.setTypeface(Ui.display(this));
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView subtitleView = Ui.text(this, subtitle, 9.5f, Ui.MUTED);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(titleView, Ui.matchWrap());
        tile.addView(subtitleView, Ui.matchWrap());
        return new Tile(tile, titleView, subtitleView, icon);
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

    private void addTileRow(LinearLayout parent, View[] tiles, float[] weights) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, weights[i]);
            int m = Ui.dp(this, 4);
            params.setMargins(m, m, m, m);
            row.addView(tiles[i], params);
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
        if (address != null) {
            heroDevice.setText(Settings.deviceName(this));
            heroDetail.setText("Bluetooth SPP · " + address + " · " + state.label());
            heroDetail.setTextColor(state.color());
            heroDot.setBackground(Ui.rounded(this, 5, state.color(), 0, 0));
        } else {
            heroDevice.setText("Адаптер не выбран");
            heroDetail.setText("ELM327 Bluetooth SPP · нет связи");
            heroDetail.setTextColor(Ui.MUTED);
            heroDot.setBackground(Ui.rounded(this, 5, Ui.MUTED, 0, 0));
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
        if (actionsBuilt && same) {
            return;
        }
        actionsBuilt = true;
        actionsAddress = address;
        heroActions.removeAllViews();
        if (address != null) {
            Button probe = Ui.primaryButton(this, "Подключение", v -> runProbe());
            heroActions.addView(probe, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)));
        } else {
            Button pick = Ui.primaryButton(this, "Выбрать адаптер",
                    v -> pickAdapter(this::onAdapterChosen));
            Button probe = Ui.button(this, "Подключение", v -> runProbe());
            heroActions.addView(pick, actionParams(true));
            heroActions.addView(probe, actionParams(false));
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
        if (current == null) {
            return;
        }
        if (!requireDevice()) {
            return;
        }
        clearRecent();
        current.execute(() -> {
            try {
                if (current.isProtocolReady()) {
                    log("адаптер уже подключён, протокол " + Settings.obdProtocol(this));
                    String answer = current.send("0100");
                    log(answer.contains("41")
                            ? "*** шина отвечает на стандартный OBD-запрос ***"
                            : "0100 не ответил");
                    return;
                }
                current.connect();
                current.setTimeout(PROBE_TIMEOUT_MS);
                current.resetAdapter();
                if (probeGenericObd(current)) {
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
            } catch (IOException e) {
                log("ошибка соединения: " + e.getMessage());
                LinkStatus.error("проба: " + e.getMessage());
                AppLog.e("probe", "ошибка соединения", e);
            } catch (RuntimeException e) {
                log("сбой пробы: " + e.getMessage());
                LinkStatus.error("проба: " + e.getMessage());
                AppLog.e("probe", "сбой пробы", e);
            } finally {
                ui.post(() -> showResult("Подключение"));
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
                    lastLog = file;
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

    private void shareLastLog() {
        File file = lastLog;
        if (file == null || !file.exists()) {
            file = LogFiles.latest(this);
        }
        if (file == null) {
            toast("Логов нет — сначала запиши лог кнопкой «Запись лога»");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/csv");
        Uri uri = LogProvider.uriFor(file);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, file.getName());
        send.setClipData(ClipData.newRawUri(file.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        log("отдаю файл: " + file.getName());
        startActivity(Intent.createChooser(send, "Куда отправить лог"));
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
        updateStatus();
        if (!Settings.demo(this) && Settings.deviceAddress(this) != null) {
            link.warmUp();
        }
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
