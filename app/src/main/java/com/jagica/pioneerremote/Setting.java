package com.jagica.pioneerremote;

import java.util.Locale;

/**
 * One receiver setting read with "?KEY" (answer "KEYnn") and set with "nnKEY".
 * Toggle settings use 0/1. Others step between min and max.
 */
final class Setting {

    interface Format {
        String text(int v);
    }

    final String key, label;
    final int min, max, width, step;
    final boolean toggle;
    final Format format;
    int value = -1;

    private Setting(String key, String label, boolean toggle, int min, int max, int width, int step, Format f) {
        this.key = key;
        this.label = label;
        this.toggle = toggle;
        this.min = min;
        this.max = max;
        this.width = width;
        this.step = step;
        this.format = f;
    }

    static Setting toggle(String key, String label) {
        return new Setting(key, label, true, 0, 1, 1, 1, v -> v == 1 ? "ON" : "OFF");
    }

    static Setting stepper(String key, String label, int min, int max, int width, int step, Format f) {
        return new Setting(key, label, false, min, max, width, step, f);
    }

    static Setting names(String key, String label, int width, String... names) {
        return new Setting(key, label, false, 0, names.length - 1, width, 1,
                v -> v >= 0 && v < names.length ? names[v] : String.valueOf(v));
    }

    String query() {
        return "?" + key;
    }

    /** Command for value v. */
    String set(int v) {
        return String.format(Locale.US, "%0" + width + "d", v) + key;
    }

    /** Next value up (+1) or down (-1), clamped; toggles flip. */
    int next(int dir) {
        if (toggle) return value == 1 ? 0 : 1;
        int cur = value < min || value > max ? min : value;
        int v = cur + dir * step;
        return Math.max(min, Math.min(max, v));
    }

    String text() {
        return value < 0 ? "--" : format.text(value);
    }

    /** Parse "KEYnn"; returns true if the line belongs to this setting. */
    boolean parse(String line) {
        if (!line.startsWith(key) || line.length() <= key.length()) return false;
        String rest = line.substring(key.length());
        for (int i = 0; i < rest.length(); i++) if (!Character.isDigit(rest.charAt(i))) return false;
        value = Integer.parseInt(rest);
        return true;
    }
}
