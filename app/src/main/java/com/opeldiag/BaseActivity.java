package com.opeldiag;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Общая основа экранов: своя тёмная шапка и учёт системных отступов.
 * На Android 11+ приложение рисуется от края до края (на Android 15 это
 * принудительно), поэтому сверху и снизу резервируются статус-бар, вырез
 * и навигационная панель. На старых версиях работает обычная раскладка.
 */
public abstract class BaseActivity extends Activity {

    private static final int REQUEST_BT_CONNECT = 4107;

    private TextView titleView;
    private FrameLayout contentHost;
    private LinkStatusView statusView;
    private Runnable pendingAdapterAction;

    /** Главный экран без стрелки «назад». */
    protected boolean isRootScreen() {
        return false;
    }

    /**
     * Выбор спаренного Bluetooth-адаптера. Результат сразу сохраняется в Settings,
     * поэтому при следующем запуске приложение его помнит. Список устройств
     * запрашивается только по явному вызову (первый запуск или «Сменить адаптер»).
     */
    @SuppressLint("MissingPermission") // проверка BLUETOOTH_CONNECT выполнена выше
    protected void pickAdapter(Runnable onChosen) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            pendingAdapterAction = () -> pickAdapter(onChosen);
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                    REQUEST_BT_CONNECT);
            return;
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            Toast.makeText(this, "Bluetooth не найден на устройстве", Toast.LENGTH_LONG).show();
            return;
        }
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Адаптер ELM327")
                    .setMessage("Нет спаренных устройств. Спарь адаптер в настройках Bluetooth "
                            + "телефона и повтори.")
                    .setPositiveButton("Понятно", null)
                    .show();
            return;
        }
        List<BluetoothDevice> devices = new ArrayList<>(bonded);
        String[] names = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            BluetoothDevice device = devices.get(i);
            String name = device.getName();
            if (name == null || name.isEmpty()) {
                name = "без имени";
            }
            names[i] = name + "\n" + device.getAddress();
        }
        new AlertDialog.Builder(this)
                .setTitle("Выбери адаптер")
                .setItems(names, (dialog, which) -> {
                    BluetoothDevice device = devices.get(which);
                    String name = device.getName();
                    if (name == null || name.isEmpty()) {
                        name = "адаптер";
                    }
                    Settings.saveDevice(this, device.getAddress(), name);
                    if (onChosen != null) {
                        onChosen.run();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQUEST_BT_CONNECT) {
            return;
        }
        Runnable action = pendingAdapterAction;
        pendingAdapterAction = null;
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (granted && action != null) {
            action.run();
        } else if (!granted) {
            Toast.makeText(this, "Без разрешения Bluetooth адаптер не выбрать",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        buildShell();
        AppLog.i("ui", getClass().getSimpleName() + " onCreate");
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Пока приложение на экране, не даём экрану погаснуть: идёт опрос
        // адаптера или запись, и сон телефона обрывает Bluetooth-сессию.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (statusView != null) {
            statusView.start();
        }
        AppLog.i("ui", getClass().getSimpleName() + " onResume");
    }

    @Override
    protected void onPause() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (statusView != null) {
            statusView.stop();
        }
        AppLog.i("ui", getClass().getSimpleName() + " onPause");
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        AppLog.i("ui", getClass().getSimpleName() + " onDestroy");
        super.onDestroy();
    }

    /** Хук для экранов, которым нужен тот же тик, что и индикатору связи. */
    protected void onLinkStatusTick() {
    }

    private void configureWindow() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            Api30.configureWindow(window);
        } else {
            window.setStatusBarColor(Ui.BG);
            window.setNavigationBarColor(Ui.BG);
        }
    }

    private void buildShell() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Ui.BG);
        header.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 12), 0);
        int headerHeight = Ui.dp(this, 54);

        if (!isRootScreen()) {
            ImageView back = new ImageView(this);
            back.setImageResource(R.drawable.ic_back);
            back.setColorFilter(Ui.TEXT);
            back.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = Ui.dp(this, 6);
            back.setPadding(pad, pad, pad, pad);
            back.setContentDescription("Назад");
            back.setBackground(Ui.clickable(this, 20, Ui.SURFACE_HIGH, Ui.STROKE, 0x44FFFFFF));
            back.setOnClickListener(v -> onBackPressed());
            LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                    Ui.dp(this, 42), Ui.dp(this, 42));
            backParams.rightMargin = Ui.dp(this, 10);
            header.addView(back, backParams);
        }

        View accentBar = new View(this);
        accentBar.setBackground(Ui.rounded(this, 2, Ui.ACCENT, 0, 0));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 4), Ui.dp(this, 20));
        barParams.leftMargin = isRootScreen() ? Ui.dp(this, 6) : 0;
        barParams.rightMargin = Ui.dp(this, 10);
        header.addView(accentBar, barParams);

        titleView = Ui.text(this, safeTitle(), 17, Ui.TEXT);
        titleView.setTypeface(Ui.display(this));
        titleView.setAllCaps(true);
        titleView.setLetterSpacing(0.05f);
        titleView.setSingleLine(true);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(titleView, new LinearLayout.LayoutParams(0, headerHeight, 1f));

        statusView = new LinkStatusView(this);
        statusView.setOnTick(this::onLinkStatusTick);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.leftMargin = Ui.dp(this, 8);
        header.addView(statusView, statusParams);

        column.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, headerHeight));

        View divider = new View(this);
        divider.setBackgroundColor(Ui.STROKE);
        column.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        contentHost = new FrameLayout(this);
        column.addView(contentHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        super.setContentView(root);

        if (Build.VERSION.SDK_INT >= 30) {
            Api30.applyInsets(root);
        }
    }

    private String safeTitle() {
        CharSequence title = getTitle();
        return title == null ? "OpelDiag" : title.toString();
    }

    @Override
    public void setTitle(CharSequence title) {
        super.setTitle(title);
        if (titleView != null) {
            titleView.setText(title == null ? "" : title);
        }
    }

    @Override
    public void setTitle(int titleId) {
        setTitle(getText(titleId));
    }

    @Override
    public void setContentView(View view) {
        if (contentHost == null) {
            return;
        }
        contentHost.removeAllViews();
        contentHost.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    public void setContentView(int layoutResID) {
        if (contentHost == null) {
            return;
        }
        View view = LayoutInflater.from(this).inflate(layoutResID, contentHost, false);
        setContentView(view);
    }

    @TargetApi(30)
    private static final class Api30 {

        private Api30() {
        }

        static void configureWindow(Window window) {
            window.setDecorFitsSystemWindows(false);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            window.setNavigationBarContrastEnforced(false);
        }

        static void applyInsets(View root) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                return WindowInsets.CONSUMED;
            });
            root.requestApplyInsets();
        }
    }
}
