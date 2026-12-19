package com.opeldiag.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Расшифровки DTC.
 *
 * Русские короткие описания — свои, для 74 частых кодов. Для остальных
 * стандартных кодов (P0/P2/P3/B0/C0/U0/U3) берётся английский заголовок из
 * OBDex (данные CC0-1.0, https://github.com/foerbsnavi/obdex): 9 533 кода в
 * ресурсе dtc_en.txt.gz. Коды производителя P1xxx без описания помечаются.
 */
public final class DtcDatabase {

    private static final String RESOURCE = "/com/opeldiag/core/dtc_en.txt.gz";

    private static volatile Map<String, String> english;

    private DtcDatabase() {
    }

    public static String describe(String code) {
        String c = normalize(code);
        if (c.isEmpty()) {
            return "";
        }
        String russian = describeRussian(c);
        if (!russian.isEmpty()) {
            return russian;
        }
        String title = englishTitles().get(c);
        return title == null ? "" : title;
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.US);
    }

    private static Map<String, String> englishTitles() {
        Map<String, String> loaded = english;
        if (loaded != null) {
            return loaded;
        }
        synchronized (DtcDatabase.class) {
            if (english == null) {
                english = loadEnglishTitles();
            }
            return english;
        }
    }

    private static Map<String, String> loadEnglishTitles() {
        Map<String, String> map = new HashMap<>(12000);
        try (InputStream raw = DtcDatabase.class.getResourceAsStream(RESOURCE)) {
            if (raw == null) {
                android.util.Log.w("DtcDatabase", "ресурс " + RESOURCE + " не найден");
                return map;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(raw), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab > 0) {
                        map.put(line.substring(0, tab), line.substring(tab + 1));
                    }
                }
            }
        } catch (IOException e) {
            android.util.Log.w("DtcDatabase", "не удалось прочитать " + RESOURCE + ": " + e.getMessage());
        }
        return map;
    }

    private static String describeRussian(String c) {
        switch (c) {
            case "P0100": return "расходомер воздуха (MAF), цепь";
            case "P0101": return "расходомер воздуха, диапазон";
            case "P0102": return "расходомер воздуха, низкий уровень сигнала";
            case "P0103": return "расходомер воздуха, высокий уровень сигнала";
            case "P0110": return "датчик температуры воздуха на впуске, цепь";
            case "P0115": return "датчик температуры ОЖ, цепь";
            case "P0116": return "датчик температуры ОЖ, диапазон";
            case "P0117": return "датчик температуры ОЖ, низкий уровень";
            case "P0118": return "датчик температуры ОЖ, высокий уровень";
            case "P0120": return "датчик положения дросселя, цепь";
            case "P0121": return "датчик положения дросселя, диапазон";
            case "P0122": return "датчик положения дросселя, низкий уровень";
            case "P0123": return "датчик положения дросселя, высокий уровень";
            case "P0130": return "датчик кислорода (банк 1, датчик 1), цепь";
            case "P0131": return "датчик кислорода (банк 1, датчик 1), низкое напряжение";
            case "P0132": return "датчик кислорода (банк 1, датчик 1), высокое напряжение";
            case "P0133": return "датчик кислорода (банк 1, датчик 1), медленный отклик";
            case "P0134": return "датчик кислорода (банк 1, датчик 1), нет активности";
            case "P0135": return "подогрев датчика кислорода (банк 1, датчик 1), цепь";
            case "P0136": return "датчик кислорода (банк 1, датчик 2), цепь";
            case "P0137": return "датчик кислорода (банк 1, датчик 2), низкое напряжение";
            case "P0138": return "датчик кислорода (банк 1, датчик 2), высокое напряжение";
            case "P0140": return "датчик кислорода (банк 1, датчик 2), нет активности";
            case "P0141": return "подогрев датчика кислорода (банк 1, датчик 2), цепь";
            case "P0171": return "бедная смесь (банк 1)";
            case "P0172": return "богатая смесь (банк 1)";
            case "P0180": return "датчик температуры топлива, цепь";
            case "P0183": return "датчик температуры топлива, высокий уровень";
            case "P0190": return "датчик давления топлива в рампе, цепь";
            case "P0191": return "датчик давления топлива, диапазон";
            case "P0200": return "цепь форсунки";
            case "P0216": return "опережение впрыска, неисправность";
            case "P0230": return "цепь первичной обмотки насоса";
            case "P0234": return "давление наддува выше допустимого";
            case "P0235": return "датчик давления наддува, цепь";
            case "P0243": return "клапан управления наддувом";
            case "P0299": return "давление наддува ниже допустимого";
            case "P0300": return "случайные пропуски зажигания";
            case "P0301": return "пропуски зажигания, цилиндр 1";
            case "P0302": return "пропуски зажигания, цилиндр 2";
            case "P0303": return "пропуски зажигания, цилиндр 3";
            case "P0304": return "пропуски зажигания, цилиндр 4";
            case "P0320": return "дистрибьютор/датчик частоты вращения, цепь";
            case "P0335": return "датчик положения коленвала, цепь";
            case "P0340": return "датчик положения распредвала, цепь";
            case "P0380": return "свечи накала, цепь";
            case "P0400": return "рециркуляция ОГ (EGR), поток";
            case "P0401": return "EGR, недостаточный поток";
            case "P0402": return "EGR, избыточный поток";
            case "P0403": return "клапан EGR, цепь";
            case "P0405": return "датчик положения EGR, низкий уровень";
            case "P0420": return "эффективность катализатора ниже порога (банк 1)";
            case "P0440": return "система улавливания паров топлива (EVAP)";
            case "P0443": return "клапан продувки адсорбера, цепь";
            case "P0500": return "датчик скорости автомобиля, цепь";
            case "P0505": return "система холостого хода";
            case "P0560": return "напряжение бортовой сети, неисправность";
            case "P0562": return "низкое напряжение бортовой сети";
            case "P0563": return "высокое напряжение бортовой сети";
            case "P0600": return "последовательная связь с ЭБУ";
            case "P0605": return "ошибка внутренней памяти ЭБУ";
            case "P0700": return "неисправность системы управления АКПП";
            case "P1100": return "расходомер воздуха, неисправность";
            case "P1135": return "датчик O2 (банк 1), подогрев";
            case "P1180": return "давление топлива в рампе, неисправность";
            case "P1335": return "датчик коленвала, неисправность";
            case "P1404": return "EGR, заклинивание";
            case "P1610": return "иммобилайзер, неисправность";
            case "P1611": return "иммобилайзер, неверный код";
            case "P1614": return "иммобилайзер, помеха в линии";
            case "P1630": return "внутренняя ошибка ЭБУ";
            case "P1635": return "ЭБУ, питание 5 В";
            case "P1640": return "выходной каскад ЭБУ";
            case "P1650": return "сигнал запроса лампы Check Engine";
            default: return "";
        }
    }

    /** Коды производителя (P1xxx) без описания помечаются честно. */
    public static String withDescription(String code) {
        String text = describe(code);
        if (!text.isEmpty()) {
            return code + " — " + text;
        }
        String c = normalize(code);
        if (c.length() >= 2 && c.charAt(0) == 'P' && c.charAt(1) == '1') {
            return code + " — код производителя, расшифровки в базе нет";
        }
        return code + " — расшифровки в базе нет";
    }
}
