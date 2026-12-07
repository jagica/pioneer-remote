package com.jagica.pioneerremote;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Pioneer protocol tables (2010-2015 receivers, VSX-1123). */
final class Codes {

    private Codes() {
    }

    /** Inputs that really exist on the VSX-1123 (from the INPUT + cycle), in display order. */
    static final String[] INPUT_ORDER = {
            "25", "04", "06", "15", "22", "23", "24", "34",
            "05", "01", "02", "17", "33", "38", "44", "45"};

    /** Input codes asked to the receiver for their names (?RGBxx). */
    static final String[] INPUT_CODES = INPUT_ORDER;

    static boolean isInput(String code) {
        for (String c : INPUT_ORDER) if (c.equals(code)) return true;
        return false;
    }

    static int inputRank(String code) {
        for (int i = 0; i < INPUT_ORDER.length; i++) if (INPUT_ORDER[i].equals(code)) return i;
        return 100 + Integer.parseInt(code);
    }

    /** Names as reported by the receiver; replaced by its own names after connecting. */
    static final Map<String, String> DEFAULT_INPUTS = new TreeMap<>();

    static {
        String[][] names = {
                {"25", "BD"}, {"04", "DVD"}, {"06", "SAT/CBL"}, {"15", "DVR/BDR"},
                {"22", "HDMI 4"}, {"23", "HDMI 5/MHL"}, {"24", "HDMI 6"}, {"34", "HDMI 7"},
                {"05", "TV"}, {"01", "CD"}, {"02", "TUNER"}, {"17", "iPod/USB"},
                {"33", "ADAPTER PORT"}, {"38", "INTERNET RADIO"}, {"44", "MEDIA SERVER"},
                {"45", "FAVORITES"}};
        for (String[] n : names) DEFAULT_INPUTS.put(n[0], n[1]);
    }

    /** Listening modes the VSX-1123 offers. Code = 4 digits, command = code + "SR". */
    static final Map<String, String[][]> MODES = new LinkedHashMap<>();

    static {
        MODES.put("AUTO / DIRECT", new String[][]{
                {"0006", "Auto Surround"},
                {"0151", "ALC"},
                {"0007", "Direct"},
                {"0008", "Pure Direct"},
        });
        MODES.put("STEREO", new String[][]{
                {"0009", "Stereo"},
                {"0112", "Extended Stereo"},
                {"0003", "F.S. Surround"},
        });
        MODES.put("STANDARD", new String[][]{
                {"0012", "Pro Logic"},
                {"0013", "PLII Movie"},
                {"0014", "PLII Music"},
                {"0015", "PLII Game"},
                {"0037", "Neo:X Cinema"},
                {"0038", "Neo:X Music"},
                {"0039", "Neo:X Game"},
                {"0021", "Straight Decode"},
        });
        MODES.put("ADVANCED SURROUND", new String[][]{
                {"0101", "Action"},
                {"0103", "Drama"},
                {"0118", "Advanced Game"},
                {"0117", "Sports"},
                {"0107", "Classical"},
                {"0110", "Rock/Pop"},
        });
        MODES.put("ECO", new String[][]{
                {"0212", "Eco Mode 1"},
                {"0213", "Eco Mode 2"},
        });
    }

    /** Modes where the VSX-1123 accepts tone/bass/treble (tested 7 Dec 2026). Others answer E02. */
    private static final String[] TONE_MODES = {"0006", "0151", "0009", "0212", "0213"};

    static boolean toneAllowed(String mode) {
        if (mode == null) return true;
        for (String m : TONE_MODES) if (m.equals(mode)) return true;
        return false;
    }

    /** Name of a listening mode code, or null. */
    static String modeName(String code) {
        for (String[][] group : MODES.values()) {
            for (String[] m : group) {
                if (m[0].equals(code)) return m[1];
            }
        }
        return null;
    }

    /** Main zone volume 0-185 to text. 161 = 0 dB, step 0.5 dB. */
    static String mainDb(int v) {
        if (v <= 0) return "---";
        return String.format(java.util.Locale.US, "%.1f", (v - 161) / 2.0);
    }

    /** Zone 2 volume 0-81 to text. 81 = 0 dB, step 1 dB. */
    static String zone2Db(int v) {
        if (v <= 0) return "---";
        return String.valueOf(v - 81);
    }
}
