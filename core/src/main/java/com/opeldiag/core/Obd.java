package com.opeldiag.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Разбор стандартных ответов OBD-II.
 * Ответ ELM может начинаться с мусора ("SEARCHING..."), поэтому ищем
 * маркер службы и читаем байты после него.
 */
public final class Obd {

    private Obd() {
    }

    /** Байты ответа после маркера службы, включая эхо идентификатора. */
    public static List<Integer> payload(String response, int service) {
        if (response == null || response.isEmpty()) {
            return new ArrayList<>();
        }
        String marker = String.format("%02X", service);
        int index = response.lastIndexOf(marker + " ");
        if (index < 0) {
            return new ArrayList<>();
        }
        String tail = response.substring(index + 3).trim();
        List<Integer> values = new ArrayList<>();
        for (String token : tail.split("\\s+")) {
            if (token.length() != 2) {
                break;
            }
            try {
                values.add(Integer.parseInt(token, 16));
            } catch (NumberFormatException e) {
                break;
            }
        }
        return values;
    }

    public static String name(int pid) {
        switch (pid) {
            case 0x01: return "статус лампы";
            case 0x04: return "нагрузка двигателя";
            case 0x05: return "температура ОЖ";
            case 0x0B: return "давление во впуске";
            case 0x0C: return "обороты";
            case 0x0D: return "скорость";
            case 0x0F: return "температура воздуха";
            case 0x10: return "расход воздуха";
            case 0x11: return "дроссель";
            case 0x1F: return "время с запуска";
            case 0x21: return "пробег с горящей лампой MIL";
            case 0x2F: return "уровень топлива";
            case 0x31: return "пробег с момента сброса кодов";
            case 0x33: return "барометр";
            case 0x42: return "напряжение";
            case 0x5C: return "температура масла";
            default: return "PID " + String.format("%02X", pid);
        }
    }

    /** Значение с единицей или null, если байтов не хватает. */
    public static String describe(int pid, List<Integer> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        switch (pid) {
            case 0x01: {
                int flags = data.get(0);
                int mil = (flags & 0x80) != 0 ? 1 : 0;
                int count = flags & 0x7F;
                return "лампа " + (mil == 1 ? "включена" : "выключена") + ", кодов: " + count;
            }
            case 0x04:
            case 0x11:
            case 0x2F:
                return percent(data.get(0)) + " %";
            case 0x05:
            case 0x0F:
            case 0x5C:
                return (data.get(0) - 40) + " °C";
            case 0x0B:
            case 0x33:
                return data.get(0) + " кПа";
            case 0x0C:
                return need(data, 2) ? round((data.get(0) * 256 + data.get(1)) / 4.0) + " об/мин" : null;
            case 0x0D:
                return data.get(0) + " км/ч";
            case 0x10:
                return need(data, 2) ? round((data.get(0) * 256 + data.get(1)) / 100.0) + " г/с" : null;
            case 0x1F:
                return need(data, 2) ? (data.get(0) * 256 + data.get(1)) + " с" : null;
            case 0x21:
            case 0x31:
                return need(data, 2) ? (data.get(0) * 256 + data.get(1)) + " км" : null;
            case 0x42:
                return need(data, 2) ? round((data.get(0) * 256 + data.get(1)) / 1000.0) + " В" : null;
            default:
                return null;
        }
    }

    /** Готовность мониторов из PID 01 (данные после 41 01: байты A, B, C, D). */
    public static String readiness(List<Integer> data) {
        if (data == null || data.size() < 4) {
            return null;
        }
        int a = data.get(0);
        int b = data.get(1);
        int c = data.get(2);
        int d = data.get(3);
        StringBuilder text = new StringBuilder();
        text.append("лампа MIL: ").append((a & 0x80) != 0 ? "включена" : "выключена")
                .append(", кодов в памяти: ").append(a & 0x7F).append('\n');
        String[] continuous = {"пропуски зажигания", "топливная система", "компоненты"};
        for (int i = 0; i < continuous.length; i++) {
            if ((b & (1 << i)) != 0) {
                text.append("  ").append(continuous[i]).append(": поддерживается")
                        .append((b & (1 << (i + 4))) != 0 ? ", не завершён" : ", завершён")
                        .append('\n');
            }
        }
        String[] nonContinuous = {"катализатор", "подогрев катализатора", "EVAP",
                "подача воздуха", "кондиционер", "датчик O2", "подогрев O2", "EGR"};
        boolean any = false;
        for (int i = 0; i < nonContinuous.length; i++) {
            if ((c & (1 << i)) != 0) {
                any = true;
                text.append("  ").append(nonContinuous[i]).append(": поддерживается")
                        .append((d & (1 << i)) != 0 ? ", не завершён" : ", завершён")
                        .append('\n');
            }
        }
        if (!any) {
            text.append("  непостоянные мониторы: нет данных\n");
        }
        text.append("  сырые байты B/C/D: ")
                .append(String.format("%02X %02X %02X", b, c, d));
        return text.toString();
    }

