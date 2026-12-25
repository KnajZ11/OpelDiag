package com.opeldiag;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;

import com.opeldiag.core.Elm327Client;
import com.opeldiag.core.EngineConfig;
import com.opeldiag.core.FuelEstimator;
import com.opeldiag.core.Obd;
import com.opeldiag.core.PollScheduler;
import com.opeldiag.core.Sensor;
import com.opeldiag.core.Snapshot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Одна сессия связи с ELM327 для экрана. Держит Bluetooth-сокет, протокол,
 * фоновый поток и опрос датчиков. В демо-режиме машина не нужна.
 */
public class ObdLink {

    public interface LogSink {
        void log(String message);
    }

    public interface PollListener {
        void onValue(Sensor sensor, double value, long timeMs);

        void onCycle(Snapshot snapshot);

        void onError(String message);
    }

    private static final int PAUSE_STEP_MS = 120;
    private static final int PAUSE_AFTER_RESET_MS = 600;
    private static final int STEP_TIMEOUT_MS = 8000;
    private static final int OBD_TIMEOUT_MS = 15000;
    private static final int POLL_TIMEOUT_MS = 5000;
    private static final int QUICK_CHECK_MS = 2500;
    private static final int KWP_TIMEOUT_MS = 6000;
    private static final int DEMO_PERIOD_MS = 350;

    private final Context context;
    private volatile LogSink sink;
    private final Set<Integer> warnedPids = new HashSet<>();
    private final Elm327Client elm = new Elm327Client();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean protocolReady;
    private volatile boolean polling;
    private volatile boolean closed;
    private volatile boolean atrvWarned;
    private volatile int sessionId;
    private volatile PollListener pollListener;
    private Snapshot lastSnapshot = new Snapshot(0);
    private int pollTick;

    /**
     * Адаптер ELM327 помнит выбранный протокол и настройки, пока запитан.
     * После первого успешного подключения новые экраны не гоняют автопоиск
     * заново: проверяют 0100 и сразу начинают опрос.
     */
    private static volatile String readyAddress = "";
    private static volatile String readyProtocol = "";

    private static boolean isAdapterReady(String address) {
        return address != null && !address.isEmpty()
                && address.equals(readyAddress) && !readyProtocol.isEmpty();
    }

    private static void markAdapterReady(String address, String protocol) {
        readyAddress = address == null ? "" : address;
        readyProtocol = protocol == null ? "" : protocol;
    }

    private static void clearAdapterReady() {
        readyAddress = "";
        readyProtocol = "";
    }

    /** Запомнить, что адаптер уже настроен на текущий протокол (после пробы связи). */
    public void markAdapterConfigured() {
        protocolReady = true;
        markAdapterReady(Settings.deviceAddress(context), Settings.obdProtocol(context));
    }

    private static ObdLink sharedInstance;

    /**
     * Одно соединение на всё приложение, пока оно на переднем плане: переход
     * между «Показателями», «Панелью», «Графиками» и «Поездкой» не закрывает
     * сокет и не запускает подключение заново. Закрывается в фоне через
     * {@link #closeShared()} из DiagApp.
     */
    public static synchronized ObdLink shared(Context context) {
        if (sharedInstance == null || sharedInstance.closed) {
            sharedInstance = new ObdLink(context, null);
        }
        return sharedInstance;
    }

    public static synchronized void closeShared() {
        ObdLink old = sharedInstance;
        sharedInstance = null;
        if (old != null) {
            old.close();
        }
    }

    public void setSink(LogSink newSink) {
        this.sink = newSink != null ? newSink : message -> { };
    }

    public boolean isProtocolReady() {
        return protocolReady && !closed;
    }

    /**
     * Фоновое подключение при открытии главного экрана: пока владелец выбирает
     * раздел, адаптер уже подключается и определяет протокол. Работает в том же
     * общем рабочем потоке, поэтому следующий экран просто продолжит опрос.
     */
    public void warmUp() {
        if (closed) {
            return;
        }
        execute(() -> {
            if (closed || polling || protocolReady) {
                return;
            }
            try {
                if (ensureProtocol(false, true)) {
                    log("адаптер готов, протокол " + Settings.obdProtocol(context));
                } else {
                    log("адаптер не ответил на 0100");
                }
            } catch (IOException e) {
                AppLog.w("obd", "прогрев: " + e.getMessage());
            } catch (RuntimeException e) {
                AppLog.w("obd", "прогрев, сбой: " + e.getMessage());
            }
        });
    }

    public ObdLink(Context context, LogSink sink) {
        this.context = context.getApplicationContext();
        this.sink = sink != null ? sink : message -> { };
    }

