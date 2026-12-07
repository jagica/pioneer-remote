package com.jagica.pioneerremote;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Remote control for Pioneer network AV receivers (VSX-1123 and similar).
 * Pages: Home, Input, Mode, Sound, Tuner, Setup. Zone switch: Main / Zone 2.
 */
public class MainActivity extends Activity implements Receiver.Listener {

    private static final String[] TABS = {"HOME", "INPUT", "MODE", "SOUND", "TUNER", "SETUP"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Ui u;
    private Receiver rx;
    private SharedPreferences prefs;

    // ---- receiver state (index 0 = main zone, 1 = zone 2)
    private int zone = 0; // 0 main, 1 zone 2, 2 HDZone
    private final boolean[] power = new boolean[3];
    private final int[] vol = new int[3];
    private final boolean[] mute = new boolean[3];
    private final String[] input = new String[3];
    private int speakers = -1, hdmiOut = -1;
    private String mode = null;
    private int bass = 6, treble = 6;
    private boolean toneOn = false, phaseOn = false;
    private int mcacc = 0;
    private String display = "", tunerFreq = "--", tunerPreset = "";
    private final Map<String, String> inputNames = new TreeMap<>(Comparator.comparingInt(Codes::inputRank));

    private final List<Setting> settings = Arrays.asList(
            Setting.toggle("ATA", "Sound Retriever"),
            Setting.toggle("ATC", "EQ (MCACC)"),
            Setting.toggle("ATD", "Standing Wave"),
            Setting.names("ATH", "Dialog Enhancement", 1, "OFF", "FLAT", "+1", "+2", "+3", "+4"),
            Setting.names("ATL", "Dynamic Range", 1, "OFF", "AUTO", "MID", "MAX"),
            Setting.toggle("ATI", "Hi-Bit"),
            Setting.toggle("ATG", "Digital Noise Red."),
            Setting.names("ATM", "LFE Attenuation", 2, "0 dB", "-5 dB", "-10 dB", "-15 dB", "-20 dB", "OFF"),
            Setting.stepper("ATE", "Phase Ctrl Plus", 0, 16, 2, 1, v -> v == 97 ? "AUTO" : v + " ms"),
            Setting.toggle("ATO", "Auto Delay"),
            Setting.stepper("ATF", "Sound Delay", 0, 800, 3, 5, v -> String.valueOf(v)),
            Setting.stepper("ATP", "Center Width", 0, 7, 2, 1, v -> String.valueOf(v)),
            Setting.toggle("ATQ", "Panorama"),
            Setting.stepper("ATR", "Dimension", 47, 53, 2, 1, v -> (v > 50 ? "+" : "") + (v - 50)),
            Setting.stepper("ATS", "Center Image", 0, 10, 2, 1, v -> String.format(Locale.US, "%.1f", v / 10.0)),
            Setting.stepper("ATT", "Effect", 1, 9, 2, 1, v -> (v * 10) + " %"));
    /** Index of the first Pro Logic / Neo:6 setting (shown under its own header). */
    private static final int PL_FIRST = 11;
    private final Map<String, TextView> settingViews = new HashMap<>();

    // ---- views
    private final View[] pages = new View[TABS.length];
    private final TextView[] tabViews = new TextView[TABS.length];
    private int page = 0;
    private TextView zoneMain, zone2, zoneHd, powerBtn, statusDot, statusText;
    private final TextView[] speakerBtns = new TextView[4];
    private final TextView[] hdmiBtns = new TextView[3];
    private LinearLayout volumeRow, bassRow, trebleRow;
    private TextView toneNote;
    private TextView frontDisplay, homeInfo, muteBtn, inputTitle, modeNote, tunerDisplay, tunerPresetView;
    private TextView toneBtn, bassVal, trebleVal, phaseBtn;
    private LinearLayout prevNextRow;
    private VolumeDial dial;
    private GridLayout inputGrid;
    private EditText ipField;
    private final Map<String, TextView> inputButtons = new HashMap<>();
    private final Map<String, TextView> modeButtons = new HashMap<>();
    private final TextView[] mcaccButtons = new TextView[6];
    private boolean rebuildPending = false;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (rx.isConnected()) {
                if (page == 0 && zone == 0) rx.send("?FL");
                if (page == 4) rx.send("?FR", "?PR");
            }
            ui.postDelayed(this, 2500);
        }
    };

    // ================================================================= build UI

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        u = new Ui(this);
        rx = new Receiver(this);
        prefs = getSharedPreferences("cfg", MODE_PRIVATE);

        final LinearLayout root = u.column();
        root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            v.setPadding(0, ins.getSystemWindowInsetTop(), 0, ins.getSystemWindowInsetBottom());
            return ins;
        });

        root.addView(buildTopBar());

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pages[0] = scroll(buildHome());
        pages[1] = scroll(buildInput());
        pages[2] = scroll(buildMode());
        pages[3] = scroll(buildSound());
        pages[4] = scroll(buildTuner());
        pages[5] = scroll(buildSetup());
        for (View p : pages) content.addView(p);

        root.addView(buildTabBar());
        setContentView(root);

        inputNames.putAll(Codes.DEFAULT_INPUTS);
        rebuildInputs();
        showPage(ipField.getText().toString().trim().isEmpty() ? 5 : 0);
        refresh();
    }

    private ScrollView scroll(View child) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(child);
        return s;
    }

    private LinearLayout pageColumn() {
        LinearLayout c = u.column();
        c.setPadding(u.dp(12), u.dp(8), u.dp(12), u.dp(16));
        return c;
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(u.dp(12), u.dp(10), u.dp(12), u.dp(10));
        bar.setBackground(u.shape(0xFF141619, 0, 0));

        statusDot = u.text("●", 14, Ui.RED);
        statusDot.setPadding(0, 0, u.dp(8), 0);
        bar.addView(statusDot);

        // zone selector (segmented)
        LinearLayout seg = new LinearLayout(this);
        seg.setBackground(u.shape(Ui.BTN, Ui.BORDER, 18));
        seg.setPadding(u.dp(3), u.dp(3), u.dp(3), u.dp(3));
        zoneMain = segment("MAIN", v -> setZone(0));
        zone2 = segment("ZONE 2", v -> setZone(1));
        zoneHd = segment("HDZONE", v -> setZone(2));
        seg.addView(zoneMain);
        seg.addView(zone2);
        seg.addView(zoneHd);
        bar.addView(seg);

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        powerBtn = u.text("⏻", 22, Ui.DIM);
        powerBtn.setGravity(Gravity.CENTER);
        powerBtn.setOnClickListener(v -> togglePower());
        bar.addView(powerBtn, new LinearLayout.LayoutParams(u.dp(48), u.dp(48)));
        return bar;
    }

    private TextView segment(String label, View.OnClickListener l) {
        TextView t = u.text(label, 12, Ui.DIM);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        t.setLetterSpacing(0.08f);
        t.setPadding(u.dp(11), u.dp(7), u.dp(11), u.dp(7));
        t.setOnClickListener(l);
        return t;
    }

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(u.shape(0xFF141619, Ui.BORDER, 0));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = u.text(TABS[i], 11, Ui.DIM);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            t.setLetterSpacing(0.06f);
            t.setPadding(0, u.dp(14), 0, u.dp(14));
            t.setOnClickListener(v -> showPage(idx));
            tabViews[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return bar;
    }

    private View buildHome() {
        LinearLayout c = pageColumn();

        // front panel display, like the receiver's own
        frontDisplay = u.text("", 20, 0xFF4FD3FF);
        frontDisplay.setTypeface(Typeface.MONOSPACE);
        frontDisplay.setGravity(Gravity.CENTER);
        frontDisplay.setLetterSpacing(0.1f);
        frontDisplay.setPadding(u.dp(8), u.dp(14), u.dp(8), u.dp(14));
        frontDisplay.setBackground(u.shape(0xFF05080B, 0xFF1C2A36, 10));
        c.addView(frontDisplay, u.fullWidth());

        dial = new VolumeDial(this);
        dial.setOnChange((v, done) -> {
            dial.setPreview(v, zone == 0 ? Codes.mainDb(v) : Codes.zone2Db(v));
            if (done) setVolume(v);
        });
        LinearLayout.LayoutParams dl = u.fullWidth();
        dl.setMargins(0, u.dp(10), 0, u.dp(4));
        c.addView(dial, dl);

        muteBtn = u.button("MUTE", v -> toggleMute());
        TextView down = u.button("VOL  −", v -> rx.send(zone == 0 ? "VD" : "ZD"));
        TextView up = u.button("VOL  +", v -> rx.send(zone == 0 ? "VU" : "ZU"));
        down.setOnLongClickListener(v -> { repeat(zone == 0 ? "VD" : "ZD", 5); return true; });
        up.setOnLongClickListener(v -> { repeat(zone == 0 ? "VU" : "ZU", 5); return true; });
        down.setTextSize(18);
        up.setTextSize(18);
        volumeRow = u.row(down, muteBtn, up);
        c.addView(volumeRow);

        homeInfo = u.text("", 15, Ui.TEXT);
        homeInfo.setGravity(Gravity.CENTER);
        homeInfo.setPadding(0, u.dp(14), 0, 0);
        homeInfo.setLineSpacing(u.dp(4), 1f);
        c.addView(homeInfo, u.fullWidth());
        return c;
    }

    private View buildInput() {
        LinearLayout c = pageColumn();
        inputTitle = u.header("INPUT SELECT");
        c.addView(inputTitle);
        prevNextRow = u.row(
                u.button("◀  PREVIOUS", v -> rx.send("FD")),
                u.button("NEXT  ▶", v -> rx.send("FU")));
        c.addView(prevNextRow);
        inputGrid = u.grid(3);
        c.addView(inputGrid, u.fullWidth());
        return c;
    }

    private View buildMode() {
        LinearLayout c = pageColumn();
        modeNote = u.text("Listening modes apply to the main zone only.", 13, Ui.DIM);
        modeNote.setPadding(u.dp(4), u.dp(8), 0, 0);
        c.addView(modeNote);
        TextView srcNote = u.text("Neo:X, Pro Logic and Advanced Surround need a stereo source. "
                + "Straight Decode is for 5.1 sources (Dolby/DTS).", 12, Ui.DIM);
        srcNote.setPadding(u.dp(4), u.dp(6), 0, 0);
        c.addView(srcNote);
        for (Map.Entry<String, String[][]> g : Codes.MODES.entrySet()) {
            c.addView(u.header(g.getKey()));
            GridLayout grid = u.grid(2);
            for (String[] m : g.getValue()) {
                final String code = m[0];
                TextView b = u.button(m[1], v -> rx.send(code + "SR", "?S"));
                grid.addView(b, u.cell());
                modeButtons.put(code, b);
            }
            c.addView(grid, u.fullWidth());
        }
        return c;
    }

    private View buildSound() {
        LinearLayout c = pageColumn();

        c.addView(u.header("MCACC MEMORY"));
        GridLayout mc = u.grid(6);
        for (int i = 0; i < 6; i++) {
            final int m = i + 1;
            mcaccButtons[i] = u.button("M" + m, v -> rx.send(m + "MC", "?MC"));
            mc.addView(mcaccButtons[i], u.cell());
        }
        c.addView(mc, u.fullWidth());

        c.addView(u.header("TONE CONTROL"));
        toneBtn = u.button("TONE", v -> tone(toneOn ? "0TO" : "1TO", "?TO", "?BA", "?TR"));
        c.addView(u.row(toneBtn));
        bassVal = valueLabel();
        bassRow = u.row(u.button("BASS  −", v -> tone("BD", "?BA")), bassVal,
                u.button("BASS  +", v -> tone("BI", "?BA")));
        c.addView(bassRow);
        trebleVal = valueLabel();
        trebleRow = u.row(u.button("TREBLE  −", v -> tone("TD", "?TR")), trebleVal,
                u.button("TREBLE  +", v -> tone("TI", "?TR")));
        c.addView(trebleRow);
        toneNote = u.text("Not available in this listening mode. Tone works in Stereo, "
                + "Auto Surround and Standard modes, not in Advanced Surround, Direct or Pure Direct.", 12, Ui.DIM);
        toneNote.setPadding(u.dp(4), u.dp(4), 0, 0);
        c.addView(toneNote);

        c.addView(u.header("SPEAKERS"));
        String[] spk = {"OFF", "A", "B", "A + B"};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            speakerBtns[i] = u.button(spk[i], v -> rx.send(n + "SPK", "?SPK"));
        }
        c.addView(u.row(speakerBtns));

        c.addView(u.header("HDMI OUTPUT"));
        String[] ho = {"ALL", "OUT 1", "OUT 2"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            hdmiBtns[i] = u.button(ho[i], v -> rx.send(n + "HO", "?HO"));
        }
        c.addView(u.row(hdmiBtns));

        c.addView(u.header("AUDIO PARAMETERS"));
        phaseBtn = u.button("PHASE CONTROL", v -> rx.send(phaseOn ? "0IS" : "1IS", "?IS"));
        c.addView(u.row(phaseBtn, u.button("DIMMER", v -> rx.send("SAA"))));
        LinearLayout p1 = u.panel();
        for (int i = 0; i < PL_FIRST; i++) p1.addView(settingRow(settings.get(i)));
        c.addView(p1, u.fullWidth());

        c.addView(u.header("PLII MUSIC / NEO:X OPTIONS"));
        LinearLayout p2 = u.panel();
        for (int i = PL_FIRST; i < settings.size(); i++) p2.addView(settingRow(settings.get(i)));
        c.addView(p2, u.fullWidth());

        TextView note = u.text("Some settings only work with certain listening modes or sources.", 12, Ui.DIM);
        note.setPadding(u.dp(4), u.dp(6), 0, 0);
        c.addView(note);
        return c;
    }

    /** One line: label, then a toggle button or − value +. */
    private View settingRow(final Setting st) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = u.text(st.label, 14, Ui.TEXT);
        label.setPadding(u.dp(6), 0, 0, 0);
        r.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        if (st.toggle) {
            TextView b = u.button("--", v -> rx.send(st.set(st.next(1)), st.query()));
            r.addView(b, u.weight(1f));
            settingViews.put(st.key, b);
        } else {
            TextView minus = u.button("−", v -> rx.send(st.set(st.next(-1)), st.query()));
            TextView val = u.text("--", 14, Ui.ACCENT);
            val.setGravity(Gravity.CENTER);
            TextView plus = u.button("+", v -> rx.send(st.set(st.next(1)), st.query()));
            LinearLayout box = new LinearLayout(this);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.addView(minus, new LinearLayout.LayoutParams(u.dp(44), u.dp(44)));
            box.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(plus, new LinearLayout.LayoutParams(u.dp(44), u.dp(44)));
            r.addView(box, u.weight(1f));
            settingViews.put(st.key, val);
        }
        return r;
    }

    /** Tone commands: blocked by the receiver in some modes, so explain instead of doing nothing. */
    private void tone(String... cmds) {
        if (!Codes.toneAllowed(mode)) {
            Toast.makeText(this, "Tone control: not available in this listening mode", Toast.LENGTH_SHORT).show();
            return;
        }
        if (cmds.length > 0 && !toneOn && !cmds[0].endsWith("TO")) {
            Toast.makeText(this, "Switch TONE to ON first", Toast.LENGTH_SHORT).show();
            return;
        }
        rx.send(cmds);
    }

    private void repeat(String cmd, int n) {
        String[] c = new String[n];
        Arrays.fill(c, cmd);
        rx.send(c);
    }

    private TextView valueLabel() {
        TextView t = u.text("--", 18, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(u.dp(48));
        return t;
    }

    private View buildTuner() {
        LinearLayout c = pageColumn();
        tunerDisplay = u.text("--", 36, 0xFF4FD3FF);
        tunerDisplay.setTypeface(Typeface.MONOSPACE);
        tunerDisplay.setGravity(Gravity.CENTER);
        tunerDisplay.setPadding(0, u.dp(20), 0, u.dp(4));
        tunerPresetView = u.text("", 15, Ui.DIM);
        tunerPresetView.setGravity(Gravity.CENTER);
        tunerPresetView.setPadding(0, 0, 0, u.dp(16));
        LinearLayout disp = u.column();
        disp.setBackground(u.shape(0xFF05080B, 0xFF1C2A36, 10));
        disp.addView(tunerDisplay);
        disp.addView(tunerPresetView);
        c.addView(disp, u.fullWidth());

        c.addView(u.row(u.button("SWITCH TO TUNER", v -> rx.send("02FN", "?FR", "?PR"))));
        c.addView(u.header("FREQUENCY"));
        c.addView(u.row(u.button("◀  TUNE", v -> rx.send("TFD", "?FR")),
                u.button("TUNE  ▶", v -> rx.send("TFI", "?FR"))));
        c.addView(u.header("PRESET"));
        c.addView(u.row(u.button("◀  PRESET", v -> rx.send("TPD", "?FR", "?PR")),
                u.button("PRESET  ▶", v -> rx.send("TPI", "?FR", "?PR"))));
        return c;
    }

    private View buildSetup() {
        LinearLayout c = pageColumn();
        c.addView(u.header("RECEIVER"));
        ipField = new EditText(this);
        ipField.setHint("IP address, e.g. 192.168.1.50");
        ipField.setHintTextColor(Ui.DIM);
        ipField.setTextColor(Ui.TEXT);
        ipField.setInputType(InputType.TYPE_CLASS_PHONE);
        ipField.setSingleLine(true);
        ipField.setText(prefs.getString("ip", ""));
        ipField.setBackground(u.shape(Ui.BTN, Ui.BORDER, 8));
        ipField.setPadding(u.dp(12), u.dp(12), u.dp(12), u.dp(12));
        c.addView(ipField, u.fullWidth());
        c.addView(u.row(u.button("CONNECT", v -> connect()), u.button("SCAN WI-FI", v -> scan())));
        statusText = u.text("Not connected", 14, Ui.DIM);
        statusText.setPadding(u.dp(4), u.dp(8), 0, 0);
        c.addView(statusText);

        c.addView(u.header("HELP"));
        TextView help = u.text(
                "• Phone and receiver must be on the same Wi-Fi.\n"
                        + "• On the receiver, set Network Standby to ON. Otherwise Power ON over Wi-Fi does not work.\n"
                        + "• Input names are read from the receiver after connecting.", 13, Ui.DIM);
        help.setLineSpacing(u.dp(3), 1f);
        help.setPadding(u.dp(4), 0, 0, 0);
        c.addView(help);

        String ver = "?";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        TextView version = u.text("App version " + ver, 13, Ui.ACCENT);
        version.setPadding(u.dp(4), u.dp(18), 0, 0);
        c.addView(version);
        return c;
    }

    private void showPage(int p) {
        page = p;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == p ? View.VISIBLE : View.GONE);
            tabViews[i].setTextColor(i == p ? Ui.ACCENT : Ui.DIM);
        }
        if (rx.isConnected()) {
            if (p == 0) rx.send("?FL");
            if (p == 3) querySound();
            if (p == 4) rx.send("?FR", "?PR");
        }
    }

    private void querySound() {
        rx.send("?MC", "?TO", "?BA", "?TR", "?IS", "?SPK", "?HO");
        for (Setting st : settings) rx.send(st.query());
    }

    private void setZone(int z) {
        zone = z;
        dial.setMax(z == 1 ? 81 : 185);
        if (rx.isConnected()) {
            if (z == 0) rx.send("?P", "?V", "?M", "?F");
            else if (z == 1) rx.send("?AP", "?ZV", "?Z2M", "?ZS");
            else rx.send("?ZEP", "?ZEA");
        }
        rebuildInputs();
        refresh();
    }

    // ================================================================= refresh

    private String inputName(String code) {
        if (code == null) return "--";
        String n = inputNames.get(code);
        return n != null ? n : code;
    }

    private void refresh() {
        boolean conn = rx.isConnected();
        statusDot.setTextColor(conn ? Ui.GREEN : Ui.RED);

        zoneMain.setBackground(zone == 0 ? u.shape(Ui.ACCENT, 0, 16) : null);
        zone2.setBackground(zone == 1 ? u.shape(Ui.ACCENT, 0, 16) : null);
        zoneHd.setBackground(zone == 2 ? u.shape(Ui.ACCENT, 0, 16) : null);
        zoneMain.setTextColor(zone == 0 ? 0xFFFFFFFF : Ui.DIM);
        zone2.setTextColor(zone == 1 ? 0xFFFFFFFF : Ui.DIM);
        zoneHd.setTextColor(zone == 2 ? 0xFFFFFFFF : Ui.DIM);

        boolean on = power[zone];
        powerBtn.setTextColor(!conn ? Ui.DIM : on ? Ui.ACCENT : Ui.RED);

        int v = vol[zone];
        if (zone == 2) {
            dial.setCaption("HDZONE", "no volume control");
            dial.setValue(0, "—");
            dial.setMuted(false);
            dial.setActive(false);
            dial.setEnabled(false);
        } else {
            dial.setEnabled(true);
            dial.setCaption(zone == 0 ? "MAIN ZONE" : "ZONE 2", "dB");
            dial.setValue(v, zone == 0 ? Codes.mainDb(v) : Codes.zone2Db(v));
            dial.setMuted(mute[zone]);
            dial.setActive(conn && on);
        }
        volumeRow.setVisibility(zone == 2 ? View.GONE : View.VISIBLE);
        u.select(muteBtn, mute[zone]);

        frontDisplay.setVisibility(zone == 0 ? View.VISIBLE : View.GONE);
        frontDisplay.setText(display.isEmpty() ? (conn ? " " : "NOT CONNECTED") : display);

        String modeText = mode == null ? "--" : Codes.modeName(mode) != null ? Codes.modeName(mode) : mode;
        String info = (conn ? (on ? "" : "STANDBY\n") : "")
                + "Input:  " + inputName(input[zone]);
        if (zone == 0) info += "\nMode:  " + modeText;
        homeInfo.setText(info);

        inputTitle.setText(zone == 0 ? "INPUT SELECT — MAIN ZONE"
                : zone == 1 ? "INPUT SELECT — ZONE 2" : "INPUT SELECT — HDZONE");
        prevNextRow.setVisibility(zone == 0 ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, TextView> e : inputButtons.entrySet()) {
            u.select(e.getValue(), e.getKey().equals(input[zone]));
        }

        modeNote.setVisibility(zone != 0 ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, TextView> e : modeButtons.entrySet()) {
            u.select(e.getValue(), e.getKey().equals(mode));
        }

        for (int i = 0; i < 6; i++) u.select(mcaccButtons[i], mcacc == i + 1);
        u.select(toneBtn, toneOn);
        toneBtn.setText(toneOn ? "TONE: ON" : "TONE: BYPASS");
        boolean toneOk = Codes.toneAllowed(mode);
        float a = toneOk ? 1f : 0.4f;
        toneBtn.setAlpha(a);
        bassRow.setAlpha(toneOk && toneOn ? 1f : 0.4f);
        trebleRow.setAlpha(toneOk && toneOn ? 1f : 0.4f);
        toneNote.setVisibility(toneOk ? View.GONE : View.VISIBLE);
        bassVal.setText(toneDb(bass));
        trebleVal.setText(toneDb(treble));
        u.select(phaseBtn, phaseOn);
        for (int i = 0; i < 4; i++) u.select(speakerBtns[i], speakers == i);
        for (int i = 0; i < 3; i++) u.select(hdmiBtns[i], hdmiOut == i);
        for (Setting st : settings) {
            TextView t = settingViews.get(st.key);
            if (t == null) continue;
            t.setText(st.text());
            if (st.toggle) u.select(t, st.value == 1);
        }

        tunerDisplay.setText(tunerFreq);
        tunerPresetView.setText(tunerPreset);
    }

    /** Bass/treble 00..12, 06 = 0 dB, 00 = +6 dB. */
    private static String toneDb(int v) {
        int db = 6 - v;
        return (db > 0 ? "+" : "") + db + " dB";
    }

    private void rebuildInputs() {
        inputGrid.removeAllViews();
        inputButtons.clear();
        for (Map.Entry<String, String> e : inputNames.entrySet()) {
            final String code = e.getKey();
            TextView b = u.button(e.getValue(), v -> selectInput(code));
            inputGrid.addView(b, u.cell());
            inputButtons.put(code, b);
        }
        refresh();
    }

    private void scheduleRebuild() {
        if (rebuildPending) return;
        rebuildPending = true;
        ui.postDelayed(() -> {
            rebuildPending = false;
            rebuildInputs();
        }, 400);
    }

    // ================================================================= commands

    private void togglePower() {
        if (!rx.isConnected()) {
            showPage(5);
            return;
        }
        if (zone == 0) {
            if (power[0]) {
                rx.send("PF", "?P");
            } else {
                rx.send("");     // wake the network module
                rx.sleep(200);
                rx.send("PO");
                rx.sleep(1500);
                rx.send("?P", "?V", "?M", "?F", "?S", "?FL");
            }
        } else if (zone == 1) {
            if (power[1]) rx.send("APF", "?AP");
            else {
                rx.send("", "APO");
                rx.sleep(1500);
                rx.send("?AP", "?ZV", "?Z2M", "?ZS");
            }
        } else {
            if (power[2]) rx.send("ZEF", "?ZEP");
            else {
                rx.send("", "ZEO");
                rx.sleep(1500);
                rx.send("?ZEP", "?ZEA");
            }
        }
    }

    private void toggleMute() {
        if (zone == 2) return;
        if (zone == 0) rx.send(mute[0] ? "MF" : "MO");
        else rx.send(mute[1] ? "Z2MF" : "Z2MO");
    }

    private void setVolume(int v) {
        if (zone == 0) rx.send(String.format(Locale.US, "%03dVL", v));
        else rx.send(String.format(Locale.US, "%02dZV", v));
    }

    private void selectInput(String code) {
        if (zone == 0) rx.send(code + "FN", "?S");
        else if (zone == 1) rx.send(code + "ZS");
        else rx.send(code + "ZEA", "?ZEA");
    }

    // ================================================================= connection

    private void connect() {
        String ip = ipField.getText().toString().trim();
        if (ip.isEmpty()) {
            statusText.setText("Enter the receiver IP, or tap Scan.");
            showPage(5);
            return;
        }
        prefs.edit().putString("ip", ip).apply();
        statusText.setText("Connecting to " + ip + " …");
        rx.connect(ip);
    }

    @Override
    public void onConnected(String host, int port) {
        statusText.setText("Connected to " + host + ":" + port);
        rx.send("?P", "?V", "?M", "?F", "?S", "?FL",
                "?AP", "?ZV", "?Z2M", "?ZS", "?ZEP", "?ZEA");
        querySound();
        boolean fresh = inputNames.equals(Codes.DEFAULT_INPUTS);
        if (fresh) {
            for (String code : Codes.INPUT_CODES) rx.send("?RGB" + code);
        }
        if (page == 5) showPage(0);
        refresh();
    }

    @Override
    public void onDisconnected(String reason) {
        statusText.setText(reason + ". Check the IP, or tap Scan.");
        refresh();
    }

    private boolean gotRealNames = false;

    @Override
    public void onLine(String l) {
        try {
            if (l.startsWith("PWR")) {
                power[0] = l.equals("PWR0");
            } else if (l.startsWith("APR")) {
                power[1] = l.equals("APR0");
            } else if (l.startsWith("VOL") && l.length() >= 6) {
                vol[0] = Integer.parseInt(l.substring(3, 6));
            } else if (l.startsWith("ZV") && l.length() >= 4) {
                vol[1] = Integer.parseInt(l.substring(2, 4));
            } else if (l.startsWith("ZEP")) {
                power[2] = l.equals("ZEP0");
            } else if (l.startsWith("ZEA") && l.length() >= 5) {
                input[2] = l.substring(3, 5);
            } else if (l.startsWith("SPK") && l.length() >= 4) {
                speakers = l.charAt(3) - '0';
            } else if (l.startsWith("HO") && l.length() >= 3) {
                hdmiOut = l.charAt(2) - '0';
            } else if (l.startsWith("AT") && parseSetting(l)) {
                // handled
            } else if (l.startsWith("Z2MUT")) {
                mute[1] = l.equals("Z2MUT0");
            } else if (l.startsWith("MUT")) {
                mute[0] = l.equals("MUT0");
            } else if (l.startsWith("Z2F") && l.length() >= 5) {
                input[1] = l.substring(3, 5);
            } else if (l.startsWith("FN") && l.length() >= 4) {
                input[0] = l.substring(2, 4);
            } else if (l.startsWith("FL") && l.length() >= 4) {
                display = decodeDisplay(l.substring(4));
            } else if (l.startsWith("FR") && l.length() >= 8) {
                tunerFreq = decodeFreq(l);
            } else if (l.startsWith("PR") && l.length() >= 5) {
                tunerPreset = "Preset " + l.charAt(2) + "-" + l.substring(3, 5);
            } else if (l.startsWith("RGB") && l.length() > 6) {
                if (!Codes.isInput(l.substring(3, 5))) return;
                if (!gotRealNames) {
                    gotRealNames = true;
                    inputNames.clear();
                }
                inputNames.put(l.substring(3, 5), l.substring(6).trim());
                scheduleRebuild();
                return;
            } else if (l.startsWith("SR") && l.length() >= 6) {
                mode = l.substring(2, 6);
                if (page == 3) rx.send("?TO", "?BA", "?TR");
            } else if (l.startsWith("BA") && l.length() >= 4) {
                bass = Integer.parseInt(l.substring(2, 4));
            } else if (l.startsWith("TR") && l.length() >= 4) {
                treble = Integer.parseInt(l.substring(2, 4));
            } else if (l.startsWith("TO")) {
                toneOn = l.equals("TO1");
            } else if (l.startsWith("IS")) {
                phaseOn = !l.equals("IS0");
            } else if (l.startsWith("MC") && l.length() >= 3) {
                mcacc = l.charAt(2) - '0';
            } else if (l.equals("E02")) {
                Toast.makeText(this, "Receiver: not available now", Toast.LENGTH_SHORT).show();
                return;
            } else {
                return; // R, E04, E06 ...: ignored
            }
            refresh();
        } catch (RuntimeException ignored) {
            // malformed line
        }
    }

    private boolean parseSetting(String l) {
        for (Setting st : settings) if (st.parse(l)) return true;
        return false;
    }

    /** FL response after "FLxx" (2 flag chars): display text as hex pairs. */
    private static String decodeDisplay(String hex) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < hex.length(); i += 2) {
            int ch = Integer.parseInt(hex.substring(i, i + 2), 16);
            sb.append(ch >= 32 && ch < 127 ? (char) ch : ' ');
        }
        return sb.toString().trim();
    }

    /** FRF08750 = FM 87.50 MHz, FRA00999 = AM 999 kHz. */
    private static String decodeFreq(String l) {
        String digits = l.substring(3, 8);
        int f = Integer.parseInt(digits);
        if (l.charAt(2) == 'F') return String.format(Locale.US, "FM %.2f MHz", f / 100.0);
        return "AM " + f + " kHz";
    }

    // ================================================================= lifecycle

    @Override
    protected void onStart() {
        super.onStart();
        if (!rx.isConnected() && !ipField.getText().toString().trim().isEmpty()) connect();
        ui.postDelayed(poll, 2500);
    }

    @Override
    protected void onStop() {
        super.onStop();
        ui.removeCallbacks(poll);
        rx.close(); // free the receiver's connection slot
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        rx.shutdown();
    }

    // ================================================================= scan

    private void scan() {
        statusText.setText("Scanning your Wi-Fi for the receiver …");
        new Thread(() -> {
            final String prefix = localPrefix();
            if (prefix == null) {
                ui.post(() -> statusText.setText("No Wi-Fi network found."));
                return;
            }
            ExecutorService pool = Executors.newFixedThreadPool(48);
            List<Future<String>> jobs = new ArrayList<>();
            for (int i = 1; i < 255; i++) {
                final String host = prefix + i;
                jobs.add(pool.submit(() -> probe(host) ? host : null));
            }
            String found = null;
            for (Future<String> f : jobs) {
                try {
                    String h = f.get();
                    if (h != null) {
                        found = h;
                        break;
                    }
                } catch (Exception ignored) {
                }
            }
            pool.shutdownNow();
            final String host = found;
            ui.post(() -> {
                if (host == null) {
                    statusText.setText("No receiver found on " + prefix + "x. Is Network Standby ON?");
                } else {
                    ipField.setText(host);
                    connect();
                }
            });
        }).start();
    }

    private static boolean probe(String host) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, 8102), 400);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private String localPrefix() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return null;
        Network n = cm.getActiveNetwork();
        if (n == null) return null;
        LinkProperties lp = cm.getLinkProperties(n);
        if (lp == null) return null;
        for (LinkAddress la : lp.getLinkAddresses()) {
            InetAddress a = la.getAddress();
            if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                String ip = a.getHostAddress();
                return ip.substring(0, ip.lastIndexOf('.') + 1);
            }
        }
        return null;
    }
}
