package com.jagica.pioneerremote;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Pioneer protocol tables (2010-2015 receivers, VSX-1123). */
final class Codes {

    private Codes() {
    }

    /** Input codes asked to the receiver for their names (?RGBxx). */
    static final String[] INPUT_CODES = {
            "00", "01", "02", "03", "04", "05", "06", "10", "12", "13", "14", "15",
            "17", "19", "20", "21", "22", "23", "24", "25", "26", "27", "31", "33",
            "34", "35", "38", "40", "41", "44", "45", "46", "47", "48", "49", "53"};

    /** Display order of inputs (codes not listed go last, by code). */
    static final String[] INPUT_ORDER = {
            "25", "04", "06", "15", "19", "20", "21", "22", "23", "24", "34", "35",
            "05", "01", "02", "00", "10", "03", "12", "17", "13",
            "38", "44", "45", "53", "41", "33"};

    static int inputRank(String code) {
        for (int i = 0; i < INPUT_ORDER.length; i++) if (INPUT_ORDER[i].equals(code)) return i;
        return 100 + Integer.parseInt(code);
    }

    /** Used only if the receiver does not return input names. */
    static final Map<String, String> DEFAULT_INPUTS = new TreeMap<>();

    static {
        DEFAULT_INPUTS.put("25", "BD");
        DEFAULT_INPUTS.put("04", "DVD");
        DEFAULT_INPUTS.put("06", "SAT/CBL");
        DEFAULT_INPUTS.put("15", "DVR/BDR");
        DEFAULT_INPUTS.put("10", "VIDEO");
        DEFAULT_INPUTS.put("05", "TV");
        DEFAULT_INPUTS.put("01", "CD");
        DEFAULT_INPUTS.put("02", "TUNER");
        DEFAULT_INPUTS.put("17", "iPod/USB");
        DEFAULT_INPUTS.put("38", "NET RADIO");
        DEFAULT_INPUTS.put("44", "MEDIA SERVER");
        DEFAULT_INPUTS.put("33", "ADAPTER");
    }

    /** Listening modes, grouped as on the receiver. Code = 4 digits, command = code + "SR". */
    static final Map<String, String[][]> MODES = new LinkedHashMap<>();

    static {
        MODES.put("AUTO / DIRECT", new String[][]{
                {"0006", "Auto Surround"},
                {"0151", "ALC"},
                {"0007", "Direct"},
                {"0008", "Pure Direct"},
                {"0152", "Optimum Surround"},
                {"0153", "Retriever Air"},
        });
        MODES.put("STEREO", new String[][]{
                {"0009", "Stereo"},
                {"0112", "Extended Stereo"},
                {"0003", "Front Stage Focus"},
                {"0004", "Front Stage Wide"},
        });
        MODES.put("STANDARD (2ch source)", new String[][]{
                {"0012", "Pro Logic"},
                {"0013", "PLII Movie"},
                {"0014", "PLII Music"},
                {"0015", "PLII Game"},
                {"0018", "PLIIx Movie"},
                {"0019", "PLIIx Music"},
                {"0020", "PLIIx Game"},
                {"0031", "PLIIz Height"},
                {"0016", "Neo:6 Cinema"},
                {"0017", "Neo:6 Music"},
                {"0037", "Neo:X Cinema"},
                {"0038", "Neo:X Music"},
                {"0039", "Neo:X Game"},
                {"0032", "Wide Surr. Movie"},
                {"0033", "Wide Surr. Music"},
        });
        MODES.put("STANDARD (multi-ch source)", new String[][]{
                {"0021", "Multi-ch Source"},
                {"0022", "+ Dolby EX"},
                {"0023", "+ PLIIx Movie"},
                {"0024", "+ PLIIx Music"},
                {"0034", "+ PLIIz Height"},
                {"0035", "+ Wide Movie"},
                {"0036", "+ Wide Music"},
                {"0025", "DTS-ES Neo:6"},
                {"0026", "DTS-ES Matrix"},
                {"0027", "DTS-ES Discrete"},
                {"0030", "DTS-ES 8ch Discrete"},
        });
        MODES.put("ADVANCED SURROUND", new String[][]{
                {"0101", "Action"},
                {"0102", "Sci-Fi"},
                {"0103", "Drama"},
                {"0104", "Ent. Show"},
                {"0105", "Mono Film"},
                {"0106", "Expanded Theater"},
                {"0116", "TV Surround"},
                {"0117", "Sports"},
                {"0118", "Advanced Game"},
                {"0107", "Classical"},
                {"0110", "Rock/Pop"},
                {"0109", "Unplugged"},
                {"0113", "Phones Surround"},
        });
        MODES.put("ECO", new String[][]{
                {"0212", "Eco Mode 1"},
                {"0213", "Eco Mode 2"},
        });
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
