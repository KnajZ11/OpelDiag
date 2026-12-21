package com.opeldiag;

/**
 * Единое состояние связи с адаптером для всех экранов.
 *
 * Раньше каждый экран писал «подключение…» и было непонятно, идёт оно или
 * давно упало. Теперь состояние одно на приложение: жёлтое — идёт подключение,
 * зелёное — связь есть и данные приходят, красное — связи нет или ошибка.
 */
public final class LinkStatus {

    public enum State {
        WAITING,
        OFFLINE,
        CONNECTING,
        CONNECTED,
        PAUSED,
        ERROR,
        DEMO
    }

    /** Если данных нет дольше этого времени, зелёный статус становится красным. */
    public static final long STALE_MS = 15000L;

    public static final class Snapshot {
        public final State state;
        public final String detail;
        public final long since;
        public final long lastDataMs;
        public final boolean stale;
        public final long now;

        Snapshot(State state, String detail, long since, long lastDataMs,
                 boolean stale, long now) {
            this.state = state;
            this.detail = detail;
            this.since = since;
            this.lastDataMs = lastDataMs;
            this.stale = stale;
            this.now = now;
        }

        public String label() {
            if (stale) {
                return "Нет данных";
            }
            switch (state) {
                case WAITING:
                    return "Жду подключения";
                case CONNECTING:
                    return "Подключение";
                case CONNECTED:
                    return "Подключено";
                case PAUSED:
                    return "Пауза";
                case DEMO:
                    return "Демо";
                case ERROR:
                    return "Ошибка";
                case OFFLINE:
                default:
                    return "Нет связи";
            }
        }

        public int color() {
            if (stale) {
                return Ui.DANGER;
            }
            switch (state) {
                case WAITING:
                    return Ui.MUTED;
                case CONNECTING:
                case PAUSED:
                case DEMO:
                    return Ui.WARN;
                case CONNECTED:
                    return Ui.GOOD;
                case ERROR:
                case OFFLINE:
                default:
                    return Ui.DANGER;
            }
        }

        public int softColor() {
            if (stale) {
                return Ui.DANGER_SOFT;
            }
            switch (state) {
                case WAITING:
                    return Ui.SURFACE_HIGH;
                case CONNECTING:
                case PAUSED:
                case DEMO:
                    return Ui.WARN_SOFT;
                case CONNECTED:
                    return Ui.GOOD_SOFT;
                case ERROR:
                case OFFLINE:
                default:
                    return Ui.DANGER_SOFT;
            }
        }

        /** Подробность для экрана «Диагностика»: причина и сколько висит состояние. */
        public String fullDetail() {
            StringBuilder text = new StringBuilder();
            if (detail != null && !detail.isEmpty()) {
                text.append(detail);
            }
            if (stale && lastDataMs > 0) {
                long seconds = Math.max(0, (now - lastDataMs) / 1000L);
                if (text.length() > 0) {
                    text.append(" · ");
                }
                text.append("данных нет ").append(seconds).append(" с");
            }
            if (text.length() == 0) {
                text.append("адаптер не подключён");
            }
            return text.toString();
        }
    }

    private static volatile State state = State.WAITING;
    private static volatile String detail = "нажми «Подключение»";
    private static volatile long since = System.currentTimeMillis();
    private static volatile long lastDataMs = 0L;
    /**
     * Идёт опрос датчиков. Только тогда отсутствие свежих значений делает
     * состояние «устаревшим»: на главной экран после пробы связь есть, но
     * поток данных не запрашивается, и зелёный статус не должен краснеть.
     */
    private static volatile boolean dataExpected = false;

    private LinkStatus() {
    }

    public static void waiting(String detail) {
        set(State.WAITING, detail);
    }

    public static void connecting(String detail) {
        set(State.CONNECTING, detail);
    }

    public static void connected(String detail) {
        set(State.CONNECTED, detail);
    }

    public static void paused(String detail) {
        set(State.PAUSED, detail);
    }

    public static void error(String detail) {
        set(State.ERROR, detail);
    }

    public static void offline(String detail) {
        set(State.OFFLINE, detail);
    }

    public static void demo(String detail) {
        set(State.DEMO, detail);
    }

    /** Отметить, что пришло живое значение: зелёный статус остаётся зелёным. */
    public static void touch() {
        lastDataMs = System.currentTimeMillis();
    }

    /** Начать/перестать ждать поток данных: без опроса зелёный статус не стареет. */
    public static void expectData(boolean expected) {
        dataExpected = expected;
        if (expected && state == State.CONNECTED && lastDataMs == 0L) {
            lastDataMs = System.currentTimeMillis();
        }
    }

    private static synchronized void set(State newState, String newDetail) {
        State previous = state;
        state = newState;
        detail = newDetail == null ? "" : newDetail;
        since = System.currentTimeMillis();
        if (newState != State.CONNECTED) {
            lastDataMs = 0L;
        } else if (previous != State.CONNECTED && lastDataMs == 0L) {
            // Стартуем отсчёт «данные идут»: если за STALE_MS ни одного
            // значения не пришло, индикатор сам станет красным.
            lastDataMs = System.currentTimeMillis();
        }
    }

    public static Snapshot get() {
        State current = state;
        String currentDetail = detail;
        long currentSince = since;
        long currentLast = lastDataMs;
        long now = System.currentTimeMillis();
        boolean stale = current == State.CONNECTED
                && dataExpected
                && currentLast > 0
                && now - currentLast > STALE_MS;
        return new Snapshot(current, currentDetail, currentSince, currentLast, stale, now);
    }
}