    public void execute(Runnable task) {
        if (closed) {
            return;
        }
        try {
            worker.execute(task);
        } catch (RuntimeException e) {
            AppLog.w("obd", "задача не запущена: " + e.getMessage());
        }
    }

    public boolean hasDevice() {
        return Settings.deviceAddress(context) != null;
    }

    public boolean isDemo() {
        return Settings.demo(context);
    }

    public String deviceName() {
        return Settings.deviceName(context);
    }

    public int stepTimeoutMs() {
        return STEP_TIMEOUT_MS;
    }

    public void rememberDevice(String address, String name) {
        Settings.saveDevice(context, address, name);
    }

    public void connect() throws IOException {
        if (elm.isConnected()) {
            LinkStatus.connected("сокет уже открыт");
            return;
        }
        String address = Settings.deviceAddress(context);
        if (address == null || address.isEmpty()) {
            LinkStatus.error("адаптер не выбран");
            throw new IOException("адаптер не выбран");
        }
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            LinkStatus.error("Bluetooth не найден");
            throw new IOException("Bluetooth не найден");
        }
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(address);
        } catch (IllegalArgumentException e) {
            LinkStatus.error("неверный адрес адаптера");
            throw new IOException("неверный адрес адаптера");
        }
        log("соединяюсь с " + Settings.deviceName(context));
        LinkStatus.connecting("соединяюсь с " + Settings.deviceName(context));
        AppLog.i("obd", "connect → " + address + " / " + Settings.deviceName(context));
        try {
            elm.connect(device);
        } catch (SecurityException e) {
            LinkStatus.error("нет разрешения Bluetooth");
            AppLog.e("obd", "нет разрешения Bluetooth", e);
            throw new IOException("нет разрешения Bluetooth");
        } catch (IOException e) {
            if (closed) {
                // Экран уже закрыт: обрыв connect — это отмена, а не ошибка адаптера.
                AppLog.i("obd", "connect прерван: экран закрыт");
                throw e;
            }
            LinkStatus.error("сокет не открылся: " + e.getMessage());
            AppLog.e("obd", "сокет не открылся", e);
            throw e;
        }
        log("соединение установлено");
        LinkStatus.connecting("сокет открыт, проверяю протокол");
        AppLog.i("obd", "сокет открыт");
        protocolReady = false;
    }

    public void setTimeout(int millis) {
        elm.setTimeout(millis);
    }

    public void resetAdapter() throws IOException {
        protocolReady = false;
        clearAdapterReady();
        LinkStatus.connecting("сброс адаптера");
        send("ATZ");
        pause(PAUSE_AFTER_RESET_MS);
        send("ATE0");
        send("ATST FF");
        send("ATAT1");
    }

    /** Подготовка адаптера и проверка запомненного протокола (или автоопределение). */
    public boolean prepareObd() throws IOException {
        return prepareObd(true);
    }

    /**
     * То же, но с выбором: запрашивать ли VIN автоматически. Экран «VIN»
     * сам читает VIN и передаёт false, чтобы не слать 09 02 дважды.
     */
    public boolean prepareObd(boolean autoVin) throws IOException {
        return ensureProtocol(true, autoVin);
    }

    private boolean ensureProtocol(boolean verbose) throws IOException {
        return ensureProtocol(verbose, true);
    }

    private void configureAdapter(boolean verbose, String protocol) throws IOException {
        String[] commands = protocol == null
                ? new String[]{"ATD", "ATE0", "ATST FF", "ATAT1", "ATSP0"}
                : new String[]{"ATD", "ATE0", "ATST FF", "ATAT1", "ATSP" + protocol};
        for (String command : commands) {
            if (verbose) {
                send(command);
            } else {
                sendQuiet(command);
            }
        }
        pause(200);
    }

    private boolean ensureProtocol(boolean verbose, boolean autoVin) throws IOException {
        connect();
        elm.setTimeout(OBD_TIMEOUT_MS);
        if (protocolReady) {
            LinkStatus.connected("протокол уже определён");
            if (autoVin) {
                autoReadVinIfNeeded();
            }
            return true;
        }
        String address = Settings.deviceAddress(context);

        // 1. Не трогаем настройки ELM: если адаптер ещё помнит протокол с
        // прошлого подключения, 0100 ответит почти сразу. Короткий таймаут,
        // чтобы не ждать автопоиск, если адаптер всё же сброшен питанием.
        LinkStatus.connecting("проверяю адаптер (0100)");
        elm.setTimeout(QUICK_CHECK_MS);
        String quick = "";
        boolean timedOut = false;
        try {
            quick = verbose ? send("0100") : sendQuiet("0100");
        } catch (IOException e) {
            timedOut = true;
            AppLog.w("obd", "быстрая проверка 0100: " + e.getMessage());
        } finally {
            elm.setTimeout(OBD_TIMEOUT_MS);
        }
        if (quick.contains("41 00")) {
            if (verbose) {
                send("ATE0");
                send("ATST FF");
                send("ATAT1");
            } else {
                sendQuiet("ATE0");
                sendQuiet("ATST FF");
                sendQuiet("ATAT1");
            }
            String chosen = verbose ? send("ATDPN") : sendQuiet("ATDPN");
            String option = Settings.normalizeObdProtocol(chosen);
            if (option.isEmpty()) {
                option = Settings.obdProtocol(context);
            } else {
                Settings.saveObdProtocol(context, option);
            }
            markAdapterReady(address, option);
            protocolReady = true;
            LinkStatus.connected("протокол " + option + " готов");
            AppLog.i("obd", "быстро: 0100 ответил сразу, протокол " + option);
            if (verbose) {
                log("адаптер ответил сразу (протокол " + option + ")");
            }
            if (autoVin) {
                autoReadVinIfNeeded();
            }
            return true;
        }
        AppLog.i("obd", "быстрая проверка 0100 не прошла: "
                + (quick.isEmpty() ? "(пусто)" : quick));
        if (timedOut || quick.isEmpty() || quick.contains("SEARCHING")) {
            // Недочитанный автопоиск мог остаться в буфере — открываем сокет заново.
            elm.setTimeout(OBD_TIMEOUT_MS);
            elm.close();
            connect();
            elm.setTimeout(OBD_TIMEOUT_MS);
        }
        clearAdapterReady();

        // После обрыва шины (например, при заводке или выключении зажигания)
        // ELM327 может застрять в SEARCHING/UNABLE TO CONNECT и не выйти из
        // него с ATD. Полный сброс ATZ возвращает адаптер к рабочему состоянию.
        AppLog.i("obd", "0100 не прошёл — сброс адаптера (ATZ)");
        LinkStatus.connecting("сброс адаптера");
        try {
            send("ATZ");
            pause(PAUSE_AFTER_RESET_MS);
        } catch (IOException e) {
            AppLog.w("obd", "ATZ не прошёл: " + e.getMessage());
        }

        // 2. Пробуем сохранённый протокол один раз; если ECU спит, повтор
        // только тратит время — быстрее сразу перейти к автоопределению.
        String pinned = Settings.obdProtocol(context);
        if (!pinned.isEmpty()) {
            LinkStatus.connecting("протокол " + pinned + " (0100)");
            configureAdapter(verbose, pinned);
            String answer = verbose ? send("0100") : sendQuiet("0100");
            if (answer.contains("41 00")) {
                protocolReady = true;
                markAdapterReady(address, pinned);
                LinkStatus.connected("протокол " + pinned + " подтверждён");
                AppLog.i("obd", "протокол из памяти: " + pinned);
                if (verbose) {
                    log("протокол " + pinned + " подтверждён без автопоиска");
                }
                if (autoVin) {
                    autoReadVinIfNeeded();
                }
                return true;
            }
            if (verbose) {
                log("протокол " + pinned + " не ответил — автоопределение");
            }
            AppLog.w("obd", "протокол " + pinned + " не ответил: "
                    + (answer.isEmpty() ? "(пусто)" : answer));
        }

        // 3. Автоопределение ELM. Найденный протокол не переключаем через
        // ATSP: ELM уже работает на нём и запоминает его до следующего сброса.
        LinkStatus.connecting("определяю протокол (0100)");
        configureAdapter(verbose, null);
        String answer = verbose ? send("0100") : sendQuiet("0100");
        if (!answer.contains("41 00")) {
            if (verbose) {
                log("автопоиск не дал ответа на 0100");
            }
            LinkStatus.error("0100 не ответил — протокол не определён");
            AppLog.w("obd", "0100 не ответил: " + (answer.isEmpty() ? "(пусто)" : answer));
            return false;
        }
        String chosen = verbose ? send("ATDPN") : sendQuiet("ATDPN");
        String option = Settings.normalizeObdProtocol(chosen);
        if (!option.isEmpty()) {
            Settings.saveObdProtocol(context, option);
            markAdapterReady(address, option);
            if (verbose) {
                log("протокол определён: " + option);
            }
        }
        protocolReady = true;
        String label = option.isEmpty() ? chosen.trim() : option;
        LinkStatus.connected("протокол " + label + " определён");
        AppLog.i("obd", "протокол: " + label);
        if (autoVin) {
            autoReadVinIfNeeded();
        }
        return true;
    }

    /**
     * Один раз при первом успешном подключении пробует прочитать VIN
     * стандартным запросом 09 02 (обычный OBD, без KWP2000). Если блок
     * ответил NO DATA, попытка помечается и опрос больше не задерживает;
     * вручную VIN читается с экрана «VIN».
     */
    public void autoReadVinIfNeeded() {
        if (Settings.vinAutoTried(context)) {
            return;
        }
        try {
            String raw = sendQuiet("0902");
            String vin = Obd.vin(raw);
            if (Obd.isValidVin(vin)) {
                Settings.saveVin(context, vin, Settings.VIN_SOURCE_OBD);
                log("VIN прочитан автоматически: " + vin);
                AppLog.i("vin", "авто 09 02 → " + vin);
            } else {
                Settings.markVinAutoTried(context);
                String shown = raw == null ? "" : raw.replace('\n', ' ').replace('\r', ' ').trim();
                if (shown.isEmpty()) {
                    shown = "(пусто)";
                }
                log("VIN автоматически не прочитан (09 02 → " + shown + ")");
                AppLog.i("vin", "авто 09 02 без VIN: " + shown);
            }
        } catch (IOException e) {
            // не помечаем попытку: при следующем подключении попробуем ещё раз
            AppLog.w("vin", "авто 09 02: " + e.getMessage());
        } catch (RuntimeException e) {
            AppLog.w("vin", "авто 09 02 сбой: " + e.getMessage());
        }
    }

    /**
     * Чтение VIN по Opel KWP2000 (ISO 14230-4, быстрая инициализация).
     * Последовательность проверена на Opel Corsa C с ELM327: ATSP5 + ATH1,
     * ATSH 81 &lt;адрес&gt; F1, ATFI, затем заголовок с длиной данных
     * ATSH 82 &lt;адрес&gt; F1 и запрос 1A 90 (ReadDataByLocalIdentifier).
     * Перед ним пробуем StartDiagnosticSession 10 92 (подтверждён на Astra G,
     * MIT-репозиторий astra-kline-diagnostics): часть KWP2000-блоков без
     * активной сессии игнорирует 1A 90. Если ответ 7F 21 (busyRepeat) или
     * 7F 78 (responsePending), шлём TesterPresent 3E 00 и повторяем запрос.
     * Адреса двигателя 0x10-0x17: у дизелей Opel чаще 0x11, у бензиновых 0x10.
     *
     * @param detail сюда пишется краткий ход попыток для журнала и экрана
     * @return VIN или пустая строка
     */
    public String readVinKwp(StringBuilder detail) throws IOException {
        elm.setTimeout(KWP_TIMEOUT_MS);
        int[] addresses = {0x11, 0x10, 0x12, 0x13, 0x15, 0x17};
        for (int addr : addresses) {
            StringBuilder line = new StringBuilder(String.format(Locale.US, "0x%02X: ", addr));
            if (!kwpInit(addr, line)) {
                detail.append(line).append('\n');
                AppLog.i("vin", "KWP " + line);
                continue;
            }
            String session = sendKwpPayload(addr, "1092", 1);
            line.append("; 10 92 ").append(brief(session));
            String raw = sendKwpPayload(addr, "1A90", 2);
            line.append("; 1A 90 ").append(brief(raw));
            detail.append(line).append('\n');
            AppLog.i("vin", "KWP " + line);
            String vin = Obd.vinFromKwp(raw);
            if (Obd.isValidVin(vin)) {
                return vin;
            }
        }
        return "";
    }

    /** Результат чтения/стирания DTC по Opel KWP2000. */
    public static final class FaultResult {
        public final boolean ok;
        public final int address;
        public final String raw;
        public final List<Obd.DtcRecord> dtcs;
        public final String detail;

        FaultResult(boolean ok, int address, String raw,
                    List<Obd.DtcRecord> dtcs, String detail) {
            this.ok = ok;
            this.address = address;
            this.raw = raw;
            this.dtcs = dtcs;
            this.detail = detail;
        }
    }

    /**
     * Чтение сохранённых DTC по Opel KWP2000: быстрый init, сессия 10 92,
     * запрос 18 00 FF 00 (ReadDTCByStatus, все группы). Если блок не понял
     * группу/статус — пробуем 18 02 FF 00. Перебираем адреса двигателя, пока
     * блок не ответит положительным 58.
     */
    public FaultResult readFaultsKwp() throws IOException {
        elm.setTimeout(KWP_TIMEOUT_MS);
        int[] addresses = {0x11, 0x10, 0x12, 0x13, 0x15, 0x17};
        StringBuilder detail = new StringBuilder();
        for (int addr : addresses) {
            StringBuilder line = new StringBuilder(String.format(Locale.US, "0x%02X: ", addr));
            if (!kwpInit(addr, line)) {
                detail.append(line).append('\n');
                AppLog.i("kwp", "DTC " + line);
                continue;
            }
            String session = sendKwpPayload(addr, "1092", 1);
            line.append("; 10 92 ").append(brief(session));
            String raw = sendKwpPayload(addr, "1800FF00", 2);
            line.append("; 18 00 FF 00 ").append(brief(raw));
            boolean positive = Obd.kwpHasService(raw, 0x58);
            List<Obd.DtcRecord> dtcs = Obd.kwpDtcs(raw);
            if (!positive) {
                String alt = sendKwpPayload(addr, "1802FF00", 1);
                line.append("; 18 02 FF 00 ").append(brief(alt));
                if (Obd.kwpHasService(alt, 0x58)) {
                    raw = alt;
                    positive = true;
                    dtcs = Obd.kwpDtcs(alt);
                }
            }
            detail.append(line).append('\n');
            AppLog.i("kwp", "DTC " + line);
            if (positive) {
                return new FaultResult(true, addr, raw, dtcs, detail.toString());
            }
        }
        return new FaultResult(false, 0, "", new ArrayList<>(), detail.toString());
    }

    /**
     * Стирание DTC по Opel KWP2000: ClearDiagnosticInformation 14 FF 00
     * (все группы). Положительный ответ — 54; только после подтверждения
     * владельцем в диалоге.
     */
    public FaultResult clearFaultsKwp() throws IOException {
        elm.setTimeout(KWP_TIMEOUT_MS);
        int[] addresses = {0x11, 0x10, 0x12, 0x13, 0x15, 0x17};
        StringBuilder detail = new StringBuilder();
        for (int addr : addresses) {
            StringBuilder line = new StringBuilder(String.format(Locale.US, "0x%02X: ", addr));
            if (!kwpInit(addr, line)) {
                detail.append(line).append('\n');
                AppLog.i("kwp", "clear " + line);
                continue;
            }
            String session = sendKwpPayload(addr, "1092", 1);
            line.append("; 10 92 ").append(brief(session));
            String raw = sendKwpPayload(addr, "14FF00", 2);
            line.append("; 14 FF 00 ").append(brief(raw));
            detail.append(line).append('\n');
            AppLog.i("kwp", "clear " + line);
            if (Obd.kwpHasService(raw, 0x54)) {
                return new FaultResult(true, addr, raw, new ArrayList<>(), detail.toString());
            }
        }
        return new FaultResult(false, 0, "", new ArrayList<>(), detail.toString());
    }

    /** Быстрый KWP init и проверка ответа ATFI; строку хода пишет в line. */
    private boolean kwpInit(int addr, StringBuilder line) throws IOException {
        sendQuiet("ATSP5");
        sendQuiet("ATE0");
        sendQuiet("ATH1");
        sendQuiet("ATL0");
        sendQuiet(String.format(Locale.US, "ATSH 81 %02X F1", addr));
        String init = sendQuiet("ATFI");
        line.append("ATFI ").append(brief(init));
        return init.toUpperCase(Locale.US).contains("OK");
    }

    /** KWP-запрос с правильной длиной в ATSH и повтором через TesterPresent 3E 00. */
    private String sendKwpPayload(int addr, String hexPayload, int attempts) throws IOException {
        if (hexPayload == null || hexPayload.length() < 2 || (hexPayload.length() & 1) != 0) {
            return "";
        }
        int dataLen = hexPayload.length() / 2;
        String header = String.format(Locale.US, "ATSH %02X %02X F1",
                0x80 | (dataLen & 0x3F), addr);
        sendQuiet(header);
        String raw = "";
        for (int attempt = 0; attempt < attempts; attempt++) {
            raw = sendQuiet(hexPayload);
            String upper = raw.toUpperCase(Locale.US);
            boolean pending = upper.contains("7F")
                    && (upper.contains(" 78") || upper.contains(" 21"));
            boolean noData = upper.contains("NO DATA");
            if (attempt + 1 >= attempts || !(pending || noData)) {
                return raw;
            }
            sendQuiet(String.format(Locale.US, "ATSH 82 %02X F1", addr));
            sendQuiet("3E00");
            pause(150);
            sendQuiet(header);
        }
        return raw;
    }

    /** Вернуть адаптер из KWP2000 в стандартный OBD после чтения/стирания. */
    public boolean restoreStandardObd() throws IOException {
        elm.setTimeout(OBD_TIMEOUT_MS);
        resetAdapter();
        return prepareObd(false);
    }

    private static String brief(String raw) {
        if (raw == null) {
            return "(пусто)";
        }
        String text = raw.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            return "(пусто)";
        }
        return text.length() > 90 ? text.substring(0, 90) + "…" : text;
    }

    /** Ответ адаптера считается живым, только если это не NO DATA и не ошибка. */
    private static void touchIfData(String answer) {
        if (answer == null) {
            return;
        }
        String upper = answer.trim().toUpperCase(Locale.US);
        if (upper.isEmpty()
                || upper.contains("NO DATA")
                || upper.contains("UNABLE TO CONNECT")
                || upper.contains("BUS INIT")
                || upper.contains("ERROR")
                || upper.equals("?")) {
            return;
        }
        LinkStatus.touch();
    }

    public String send(String command) throws IOException {
        try {
            String answer = elm.sendCommand(command);
            touchIfData(answer);
            log("  " + command + " → " + (answer.isEmpty() ? "(пусто)" : answer));
            return answer;
        } finally {
            pause(PAUSE_STEP_MS);
        }
    }

    public String sendQuiet(String command) throws IOException {
        try {
            String answer = elm.sendCommand(command);
            touchIfData(answer);
            return answer;
        } finally {
            // K-линии нужна пауза между кадрами: без неё ECU иногда отвечает NO DATA.
            pause(PAUSE_STEP_MS);
        }
    }

    /** Один PID с повтором: после паузы первый запрос на K-линии может не пройти. */
    public List<Integer> queryPid(int pid) throws IOException {
        String command = Obd.pidCommand(pid);
        for (int attempt = 0; attempt < 2; attempt++) {
            List<Integer> data = Obd.payload(send(command), 0x41);
            if (data.size() > 1) {
                return data;
            }
            if (attempt == 0) {
                pause(150);
            }
        }
        return new ArrayList<>();
    }

    /** Тихий опрос для записи и графиков: без эха команд, с повтором при отказе. */
    public Double readPidQuiet(int pid) throws IOException {
        String command = Obd.pidCommand(pid);
        String raw = "";
        for (int attempt = 0; attempt < 2; attempt++) {
            raw = sendQuiet(command);
            if (raw == null || raw.trim().isEmpty()) {
                // ELM327 не ответил даже эхом/NO DATA: это обрыв, а не «нет данных».
                throw new IOException("адаптер не ответил на " + command);
            }
            List<Integer> data = Obd.payload(raw, 0x41);
            if (data.size() > 1) {
                Double value = Obd.numeric(pid, data.subList(1, data.size()));
                if (value != null) {
                    return value;
                }
            }
            if (attempt == 0) {
                pause(120);
            }
        }
        if (warnedPids.add(pid)) {
            log(command + " → " + (raw.isEmpty() ? "(пусто)" : raw) + " — пропуск");
            AppLog.w("obd", command + " → "
                    + (raw.isEmpty() ? "(пусто)" : raw) + " — пропуск");
        }
        return null;
    }

    private Double readVoltageQuiet() throws IOException {
        String raw = sendQuiet("ATRV");
        if (raw != null) {
            Matcher m = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*V", Pattern.CASE_INSENSITIVE)
                    .matcher(raw);
            if (m.find()) {
                try {
                    return Double.parseDouble(m.group(1).replace(',', '.'));
                } catch (NumberFormatException ignored) {
                    // ниже сообщим один раз
                }
            }
        }
        if (!atrvWarned) {
            atrvWarned = true;
            log("ATRV → " + (raw == null || raw.isEmpty() ? "(пусто)" : raw)
                    + " — напряжение не распознано");
            AppLog.w("obd", "ATRV → " + (raw == null || raw.isEmpty() ? "(пусто)" : raw)
                    + " — напряжение не распознано");
        }
        return null;
    }

    public static final class DistanceCounters {
        /** PID 0x31: расстояние с момента сброса кодов, км; null — блок не отдал. */
        public final Double sinceCodesClearedKm;
        /** PID 0x21: расстояние с горящей лампой MIL, км; null — блок не отдал. */
        public final Double withMilKm;

        public DistanceCounters(Double sinceCodesClearedKm, Double withMilKm) {
            this.sinceCodesClearedKm = sinceCodesClearedKm;
            this.withMilKm = withMilKm;
        }
    }

    /**
     * Пытается прочитать стандартные счётчики расстояния. Это не одометр:
     * PID 31 обнуляется вместе с кодами, PID 21 идёт только при горящей лампе.
     * На EDC15M оба PIDs выше 0x20 не поддерживаются — вернутся null.
     */
    public DistanceCounters readDistanceCounters() throws IOException {
        Double sinceClear = readPidQuiet(0x31);
        pause(150);
        Double withMil = readPidQuiet(0x21);
        return new DistanceCounters(sinceClear, withMil);
    }

    public Double readSensor(Sensor sensor) throws IOException {
        if (sensor == Sensor.VOLTAGE) {
            return readVoltageQuiet();
        }
        if (sensor == Sensor.FUEL) {
            return null;
        }
        if (sensor.pid >= 0) {
            return readPidQuiet(sensor.pid);
        }
        return null;
    }

    /** Разовый снимок выбранных датчиков (для кнопки «Снимок OBD»). */
    public Snapshot readSnapshot(List<Sensor> sensors) throws IOException {
        Snapshot snapshot = new Snapshot(System.currentTimeMillis());
        for (Sensor sensor : sensors) {
            if (sensor == Sensor.FUEL) {
                continue;
            }
            Double value = readSensor(sensor);
            snapshot.set(sensor, value);
        }
        Double fuel = computeFuel(snapshot);
        snapshot.set(Sensor.FUEL, fuel);
        snapshot.timeMs = System.currentTimeMillis();
        return snapshot;
    }

    private Double computeFuel(Snapshot snapshot) {
        Double rpm = snapshot.get(Sensor.RPM);
        Double map = snapshot.get(Sensor.MAP);
        Double air = snapshot.get(Sensor.INTAKE);
        if (rpm == null || map == null || air == null) {
            return null;
        }
        EngineConfig config = Settings.engineConfig(context);
        Double speed = snapshot.get(Sensor.SPEED);
        Double throttle = snapshot.get(Sensor.THROTTLE);
        Double coolant = snapshot.get(Sensor.COOLANT);
        Double load = snapshot.get(Sensor.LOAD);
        double lph = FuelEstimator.estimateLph(rpm, map, air,
                speed == null ? 0 : speed, throttle, coolant, load, config);
        return Math.max(0.0, Math.min(50.0, lph));
    }

    // --- Опрос в реальном времени ---

    public void startPolling(PollListener listener) {
        if (closed) {
            return;
        }
        stopPolling();
        int id = ++sessionId;
        pollListener = listener;
        polling = true;
        LinkStatus.expectData(true);
        try {
            if (Settings.demo(context)) {
                LinkStatus.demo("демо-режим");
                worker.execute(() -> demoLoop(id));
            } else {
                LinkStatus.connecting("запуск опроса");
                worker.execute(() -> pollInit(id));
            }
        } catch (RuntimeException e) {
            polling = false;
            pollListener = null;
            LinkStatus.error("не удалось запустить опрос: " + e.getMessage());
            AppLog.e("obd", "не удалось запустить опрос", e);
            if (listener != null) {
                listener.onError("соединение закрыто");
            }
        }
    }

    public void stopPolling() {
        polling = false;
        sessionId++;
        pollListener = null;
        LinkStatus.expectData(false);
        LinkStatus.paused("опрос остановлен");
    }

    public boolean isPolling() {
        return polling;
    }

    private boolean active(int id) {
        return polling && !closed && id == sessionId;
    }

    private void pollInit(int id) {
        if (!active(id)) {
            return;
        }
        try {
            if (!ensureProtocol(false)) {
                fail(id, "не удалось определить протокол: 0100 не ответил");
                return;
            }
            elm.setTimeout(POLL_TIMEOUT_MS);
            lastSnapshot = new Snapshot(System.currentTimeMillis());
            pollTick = 0;
            pollStep(id);
        } catch (IOException e) {
            fail(id, "ошибка связи: " + e.getMessage());
        } catch (RuntimeException e) {
            fail(id, "сбой подключения: " + e.getMessage());
        }
    }

    private void pollStep(int id) {
        if (!active(id)) {
            return;
        }
        PollListener listener = pollListener;
        if (listener == null) {
            return;
        }
        try {
            Snapshot snapshot = lastSnapshot.copy();
            snapshot.timeMs = System.currentTimeMillis();
            List<Sensor> due = PollScheduler.due(pollTick++);
            boolean gotValue = false;
            int failedReads = 0;
            for (Sensor sensor : due) {
                if (!active(id)) {
                    return;
                }
                Double value = readSensor(sensor);
                if (value != null) {
                    gotValue = true;
                    failedReads = 0;
                    snapshot.set(sensor, value);
                    lastSnapshot.set(sensor, value);
                    listener.onValue(sensor, value, System.currentTimeMillis());
                } else {
                    // Не оставляем старое значение: иначе экран замирает, а
                    // расчёт топлива по старому снимку создаёт вид живых данных.
                    snapshot.set(sensor, null);
                    lastSnapshot.set(sensor, null);
                    if (sensor.isQueryable()) {
                        failedReads++;
                        if (failedReads >= 3) {
                            fail(id, "блок не отвечает (NO DATA)");
                            return;
                        }
                    }
                }
            }
            Double fuel = computeFuel(snapshot);
            if (fuel != null) {
                gotValue = true;
                snapshot.set(Sensor.FUEL, fuel);
                lastSnapshot.set(Sensor.FUEL, fuel);
                listener.onValue(Sensor.FUEL, fuel, System.currentTimeMillis());
            } else {
                snapshot.set(Sensor.FUEL, null);
                lastSnapshot.set(Sensor.FUEL, null);
            }
            if (gotValue) {
                LinkStatus.touch();
            }
            snapshot.timeMs = System.currentTimeMillis();
            lastSnapshot.timeMs = snapshot.timeMs;
            listener.onCycle(snapshot);
            if (active(id)) {
                worker.execute(() -> pollStep(id));
            }
        } catch (IOException e) {
            fail(id, "ошибка связи: " + e.getMessage());
        } catch (RuntimeException e) {
            fail(id, "сбой опроса: " + e.getMessage());
        }
    }

    private void fail(int id, String message) {
        if (id != sessionId) {
            return;
        }
        PollListener listener = pollListener;
        polling = false;
        pollListener = null;
        LinkStatus.expectData(false);
        // Сессия оборвалась: закрываем сокет и сбрасываем готовность, чтобы
        // следующий экран подключился заново, а не читал из мёртвого сокета.
        protocolReady = false;
        warnedPids.clear();
        atrvWarned = false;
        elm.close();
        LinkStatus.error(message);
        AppLog.e("obd", message);
        if (listener != null) {
            listener.onError(message);
        }
    }

    private void demoLoop(int id) {
        long start = System.currentTimeMillis();
        EngineConfig config = Settings.engineConfig(context);
        while (active(id)) {
            long now = System.currentTimeMillis();
            double t = (now - start) / 1000.0;
            Snapshot snapshot = new Snapshot(now);
            double rpm = clamp(850 + 2400 * (0.5 + 0.5 * Math.sin(t / 9.0))
                    + 250 * Math.sin(t / 1.7), 700, 6000);
            double load = clamp(18 + 45 * (0.5 + 0.5 * Math.sin(t / 7.0 + 0.6))
                    + 8 * Math.sin(t * 1.3), 5, 100);
            double speed = Math.max(0, 50 + 55 * Math.sin(t / 11.0) - 10 * Math.cos(t / 5.0));
            double coolant = 72 + 18 * (1 - Math.exp(-t / 30.0)) + 1.5 * Math.sin(t / 3.0);
            double air = 8 + 3 * Math.sin(t / 17.0);
            double map = clamp(38 + 95 * (load / 100.0) + 6 * Math.sin(t * 0.9), 25, 250);
            double throttle = Math.min(95, load * 0.9 + 4);
            double voltage = 14.1 - 0.25 * Math.sin(t / 4.0);
            double fuel = FuelEstimator.estimateLph(rpm, map, air, speed, config);
            snapshot.set(Sensor.RPM, rpm);
            snapshot.set(Sensor.SPEED, speed);
            snapshot.set(Sensor.LOAD, load);
            snapshot.set(Sensor.COOLANT, coolant);
            snapshot.set(Sensor.INTAKE, air);
            snapshot.set(Sensor.MAP, map);
            snapshot.set(Sensor.THROTTLE, throttle);
            snapshot.set(Sensor.VOLTAGE, voltage);
            snapshot.set(Sensor.FUEL, fuel);
            PollListener listener = pollListener;
            if (listener != null && active(id)) {
                for (Sensor sensor : Sensor.values()) {
                    Double value = snapshot.get(sensor);
                    if (value != null) {
                        listener.onValue(sensor, value, now);
                    }
                }
                listener.onCycle(snapshot);
                LinkStatus.touch();
            }
            try {
                Thread.sleep(DEMO_PERIOD_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public void pause(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void log(String message) {
        sink.log(message);
    }

    public void close() {
        closed = true;
        polling = false;
        sessionId++;
        pollListener = null;
        // Сначала закрываем сокет: это разблокирует чтение в рабочем потоке,
        // потом останавливаем сам поток. Наоборот получалась гонка при выходе.
        elm.close();
        worker.shutdownNow();
        LinkStatus.offline("соединение закрыто");
        AppLog.i("obd", "close");
    }

    /** Для отладочной строки: "%.1f" без лишних зависимостей. */
    public static String fixed(double value) {
        return String.format(Locale.US, "%.1f", value);
    }
}