    /** Коды из ответа службы 43: пары байтов, по две на код. */
    public static List<String> dtcs(List<Integer> data) {
        List<String> codes = new ArrayList<>();
        if (data == null) {
            return codes;
        }
        for (int i = 0; i + 1 < data.size(); i += 2) {
            int first = data.get(i);
            int second = data.get(i + 1);
            if (first == 0 && second == 0) {
                continue;
            }
            codes.add(formatDtc(first, second));
        }
        return codes;
    }

    private static String formatDtc(int first, int second) {
        char[] letters = {'P', 'C', 'B', 'U'};
        char letter = letters[(first >> 6) & 0x03];
        int digit = (first >> 4) & 0x03;
        return String.format(java.util.Locale.US, "%c%d%X%02X", letter, digit, first & 0x0F, second);
    }

    /** Код ошибки KWP2000 (сервис 18) с байтом статуса. */
    public static final class DtcRecord {
        public final String code;
        public final int status;

        public DtcRecord(String code, int status) {
            this.code = code;
            this.status = status;
        }
    }

    /**
     * Разбор ответа KWP2000 58 на запрос 18 (ReadDTCByStatus).
     * Кадр: 58 <count> <DTC hi> <DTC lo> <status> ...; с ATH1 ELM отдаёт
     * заголовок и контрольную сумму, поэтому берём данные из KWP-кадров.
     */
    public static List<DtcRecord> kwpDtcs(String response) {
        List<DtcRecord> result = new ArrayList<>();
        for (List<Integer> frame : kwpFrames(response)) {
            if (frame.size() < 2 || frame.get(0) != 0x58) {
                continue;
            }
            int count = frame.get(1) & 0xFF;
            int available = (frame.size() - 2) / 3;
            int limit = Math.min(count > 0 ? count : available, available);
            for (int i = 0; i < limit; i++) {
                int base = 2 + i * 3;
                int first = frame.get(base) & 0xFF;
                int second = frame.get(base + 1) & 0xFF;
                int status = frame.get(base + 2) & 0xFF;
                if (first == 0 && second == 0) {
                    continue;
                }
                result.add(new DtcRecord(formatDtc(first, second), status));
            }
        }
        return result;
    }

    /** Есть ли в ответе положительный ответ указанного сервиса KWP (например 58 или 54). */
    public static boolean kwpHasService(String response, int service) {
        for (List<Integer> frame : kwpFrames(response)) {
            if (!frame.isEmpty() && frame.get(0) == (service & 0xFF)) {
                return true;
            }
        }
        return false;
    }

    /** Код отрицательного ответа KWP (7F <sid> <NRC>), иначе -1. */
    public static int kwpNegativeCode(String response) {
        for (List<Integer> frame : kwpFrames(response)) {
            if (frame.size() >= 3 && frame.get(0) == 0x7F) {
                return frame.get(2) & 0xFF;
            }
        }
        return -1;
    }

    /** Полезные данные KWP-кадров из ответа ELM327 с ATH1 (без заголовка и контрольной суммы). */
    public static List<List<Integer>> kwpFrames(String response) {
        List<List<Integer>> frames = new ArrayList<>();
        if (response == null || response.isEmpty()) {
            return frames;
        }
        for (String line : response.split("\\r?\\n")) {
            List<Integer> bytes = new ArrayList<>();
            for (String token : line.trim().split("\\s+")) {
                if (token.matches("[0-9A-Fa-f]{2}")) {
                    bytes.add(Integer.parseInt(token, 16));
                }
            }
            if (bytes.size() < 4) {
                continue;
            }
            int fmt = bytes.get(0);
            boolean addressed = (fmt & 0x80) != 0;
            int length = fmt & 0x3F;
            int index = addressed ? 3 : 1;
            if (length == 0) {
                if (index >= bytes.size()) {
                    continue;
                }
                length = bytes.get(index) & 0xFF;
                index++;
            }
            int end = Math.min(bytes.size() - 1, index + length);
            if (end > index) {
                frames.add(new ArrayList<>(bytes.subList(index, end)));
            }
        }
        return frames;
    }

    /** Какие PID поддерживает блок: битовая карта из ответа 41 00 и 41 20. */
    public static List<Integer> supported(List<Integer> bitmap, int base) {
        List<Integer> pids = new ArrayList<>();
        for (int i = 0; i < bitmap.size(); i++) {
            int value = bitmap.get(i);
            for (int bit = 0; bit < 8; bit++) {
                if ((value & (1 << (7 - bit))) != 0) {
                    pids.add(base + i * 8 + bit + 1);
                }
            }
        }
        return pids;
    }

