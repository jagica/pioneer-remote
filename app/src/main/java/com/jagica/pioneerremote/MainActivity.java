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

    private static final String[] TABS = {"HOME", "INPUT", "MODE", "SOUND", "RADIO", "BACKUP", "SETUP"};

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

    // ---- speaker levels (7.1). Value 50 = 0 dB, step 0.5 dB, range 26..74 (-12..+12 dB)
    private static final String[][] CHANNELS = {
            {"L__", "Front L"}, {"R__", "Front R"}, {"C__", "Center"},
            {"SL_", "Surround L"}, {"SR_", "Surround R"},
            {"SBL", "Surr. back L"}, {"SBR", "Surr. back R"}, {"SW_", "Subwoofer"}};
    private static final String[] LEFT = {"L__", "SL_", "SBL"}, RIGHT = {"R__", "SR_", "SBR"};
    private static final String[] FRONT = {"L__", "R__", "C__"}, REAR = {"SL_", "SR_", "SBL", "SBR"};
    private final Map<String, Integer> levels = new HashMap<>();
    private final Map<String, TextView> levelViews = new HashMap<>();
    private TextView balanceVal, faderVal, levelNote;
    private boolean clv3 = false;        // 3-digit set format, auto-detected
    private boolean clvTried = false;
    private String[] lastClv = null;

    // ---- views
    private final View[] pages = new View[TABS.length];
    private final TextView[] tabViews = new TextView[TABS.length];
    private final IconView[] tabIcons = new IconView[TABS.length];
    private int page = 0;
    private TextView zoneMain, zone2, zoneHd, statusDot, statusText;
    private IconView powerBtn, muteIcon, inputTileIcon;
    private TextView inputTileName, modeTileName;
    private EqualizerView eq;
    private final int[] eqTarget = {-1, -1};
    private final boolean[] eqRetry = {false, false};
    private final int[] eqWait = {0, 0};   // BA/TR answers still expected (one per step + query)
    private final TextView[] speakerBtns = new TextView[4];
    private final TextView[] hdmiBtns = new TextView[3];
    private LinearLayout volumeRow;
    private TextView toneNote;
    private TextView frontDisplay, homeInfo, inputTitle, modeNote, tunerDisplay, tunerPresetView;
    private TextView toneBtn, phaseBtn;

    // ---- internet radio
    private final Radio radio = new Radio();
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final List<Radio.Station> favorites = new ArrayList<>();
    private LinearLayout favList, resultList;
    private TextView nowPlaying, resultTitle;
    private EditText searchField;
    private LinearLayout prevNextRow;
    private VolumeDial dial;
    private GridLayout inputGrid;
    private EditText ipField;
    private final Map<String, LinearLayout> inputButtons = new HashMap<>();
    private final Map<String, TextView> inputLabels = new HashMap<>();
    private final Map<String, IconView> inputIcons = new HashMap<>();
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
        clv3 = prefs.getBoolean("clv3", false);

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
        pages[5] = scroll(buildBackup());
        pages[6] = scroll(buildSetup());
        for (View p : pages) content.addView(p);

        root.addView(buildTabBar());
        setContentView(root);

        inputNames.putAll(Codes.DEFAULT_INPUTS);
        rebuildInputs();
        showPage(ipField.getText().toString().trim().isEmpty() ? 6 : 0);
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

        powerBtn = new IconView(this, "power", true);
        powerBtn.setIconScale(0.45f);
        powerBtn.setOnClickListener(v -> togglePower());
        bar.addView(powerBtn, new LinearLayout.LayoutParams(u.dp(52), u.dp(52)));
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
        String[] icons = {"home", "input", "mode", "sound", "radio", "backup", "setup"};
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout tab = u.column();
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            tab.setPadding(0, u.dp(8), 0, u.dp(8));
            IconView ic = new IconView(this, icons[i], false);
            ic.setIconScale(0.95f);
            tabIcons[i] = ic;
            tab.addView(ic, new LinearLayout.LayoutParams(u.dp(24), u.dp(24)));
            TextView t = u.text(TABS[i], 10, Ui.DIM);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            t.setLetterSpacing(0.06f);
            t.setPadding(0, u.dp(3), 0, 0);
            tab.addView(t);
            tab.setOnClickListener(v -> showPage(idx));
            tabViews[i] = t;
            bar.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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

        IconView down = new IconView(this, "minus", true);
        IconView up = new IconView(this, "plus", true);
        muteIcon = new IconView(this, "mute", true);
        down.setOnClickListener(v -> rx.send(zone == 0 ? "VD" : "ZD"));
        up.setOnClickListener(v -> rx.send(zone == 0 ? "VU" : "ZU"));
        down.setOnLongClickListener(v -> { repeat(zone == 0 ? "VD" : "ZD", 5); return true; });
        up.setOnLongClickListener(v -> { repeat(zone == 0 ? "VU" : "ZU", 5); return true; });
        muteIcon.setOnClickListener(v -> toggleMute());
        volumeRow = new LinearLayout(this);
        volumeRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rb = new LinearLayout.LayoutParams(u.dp(68), u.dp(68));
        rb.setMargins(u.dp(14), 0, u.dp(14), 0);
        volumeRow.addView(down, rb);
        volumeRow.addView(muteIcon, new LinearLayout.LayoutParams(rb));
        volumeRow.addView(up, new LinearLayout.LayoutParams(rb));
        c.addView(volumeRow, u.fullWidth());

        // input + mode tiles
        LinearLayout inTile = tile();
        inputTileIcon = new IconView(this, "hdmi", false);
        inputTileIcon.setColor(Ui.ACCENT);
        inputTileIcon.setIconScale(0.9f);
        inTile.addView(inputTileIcon, new LinearLayout.LayoutParams(u.dp(34), u.dp(34)));
        inputTileName = tileText(inTile, "INPUT");
        inTile.setOnClickListener(v -> showPage(1));

        LinearLayout mTile = tile();
        IconView mIcon = new IconView(this, "mode", false);
        mIcon.setColor(Ui.ACCENT);
        mIcon.setIconScale(0.9f);
        mTile.addView(mIcon, new LinearLayout.LayoutParams(u.dp(34), u.dp(34)));
        modeTileName = tileText(mTile, "LISTENING MODE");
        mTile.setOnClickListener(v -> showPage(2));
        c.addView(u.row(inTile, mTile));

        homeInfo = u.text("", 14, Ui.RED);
        homeInfo.setGravity(Gravity.CENTER);
        homeInfo.setPadding(0, u.dp(8), 0, 0);
        c.addView(homeInfo, u.fullWidth());
        return c;
    }

    private LinearLayout tile() {
        LinearLayout t = new LinearLayout(this);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(u.dp(12), u.dp(12), u.dp(12), u.dp(12));
        t.setBackground(u.buttonBg(false));
        t.setClickable(true);
        return t;
    }

    private TextView tileText(LinearLayout tile, String caption) {
        LinearLayout col = u.column();
        col.setPadding(u.dp(10), 0, 0, 0);
        TextView cap = u.text(caption, 10, Ui.DIM);
        cap.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        cap.setLetterSpacing(0.1f);
        TextView name = u.text("--", 16, Ui.TEXT);
        name.setSingleLine(true);
        col.addView(cap);
        col.addView(name);
        tile.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return name;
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
        eq = new EqualizerView(this);
        eq.setOnChange((band, target) -> {
            int cur = band == 0 ? bass : treble;
            int n = Math.abs(target - cur);
            if (n == 0) return;
            // lower index = more dB
            String cmd = band == 0 ? (target < cur ? "BI" : "BD") : (target < cur ? "TI" : "TD");
            String[] cmds = new String[n + 1];
            Arrays.fill(cmds, cmd);
            cmds[n] = band == 0 ? "?BA" : "?TR";
            if (tone(cmds)) {
                eqTarget[band] = target;
                eqRetry[band] = true;
                eqWait[band] = n + 1;
            } else {
                eq.setValues(bass, treble);
            }
        });
        LinearLayout eqPanel = u.panel();
        eqPanel.addView(eq);
        c.addView(eqPanel, u.fullWidth());
        toneNote = u.text("Not available in this listening mode. On the VSX-1123, tone works only in "
                + "Stereo, ALC, Auto Surround and Eco modes.", 12, Ui.DIM);
        toneNote.setPadding(u.dp(4), u.dp(4), 0, 0);
        c.addView(toneNote);

        buildLevels(c);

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

    private void buildLevels(LinearLayout c) {
        c.addView(u.header("BALANCE / FRONT-REAR"));
        balanceVal = valueLabel();
        c.addView(u.row(u.button("◀  LEFT", v -> balance(-1)), balanceVal, u.button("RIGHT  ▶", v -> balance(1))));
        faderVal = valueLabel();
        c.addView(u.row(u.button("▼  REAR", v -> fader(-1)), faderVal, u.button("FRONT  ▲", v -> fader(1))));

        c.addView(u.header("SPEAKER LEVELS"));
        LinearLayout p = u.panel();
        for (String[] ch : CHANNELS) {
            final String code = ch[0];
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = u.text(ch[1], 14, Ui.TEXT);
            label.setPadding(u.dp(6), 0, 0, 0);
            r.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
            TextView minus = u.button("−", v -> stepLevel(code, -1));
            TextView val = u.text("--", 14, Ui.ACCENT);
            val.setGravity(Gravity.CENTER);
            TextView plus = u.button("+", v -> stepLevel(code, 1));
            LinearLayout box = new LinearLayout(this);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.addView(minus, new LinearLayout.LayoutParams(u.dp(44), u.dp(44)));
            box.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(plus, new LinearLayout.LayoutParams(u.dp(44), u.dp(44)));
            r.addView(box, u.weight(1f));
            levelViews.put(code, val);
            p.addView(r);
        }
        c.addView(p, u.fullWidth());
        c.addView(u.row(u.button("SAVE AS REFERENCE", v -> saveReference(true)),
                u.button("RESTORE REFERENCE", v -> restoreReference())));
        c.addView(u.row(u.button("ALL TO 0 dB", v -> resetLevels())));
        levelNote = u.text("", 12, Ui.DIM);
        levelNote.setPadding(u.dp(4), u.dp(4), 0, 0);
        c.addView(levelNote);
    }

    private int level(String ch) {
        Integer v = levels.get(ch);
        return v == null ? 50 : v;
    }

    private static String levelDb(int v) {
        double db = (v - 50) / 2.0;
        return (db > 0 ? "+" : "") + String.format(Locale.US, "%.1f dB", db);
    }

    private String clvCmd(String ch, int v) {
        v = Math.max(26, Math.min(74, v));
        return ch + String.format(Locale.US, clv3 ? "%03d" : "%02d", v) + "CLV";
    }

    /** Set several channels at once, then read them back. */
    private void setLevels(Map<String, Integer> target) {
        if (!rx.isConnected()) return;
        List<String> cmds = new ArrayList<>();
        for (Map.Entry<String, Integer> e : target.entrySet()) cmds.add(clvCmd(e.getKey(), e.getValue()));
        for (String ch : target.keySet()) cmds.add("?" + ch + "CLV");
        lastClv = target.keySet().toArray(new String[0]);
        pendingLevels = new HashMap<>(target);
        rx.send(cmds.toArray(new String[0]));
    }

    private Map<String, Integer> pendingLevels = null;

    private void stepLevel(String ch, int dir) {
        Map<String, Integer> t = new HashMap<>();
        t.put(ch, level(ch) + dir);
        setLevels(t);
    }

    /** dir +1 = towards right: left side 0.5 dB down, right side 0.5 dB up. */
    private void balance(int dir) {
        Map<String, Integer> t = new HashMap<>();
        for (String ch : LEFT) t.put(ch, level(ch) - dir);
        for (String ch : RIGHT) t.put(ch, level(ch) + dir);
        setLevels(t);
    }

    /** dir +1 = towards front. */
    private void fader(int dir) {
        Map<String, Integer> t = new HashMap<>();
        for (String ch : FRONT) t.put(ch, level(ch) + dir);
        for (String ch : REAR) t.put(ch, level(ch) - dir);
        setLevels(t);
    }

    private void resetLevels() {
        Map<String, Integer> t = new HashMap<>();
        for (String[] ch : CHANNELS) t.put(ch[0], 50);
        setLevels(t);
    }

    private String refKey(String ch) {
        return "ref_M" + mcacc + "_" + ch;
    }

    private boolean allLevelsKnown() {
        for (String[] ch : CHANNELS) if (!levels.containsKey(ch[0])) return false;
        return true;
    }

    /** Store the current levels as the reference for the MCACC memory in use. */
    private void saveReference(boolean manual) {
        if (mcacc <= 0 || !allLevelsKnown()) {
            if (manual) Toast.makeText(this, "Levels not read yet", Toast.LENGTH_SHORT).show();
            return;
        }
        SharedPreferences.Editor e = prefs.edit();
        for (String[] ch : CHANNELS) e.putInt(refKey(ch[0]), level(ch[0]));
        e.putString("ref_M" + mcacc + "_date",
                new java.text.SimpleDateFormat("d MMM yyyy HH:mm", Locale.UK).format(new java.util.Date()));
        e.apply();
        if (manual) Toast.makeText(this, "Reference saved for M" + mcacc, Toast.LENGTH_SHORT).show();
        refresh();
    }

    private boolean hasReference() {
        return mcacc > 0 && prefs.contains(refKey("L__"));
    }

    private void restoreReference() {
        if (!hasReference()) {
            Toast.makeText(this, "No reference saved for this MCACC memory", Toast.LENGTH_SHORT).show();
            return;
        }
        Map<String, Integer> t = new HashMap<>();
        for (String[] ch : CHANNELS) t.put(ch[0], prefs.getInt(refKey(ch[0]), 50));
        setLevels(t);
        Toast.makeText(this, "Restoring M" + mcacc + " reference", Toast.LENGTH_SHORT).show();
    }

    private void queryLevels() {
        String[] q = new String[CHANNELS.length];
        for (int i = 0; i < CHANNELS.length; i++) q[i] = "?" + CHANNELS[i][0] + "CLV";
        rx.send(q);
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
    private boolean tone(String... cmds) {
        if (!Codes.toneAllowed(mode)) {
            Toast.makeText(this, "Tone control: not available in this listening mode", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (cmds.length > 0 && !toneOn && !cmds[0].endsWith("TO")) {
            Toast.makeText(this, "Switch TONE to ON first", Toast.LENGTH_SHORT).show();
            return false;
        }
        rx.send(cmds);
        return true;
    }

    /** The receiver may ignore the first step: if the read-back misses the target, step once more. */
    private void correctTone(int band, int value) {
        if (!eqRetry[band] || eqTarget[band] < 0) return;
        if (--eqWait[band] > 0) return; // wait for the last answer
        eqRetry[band] = false;
        int target = eqTarget[band];
        eqTarget[band] = -1;
        if (value == target) return;
        int n = Math.abs(target - value);
        String cmd = band == 0 ? (target < value ? "BI" : "BD") : (target < value ? "TI" : "TD");
        String[] cmds = new String[n + 1];
        Arrays.fill(cmds, cmd);
        cmds[n] = band == 0 ? "?BA" : "?TR";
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
        buildRadio(c);
        c.addView(u.header("FM / AM TUNER"));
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

    // ================================================================= backup

    /** Sound settings read by the scan of 7 Dec 2026 (MCACC M2), before any change. */
    private static final String ORIGINAL = "MC=2;TO=0;BA=6;TR=6;IS=0;"
            + "L__=50;R__=50;C__=50;SL_=50;SR_=50;SBL=50;SBR=50;SW_=50;"
            + "ATA=1;ATC=1;ATD=1;ATE=97;ATF=0;ATG=0;ATH=0;ATI=1;ATL=1;ATM=0;ATO=0;"
            + "ATP=3;ATQ=0;ATR=50;ATS=0;ATT=5";
    private final TextView[] slotInfo = new TextView[3];

    private View buildBackup() {
        LinearLayout c = pageColumn();
        c.addView(u.header("ORIGINAL SETTINGS"));
        LinearLayout orig = u.panel();
        TextView oi = u.text("Read from your receiver on 7 Dec 2026, before any change (MCACC M2).\n"
                + "All speaker levels 0 dB, tone bypass, bass/treble 0 dB, audio parameters as found.",
                13, Ui.DIM);
        oi.setLineSpacing(u.dp(2), 1f);
        oi.setPadding(u.dp(4), u.dp(2), u.dp(4), u.dp(8));
        orig.addView(oi);
        orig.addView(u.row(u.button("RESTORE ORIGINAL", v -> restore(decode(ORIGINAL), "Original"))));
        c.addView(orig, u.fullWidth());

        c.addView(u.header("MY SNAPSHOTS"));
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            LinearLayout p = u.panel();
            TextView title = u.text("Snapshot " + (i + 1), 15, Ui.TEXT);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setPadding(u.dp(4), 0, 0, 0);
            p.addView(title);
            slotInfo[i] = u.text("", 13, Ui.DIM);
            slotInfo[i].setPadding(u.dp(4), u.dp(2), 0, u.dp(6));
            p.addView(slotInfo[i]);
            p.addView(u.row(u.button("SAVE CURRENT", v -> saveSlot(slot)),
                    u.button("RESTORE", v -> restoreSlot(slot))));
            c.addView(p, u.fullWidth());
        }

        TextView note = u.text("Saved: the 8 speaker levels, tone, bass, treble, phase control and the audio "
                + "parameters. Restore writes them into the MCACC memory in use. Bass and treble can "
                + "only be restored in Stereo, ALC, Auto Surround or Eco modes.", 12, Ui.DIM);
        note.setLineSpacing(u.dp(2), 1f);
        note.setPadding(u.dp(4), u.dp(8), 0, 0);
        c.addView(note);
        updateSlots();
        return c;
    }

    private void updateSlots() {
        for (int i = 0; i < 3; i++) {
            String data = prefs.getString("slot" + i, null);
            String when = prefs.getString("slot" + i + "_when", "");
            if (data == null) {
                slotInfo[i].setText("Empty");
            } else {
                Map<String, Integer> m = decode(data);
                Integer mc = m.get("MC");
                slotInfo[i].setText("Saved " + when + (mc != null && mc > 0 ? "  ·  MCACC M" + mc : ""));
            }
        }
    }

    private Map<String, Integer> capture() {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        m.put("MC", mcacc);
        m.put("TO", toneOn ? 1 : 0);
        m.put("BA", bass);
        m.put("TR", treble);
        m.put("IS", phaseOn ? 1 : 0);
        for (String[] ch : CHANNELS) if (levels.containsKey(ch[0])) m.put(ch[0], levels.get(ch[0]));
        for (Setting st : settings) if (st.value >= 0) m.put(st.key, st.value);
        return m;
    }

    private static String encode(Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static Map<String, Integer> decode(String s) {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (String part : s.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) {
                try {
                    m.put(part.substring(0, i), Integer.parseInt(part.substring(i + 1)));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return m;
    }

    private void saveSlot(int slot) {
        if (!rx.isConnected() || levels.size() < CHANNELS.length) {
            Toast.makeText(this, "Connect first and wait until the levels are read", Toast.LENGTH_SHORT).show();
            if (rx.isConnected()) querySound();
            return;
        }
        String when = new java.text.SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK).format(new java.util.Date());
        prefs.edit().putString("slot" + slot, encode(capture())).putString("slot" + slot + "_when", when).apply();
        updateSlots();
        Toast.makeText(this, "Snapshot " + (slot + 1) + " saved", Toast.LENGTH_SHORT).show();
    }

    private void restoreSlot(int slot) {
        String data = prefs.getString("slot" + slot, null);
        if (data == null) {
            Toast.makeText(this, "Snapshot " + (slot + 1) + " is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        restore(decode(data), "Snapshot " + (slot + 1));
    }

    /** Send everything in m back to the receiver. */
    private void restore(Map<String, Integer> m, String name) {
        if (!rx.isConnected()) {
            Toast.makeText(this, "Not connected", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> cmds = new ArrayList<>();
        // speaker levels
        Map<String, Integer> lv = new HashMap<>();
        for (String[] ch : CHANNELS) if (m.containsKey(ch[0])) lv.put(ch[0], m.get(ch[0]));
        if (!lv.isEmpty()) setLevels(lv);
        // audio parameters
        for (Setting st : settings) if (m.containsKey(st.key)) cmds.add(st.set(m.get(st.key)));
        if (m.containsKey("IS")) cmds.add(m.get("IS") + "IS");
        // bass / treble in steps (tone must be ON while stepping)
        boolean toneOk = Codes.toneAllowed(mode);
        if (toneOk && m.containsKey("BA") && m.containsKey("TR")) {
            cmds.add("1TO");
            int db = m.get("BA") - bass;
            for (int i = 0; i < Math.abs(db); i++) cmds.add(db < 0 ? "BI" : "BD");
            int dt = m.get("TR") - treble;
            for (int i = 0; i < Math.abs(dt); i++) cmds.add(dt < 0 ? "TI" : "TD");
            if (m.containsKey("TO")) cmds.add(m.get("TO") + "TO");
        }
        rx.send(cmds.toArray(new String[0]));
        querySound();
        Integer mc = m.get("MC");
        String msg = name + " restored" + (mc != null && mc > 0 && mc != mcacc
                ? " (saved from M" + mc + ", now in M" + mcacc + ")" : "")
                + (toneOk ? "" : ". Tone/bass/treble skipped: not available in this mode");
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    // ================================================================= internet radio

    private void buildRadio(LinearLayout c) {
        c.addView(u.header("INTERNET RADIO"));
        LinearLayout np = u.panel();
        nowPlaying = u.text("Nothing playing", 15, 0xFF4FD3FF);
        nowPlaying.setPadding(u.dp(4), u.dp(4), 0, u.dp(6));
        np.addView(nowPlaying);
        np.addView(u.row(u.button("■  STOP", v -> stopRadio())));
        c.addView(np, u.fullWidth());

        c.addView(u.header("MY FAVOURITES"));
        favList = u.column();
        c.addView(favList, u.fullWidth());
        loadFavorites();

        c.addView(u.header("1. COUNTRY"));
        GridLayout countries = u.grid(4);
        String[][] cc = {{"ALL", null}, {"LU", "LU"}, {"BE", "BE"}, {"FR", "FR"}, {"DE", "DE"},
                {"NL", "NL"}, {"UK", "GB"}, {"USA", "US"}};
        for (String[] k : cc) {
            final String code = k[1];
            TextView b = u.button(k[0], v -> {
                selCountry = code;
                prefs.edit().putString("selCountry", code == null ? "" : code).apply();
                updateFilterButtons();
                runFilter();
            });
            countryBtns.put(code == null ? "" : code, b);
            countries.addView(b, u.cell());
        }
        c.addView(countries, u.fullWidth());

        c.addView(u.header("2. STYLE"));
        GridLayout genres = u.grid(4);
        String[] tags = {"all", "jazz", "classical", "rock", "pop", "news", "chillout", "dance", "80s",
                "blues", "country", "talk"};
        for (String t : tags) {
            final String tag = t.equals("all") ? null : t;
            TextView b = u.button(t.substring(0, 1).toUpperCase(Locale.UK) + t.substring(1), v -> {
                selTag = tag;
                updateFilterButtons();
                runFilter();
            });
            tagBtns.put(tag == null ? "" : tag, b);
            genres.addView(b, u.cell());
        }
        c.addView(genres, u.fullWidth());
        String saved = prefs.getString("selCountry", "");
        selCountry = saved.isEmpty() ? null : saved;
        updateFilterButtons();

        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        searchField = new EditText(this);
        searchField.setHint("Station name");
        searchField.setHintTextColor(Ui.DIM);
        searchField.setTextColor(Ui.TEXT);
        searchField.setSingleLine(true);
        searchField.setBackground(u.shape(Ui.BTN, Ui.BORDER, 8));
        searchField.setPadding(u.dp(12), u.dp(12), u.dp(12), u.dp(12));
        sr.addView(searchField, u.weight(2f));
        sr.addView(u.button("SEARCH", v -> {
            String q = searchField.getText().toString().trim();
            if (!q.isEmpty()) {
                Map<String, String> m = new HashMap<>();
                m.put("name", q);
                if (selCountry != null) m.put("countrycode", selCountry);
                search(m, "\"" + q + "\"" + (selCountry != null ? " · " + selCountry : ""));
            }
        }), u.weight(1f));
        c.addView(sr, u.fullWidth());

        resultTitle = u.text("", 13, Ui.DIM);
        resultTitle.setPadding(u.dp(4), u.dp(6), 0, u.dp(2));
        c.addView(resultTitle);
        resultList = u.column();
        c.addView(resultList, u.fullWidth());
    }

    private View stationRow(final Radio.Station st) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(u.buttonBg(false));
        r.setPadding(u.dp(12), u.dp(8), u.dp(4), u.dp(8));
        r.setClickable(true);
        r.setOnClickListener(v -> playRadio(st));
        LinearLayout col = u.column();
        TextView name = u.text(st.name, 15, Ui.TEXT);
        name.setSingleLine(true);
        TextView sub = u.text(st.subtitle(), 12, Ui.DIM);
        col.addView(name);
        col.addView(sub);
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean fav = isFavorite(st);
        TextView star = u.text(fav ? "★" : "☆", 24, fav ? Ui.ACCENT : Ui.DIM);
        star.setGravity(Gravity.CENTER);
        star.setOnClickListener(v -> toggleFavorite(st));
        r.addView(star, new LinearLayout.LayoutParams(u.dp(48), u.dp(48)));
        LinearLayout.LayoutParams lp = u.fullWidth();
        lp.setMargins(0, u.dp(3), 0, u.dp(3));
        r.setLayoutParams(lp);
        return r;
    }

    private boolean isFavorite(Radio.Station st) {
        for (Radio.Station f : favorites) if (f.url.equals(st.url)) return true;
        return false;
    }

    private void toggleFavorite(Radio.Station st) {
        if (isFavorite(st)) {
            for (int i = 0; i < favorites.size(); i++) {
                if (favorites.get(i).url.equals(st.url)) {
                    favorites.remove(i);
                    break;
                }
            }
        } else {
            favorites.add(st);
        }
        saveFavorites();
        showFavorites();
        if (lastResults != null) showResults(lastResults);
    }

    private List<Radio.Station> lastResults;

    private void loadFavorites() {
        favorites.clear();
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("favs", "[]"));
            for (int i = 0; i < a.length(); i++) favorites.add(Radio.Station.fromJson(a.getJSONObject(i)));
        } catch (org.json.JSONException ignored) {
        }
        showFavorites();
    }

    private void saveFavorites() {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (Radio.Station f : favorites) a.put(f.toJson());
        } catch (org.json.JSONException ignored) {
        }
        prefs.edit().putString("favs", a.toString()).apply();
    }

    private void showFavorites() {
        favList.removeAllViews();
        if (favorites.isEmpty()) {
            TextView t = u.text("No favourites yet. Find a station below and tap ☆.", 13, Ui.DIM);
            t.setPadding(u.dp(4), 0, 0, 0);
            favList.addView(t);
            return;
        }
        for (Radio.Station f : favorites) favList.addView(stationRow(f));
    }

    private void showResults(List<Radio.Station> list) {
        lastResults = list;
        resultList.removeAllViews();
        for (Radio.Station st : list) resultList.addView(stationRow(st));
    }

    private String selCountry = null, selTag = null;
    private final Map<String, TextView> countryBtns = new HashMap<>();
    private final Map<String, TextView> tagBtns = new HashMap<>();

    private void updateFilterButtons() {
        for (Map.Entry<String, TextView> e : countryBtns.entrySet())
            u.select(e.getValue(), e.getKey().equals(selCountry == null ? "" : selCountry));
        for (Map.Entry<String, TextView> e : tagBtns.entrySet())
            u.select(e.getValue(), e.getKey().equals(selTag == null ? "" : selTag));
    }

    /** Search with the selected country and style. */
    private void runFilter() {
        Map<String, String> q = new HashMap<>();
        if (selCountry != null) q.put("countrycode", selCountry);
        if (selTag != null) q.put("tag", selTag);
        String title = (selCountry != null ? selCountry : "All countries")
                + " · " + (selTag != null ? selTag : "all styles");
        search(q, title);
    }

    private void search(final Map<String, String> q, final String title) {
        resultTitle.setText(title + " — searching …");
        resultList.removeAllViews();
        net.execute(() -> {
            try {
                final List<Radio.Station> res = radio.search(q);
                ui.post(() -> {
                    resultTitle.setText(title + " — " + res.size() + " stations");
                    showResults(res);
                });
            } catch (IOException e) {
                ui.post(() -> resultTitle.setText(title + " — failed: " + e.getMessage()));
            }
        });
    }

    private static boolean isNetInput(String code) {
        return "38".equals(code) || "44".equals(code) || "45".equals(code);
    }

    private void playRadio(final Radio.Station st) {
        final String ip = prefs.getString("ip", "");
        if (ip.isEmpty() || !rx.isConnected()) {
            Toast.makeText(this, "Not connected to the receiver", Toast.LENGTH_SHORT).show();
            return;
        }
        nowPlaying.setText("Starting " + st.name + " …");
        final boolean wasOn = power[0];
        final String in = input[0];
        net.execute(() -> {
            try {
                if (!wasOn) {
                    rx.send("", "PO");
                    Receiver.pause(7000);
                }
                if (!isNetInput(in) || !radio.playerReady(ip)) {
                    rx.send("44FN");
                    Receiver.pause(5000);
                }
                radio.play(ip, st);
                prefs.edit().putString("lastStation", st.name).apply();
                ui.post(() -> nowPlaying.setText("▶  " + st.name));
            } catch (IOException e) {
                ui.post(() -> {
                    nowPlaying.setText("Could not play " + st.name);
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void stopRadio() {
        final String ip = prefs.getString("ip", "");
        net.execute(() -> {
            try {
                radio.stop(ip);
                ui.post(() -> nowPlaying.setText("Stopped"));
            } catch (IOException e) {
                ui.post(() -> nowPlaying.setText("Stop failed: " + e.getMessage()));
            }
        });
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
            tabIcons[i].setColor(i == p ? Ui.ACCENT : Ui.DIM);
        }
        if (rx.isConnected()) {
            if (p == 0) rx.send("?FL");
            if (p == 3 || p == 5) querySound();
            if (p == 4) rx.send("?FR", "?PR");
        }
    }

    private void querySound() {
        rx.send("?MC", "?TO", "?BA", "?TR", "?IS", "?SPK", "?HO");
        for (Setting st : settings) rx.send(st.query());
        queryLevels();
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
        powerBtn.setColor(!conn ? Ui.DIM : on ? Ui.ACCENT : Ui.RED);
        powerBtn.setRing(!conn ? Ui.BORDER : on ? Ui.ACCENT : Ui.RED, conn);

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
        muteIcon.setColor(mute[zone] ? Ui.RED : Ui.TEXT);
        muteIcon.setRing(mute[zone] ? Ui.RED : Ui.BORDER, mute[zone]);

        frontDisplay.setVisibility(zone == 0 ? View.VISIBLE : View.GONE);
        frontDisplay.setText(display.isEmpty() ? (conn ? " " : "NOT CONNECTED") : display);

        String modeText = mode == null ? "--" : Codes.modeName(mode) != null ? Codes.modeName(mode) : mode;
        homeInfo.setText(conn && !on ? "STANDBY" : "");
        inputTileName.setText(inputName(input[zone]));
        inputTileIcon.setType(input[zone] == null ? "hdmi" : Icons.forInput(input[zone]));
        modeTileName.setText(zone == 0 ? modeText : "main zone only");

        inputTitle.setText(zone == 0 ? "INPUT SELECT — MAIN ZONE"
                : zone == 1 ? "INPUT SELECT — ZONE 2" : "INPUT SELECT — HDZONE");
        prevNextRow.setVisibility(zone == 0 ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, LinearLayout> e : inputButtons.entrySet()) {
            boolean sel = e.getKey().equals(input[zone]);
            e.getValue().setBackground(u.buttonBg(sel));
            inputLabels.get(e.getKey()).setTextColor(sel ? 0xFFFFFFFF : Ui.TEXT);
            inputIcons.get(e.getKey()).setColor(sel ? Ui.ACCENT : Ui.DIM);
        }

        modeNote.setVisibility(zone != 0 ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, TextView> e : modeButtons.entrySet()) {
            u.select(e.getValue(), e.getKey().equals(mode));
        }

        for (int i = 0; i < 6; i++) u.select(mcaccButtons[i], mcacc == i + 1);
        u.select(toneBtn, toneOn);
        toneBtn.setText(toneOn ? "TONE: ON" : "TONE: BYPASS");
        boolean toneOk = Codes.toneAllowed(mode);
        toneBtn.setAlpha(toneOk ? 1f : 0.4f);
        eq.setActive(toneOk && toneOn);
        eq.setValues(bass, treble);
        toneNote.setVisibility(toneOk ? View.GONE : View.VISIBLE);
        u.select(phaseBtn, phaseOn);
        for (String[] ch : CHANNELS) {
            TextView t = levelViews.get(ch[0]);
            t.setText(levels.containsKey(ch[0]) ? levelDb(level(ch[0])) : "--");
        }
        int bal = 0;
        for (String ch : RIGHT) bal += level(ch);
        for (String ch : LEFT) bal -= level(ch);
        // average right-minus-left difference, in dB
        double balDb = bal / 3.0 / 2.0;
        balanceVal.setText(Math.abs(balDb) < 0.01 ? "CENTER"
                : String.format(Locale.US, "%s %.1f dB", balDb > 0 ? "R" : "L", Math.abs(balDb)));
        int fr = 0, rr = 0;
        for (String ch : FRONT) fr += level(ch);
        for (String ch : REAR) rr += level(ch);
        double fadDb = (fr / 3.0 - rr / 4.0) / 2.0;
        faderVal.setText(Math.abs(fadDb) < 0.01 ? "EVEN"
                : String.format(Locale.US, "%s %.1f dB", fadDb > 0 ? "FRONT" : "REAR", Math.abs(fadDb)));
        String date = prefs.getString("ref_M" + mcacc + "_date", null);
        levelNote.setText("Levels are stored by the receiver in MCACC memory"
                + (mcacc > 0 ? " M" + mcacc : "") + ". "
                + (date != null ? "Reference saved " + date + "." : "No reference saved yet."));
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
        inputLabels.clear();
        inputIcons.clear();
        for (Map.Entry<String, String> e : inputNames.entrySet()) {
            final String code = e.getKey();
            LinearLayout t = u.column();
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setPadding(u.dp(4), u.dp(12), u.dp(4), u.dp(10));
            t.setBackground(u.buttonBg(false));
            t.setClickable(true);
            t.setOnClickListener(v -> selectInput(code));
            IconView ic = new IconView(this, Icons.forInput(code), false);
            ic.setColor(Ui.DIM);
            ic.setIconScale(0.95f);
            t.addView(ic, new LinearLayout.LayoutParams(u.dp(32), u.dp(32)));
            TextView label = u.text(e.getValue(), 12, Ui.TEXT);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setPadding(0, u.dp(6), 0, 0);
            t.addView(label);
            inputGrid.addView(t, u.cell());
            inputButtons.put(code, t);
            inputLabels.put(code, label);
            inputIcons.put(code, ic);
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
            showPage(6);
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
            showPage(6);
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
        if (page == 6) showPage(0);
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
            } else if (l.startsWith("CLV") && l.length() >= 8) {
                String ch = l.substring(3, 6);
                int v = Integer.parseInt(l.substring(6).trim());
                levels.put(ch, v);
                if (pendingLevels != null && pendingLevels.containsKey(ch)
                        && pendingLevels.get(ch) == Math.max(26, Math.min(74, v))) {
                    clvTried = true; // set format confirmed
                    pendingLevels = null;
                }
                if (pendingLevels == null && !hasReference() && allLevelsKnown()) saveReference(false);
            } else if ((l.equals("E04") || l.equals("E06")) && pendingLevels != null && !clvTried) {
                // first set failed: try the other number format once
                clvTried = true;
                clv3 = !clv3;
                prefs.edit().putBoolean("clv3", clv3).apply();
                Map<String, Integer> t = pendingLevels;
                pendingLevels = null;
                setLevels(t);
                return;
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
                correctTone(0, bass);
            } else if (l.startsWith("TR") && l.length() >= 4) {
                treble = Integer.parseInt(l.substring(2, 4));
                correctTone(1, treble);
            } else if (l.startsWith("TO")) {
                toneOn = l.equals("TO1");
            } else if (l.startsWith("IS")) {
                phaseOn = !l.equals("IS0");
            } else if (l.startsWith("MC") && l.length() >= 3) {
                int m = l.charAt(2) - '0';
                if (m != mcacc) {
                    mcacc = m;
                    levels.clear();
                    queryLevels();
                }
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
        net.shutdownNow();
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