    private static boolean need(List<Integer> data, int count) {
        return data.size() >= count;
    }

    /** Ответ не получен: ELM пишет одну из этих строк вместо данных. */
    public static boolean isNoData(String response) {
        if (response == null || response.isEmpty()) {
            return true;
        }
        return response.contains("NO DATA")
                || response.contains("UNABLE")
                || response.contains("ERROR")
                || response.contains("STOPPED");
    }

    /** Команда, которой ELM опрашивает PID: "01" + hex. */
    public static String pidCommand(int pid) {
        return String.format(java.util.Locale.US, "01%02X", pid);
    }

    /** Число без единиц — для CSV. null, если данных не хватает. */
    public static Double numeric(int pid, List<Integer> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        switch (pid) {
            case 0x01:
                return (double) (data.get(0) & 0x7F);
            case 0x04:
            case 0x11:
            case 0x2F:
                return data.get(0) * 100.0 / 255.0;
            case 0x05:
            case 0x0F:
            case 0x5C:
                return data.get(0) - 40.0;
            case 0x0B:
            case 0x33:
                return (double) data.get(0);
            case 0x0D:
                return (double) data.get(0);
            case 0x0C:
                return need(data, 2) ? (data.get(0) * 256 + data.get(1)) / 4.0 : null;
            case 0x10:
                return need(data, 2) ? (data.get(0) * 256 + data.get(1)) / 100.0 : null;
            case 0x21:
            case 0x31:
                return need(data, 2) ? (double) (data.get(0) * 256 + data.get(1)) : null;
            case 0x42:
                return need(data, 2) ? (data.get(0) * 256 + data.get(1)) / 1000.0 : null;
            default:
                return null;
        }
    }

    /**
     * VIN из ответа 09 02. Ответ многокадровый; служебные байты и повторы
     * маркера 49 02 отбрасываются, берутся только допустимые символы VIN.
     */
    public static String vin(String response) {
        List<Integer> bytes = allBytes(response);
        StringBuilder chars = new StringBuilder();
        for (int i = 0; i + 1 < bytes.size(); i++) {
            if (bytes.get(i) == 0x49 && bytes.get(i + 1) == 0x02) {
                i += 2;
                while (i < bytes.size()) {
                    if (bytes.get(i) == 0x49 && i + 1 < bytes.size()
                            && bytes.get(i + 1) == 0x02) {
                        i--;
                        break;
                    }
                    appendVinChar(chars, bytes.get(i));
                    i++;
                }
            }
        }
        return firstVin(chars);
    }

    /**
     * VIN из ответа Opel KWP2000 на запрос 1A 90 (маркер 5A 90).
     * Формат ответа на этой машине ещё не проверен: блок KWP2000 пока не отвечает.
     */
    public static String vinFromKwp(String response) {
        if (response == null || response.isEmpty()) {
            return "";
        }
        List<Integer> bytes = allBytes(response);
        StringBuilder chars = new StringBuilder();
        boolean afterMarker = false;
        for (int i = 0; i < bytes.size(); i++) {
            int value = bytes.get(i);
            if (!afterMarker) {
                if (value == 0x5A && i + 1 < bytes.size() && bytes.get(i + 1) == 0x90) {
                    afterMarker = true;
                    i++;
                }
            } else {
                appendVinChar(chars, value);
            }
        }
        return firstVin(chars);
    }

    /** VIN: ровно 17 символов, латиница и цифры, без I, O, Q. */
    public static boolean isValidVin(String vin) {
        if (vin == null || vin.length() != 17) {
            return false;
        }
        for (int i = 0; i < 17; i++) {
            if (!isVinChar(vin.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isVinChar(int value) {
        if (value >= '0' && value <= '9') {
            return true;
        }
        return value >= 'A' && value <= 'Z' && value != 'I' && value != 'O' && value != 'Q';
    }

    private static void appendVinChar(StringBuilder out, int value) {
        if (isVinChar(value)) {
            out.append((char) value);
        }
    }

    private static String firstVin(CharSequence chars) {
        for (int i = 0; i + 17 <= chars.length(); i++) {
            String candidate = chars.subSequence(i, i + 17).toString();
            if (isValidVin(candidate)) {
                return candidate;
            }
        }
        return "";
    }

    private static List<Integer> allBytes(String response) {
        List<Integer> bytes = new ArrayList<>();
        if (response == null) {
            return bytes;
        }
        for (String token : response.split("[^0-9A-F]+")) {
            if (token.length() == 2) {
                bytes.add(Integer.parseInt(token, 16));
            }
        }
        return bytes;
    }

    private static int percent(int value) {
        return Math.round(value * 100f / 255f);
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
