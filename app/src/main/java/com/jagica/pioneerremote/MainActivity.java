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
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Remote control for Pioneer network AV receivers (2010-2015, e.g. VSX-1123).
 * Protocol: plain ASCII commands ending with CR, over TCP port 8102 (or 23).
 */
public class MainActivity extends Activity {

    private static final int[] PORTS = {8102, 23};

    /** Input codes asked to the receiver for their names (?RGBxx). */
    private static final String[] INPUT_CODES = {
            "00", "01", "02", "03", "04", "05", "06", "10", "12", "13", "14", "15",
            "17", "19", "20", "21", "22", "23", "24", "25", "26", "27", "31", "33",
            "38", "40", "41", "44", "45", "46", "47", "48", "49", "53"};

    /** Used only if the receiver does not return input names. */
    private static final Map<String, String> DEFAULT_INPUTS = new TreeMap<>();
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

    private static final String[][] MODES = {
            {"Stereo", "0009SR"}, {"Auto surround", "0006SR"}, {"ALC", "0151SR"},
            {"Direct", "0007SR"}, {"Pure Direct", "0008SR"}, {"Mode ▶", "0010SR"}};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExecutorService io;
    private volatile Socket socket;
    private volatile OutputStream out;
    private SharedPreferences prefs;

    private EditText ipField;
    private TextView status, volumeText, infoText;
    private SeekBar volBar;
    private GridLayout inputGrid;

    private boolean dragging = false;
    private boolean powerOn = false;
    private boolean muted = false;
    private String currentInput = null;
    private final Map<String, String> inputNames = new TreeMap<>();
    private final Map<String, Button> inputButtons = new HashMap<>();

    // ---------------------------------------------------------------- UI

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        io = Executors.newSingleThreadExecutor();
        prefs = getSharedPreferences("cfg", MODE_PRIVATE);

        final int pad = dp(12);
        ScrollView scroll = new ScrollView(this);
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, ins) -> {
            root.setPadding(pad, pad + ins.getSystemWindowInsetTop(),
                    pad, pad + ins.getSystemWindowInsetBottom());
            return ins;
        });

        TextView title = text("Pioneer Remote", 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        // Connection row
        ipField = new EditText(this);
        ipField.setHint("Receiver IP, e.g. 192.168.1.50");
        ipField.setInputType(InputType.TYPE_CLASS_PHONE);
        ipField.setSingleLine(true);
        ipField.setText(prefs.getString("ip", ""));
        LinearLayout ipRow = new LinearLayout(this);
        ipRow.addView(ipField, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        ipRow.addView(button("Connect", v -> connect()), weight(1f));
        ipRow.addView(button("Scan", v -> scan()), weight(1f));
        root.addView(ipRow);

        status = text("Not connected", 14);
        root.addView(status);

        // Display
        volumeText = text("Volume: --", 30);
        volumeText.setGravity(Gravity.CENTER);
        volumeText.setPadding(0, dp(12), 0, 0);
        root.addView(volumeText);
        infoText = text("", 16);
        infoText.setGravity(Gravity.CENTER);
        root.addView(infoText);

        // Power
        root.addView(row(
                button("Power ON", v -> powerOnCmd()),
                button("Power OFF", v -> send("PF"))));

        // Volume
        root.addView(row(
                button("Vol −", v -> send("VD")),
                button("Mute", v -> send(muted ? "MF" : "MO")),
                button("Vol +", v -> send("VU"))));

        volBar = new SeekBar(this);
        volBar.setMax(185);
        volBar.setPadding(dp(16), dp(16), dp(16), dp(16));
        volBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) volumeText.setText("Volume: " + db(p));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                send(String.format(Locale.US, "%03dVL", s.getProgress()));
            }
        });
        root.addView(volBar);

        // Inputs
        root.addView(section("Input"));
        root.addView(row(
                button("◀ Previous", v -> send("FD")),
                button("Next ▶", v -> send("FU"))));
        inputGrid = new GridLayout(this);
        inputGrid.setColumnCount(3);
        root.addView(inputGrid);

        // Listening modes
        root.addView(section("Listening mode"));
        GridLayout modeGrid = new GridLayout(this);
        modeGrid.setColumnCount(3);
        for (String[] m : MODES) {
            final String cmd = m[1];
            modeGrid.addView(button(m[0], v -> send(cmd)), gridParams());
        }
        root.addView(modeGrid);

        TextView hint = text("Tip: on the receiver, set Network Standby to ON, "
                + "otherwise Power ON over Wi-Fi does not work.", 12);
        hint.setPadding(0, dp(16), 0, 0);
        root.addView(hint);

        setContentView(scroll);
        updateInfo();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (socket == null && !ipField.getText().toString().trim().isEmpty()) connect();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Free the receiver's connection slot while the app is in the background.
        io.execute(this::closeSocket);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, 16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) r.addView(v, weight(1f));
        return r;
    }

    private GridLayout.LayoutParams gridParams() {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        return lp;
    }

    private void setStatus(String s) {
        status.setText(s);
    }

    private static String db(int v) {
        if (v <= 0) return "min";
        return String.format(Locale.US, "%.1f dB", (v - 161) / 2.0);
    }

    private void updateInfo() {
        String in = currentInput == null ? "--"
                : inputNames.containsKey(currentInput) ? inputNames.get(currentInput) : currentInput;
        infoText.setText("Power: " + (powerOn ? "ON" : "standby")
                + "    Mute: " + (muted ? "ON" : "off")
                + "\nInput: " + in);
        for (Map.Entry<String, Button> e : inputButtons.entrySet()) {
            boolean sel = e.getKey().equals(currentInput);
            e.getValue().setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            e.getValue().setAlpha(sel ? 1f : 0.65f);
        }
    }

    private void rebuildInputs() {
        inputGrid.removeAllViews();
        inputButtons.clear();
        for (Map.Entry<String, String> e : inputNames.entrySet()) {
            final String code = e.getKey();
            Button b = button(e.getValue(), v -> send(code + "FN"));
            inputGrid.addView(b, gridParams());
            inputButtons.put(code, b);
        }
        updateInfo();
    }

    // ---------------------------------------------------------- Network

    private void connect() {
        final String ip = ipField.getText().toString().trim();
        if (ip.isEmpty()) {
            setStatus("Enter the receiver IP, or tap Scan.");
            return;
        }
        prefs.edit().putString("ip", ip).apply();
        setStatus("Connecting to " + ip + " …");
        io.execute(() -> {
            closeSocket();
            for (int port : PORTS) {
                try {
                    Socket s = new Socket();
                    s.connect(new InetSocketAddress(ip, port), 3000);
                    s.setTcpNoDelay(true);
                    socket = s;
                    out = s.getOutputStream();
                    startReader(s);
                    final int p = port;
                    ui.post(() -> setStatus("Connected to " + ip + ":" + p));
                    write("?P");
                    write("?V");
                    write("?M");
                    write("?F");
                    if (inputNames.isEmpty()) queryInputNames();
                    return;
                } catch (IOException ignored) {
                    // try next port
                }
            }
            ui.post(() -> setStatus("No answer from " + ip
                    + ". Check the IP and that phone and receiver are on the same Wi-Fi."));
        });
    }

    /** Runs on the io thread. */
    private void queryInputNames() {
        for (String code : INPUT_CODES) write("?RGB" + code);
        ui.postDelayed(() -> {
            if (inputNames.isEmpty()) inputNames.putAll(DEFAULT_INPUTS);
            rebuildInputs();
        }, 2000);
    }

    private void startReader(final Socket s) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1))) {
                String line;
                while ((line = r.readLine()) != null) {
                    final String l = line.trim();
                    if (!l.isEmpty()) ui.post(() -> handle(l));
                }
            } catch (IOException ignored) {
                // socket closed
            }
            if (s == socket) ui.post(() -> setStatus("Disconnected. Tap Connect."));
        });
        t.setDaemon(true);
        t.start();
    }

    /** Parses one line sent by the receiver. Runs on the UI thread. */
    private void handle(String l) {
        try {
            if (l.startsWith("PWR")) {
                powerOn = l.equals("PWR0");
            } else if (l.startsWith("VOL") && l.length() >= 6) {
                int v = Integer.parseInt(l.substring(3, 6));
                volumeText.setText("Volume: " + db(v));
                if (!dragging) volBar.setProgress(v);
            } else if (l.startsWith("MUT")) {
                muted = l.equals("MUT0");
            } else if (l.startsWith("FN") && l.length() >= 4) {
                currentInput = l.substring(2, 4);
            } else if (l.startsWith("RGB") && l.length() > 6) {
                inputNames.put(l.substring(3, 5), l.substring(6).trim());
                rebuildInputs();
                return;
            } else {
                return; // R, E04, E06 and other lines: ignored
            }
            updateInfo();
        } catch (RuntimeException ignored) {
            // malformed line
        }
    }

    private void send(final String cmd) {
        if (out == null) {
            setStatus("Not connected. Tap Connect.");
            return;
        }
        io.execute(() -> write(cmd));
    }

    private void powerOnCmd() {
        if (out == null) {
            setStatus("Not connected. Tap Connect.");
            return;
        }
        io.execute(() -> {
            write("");   // a first CR wakes the receiver's network module
            pause(200);
            write("PO");
            pause(1500);
            write("?P");
            write("?V");
            write("?F");
        });
    }

    /** Runs on the io thread only. */
    private void write(String cmd) {
        OutputStream o = out;
        if (o == null) return;
        try {
            o.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII));
            o.flush();
            pause(50); // the receiver drops commands sent too fast
        } catch (IOException e) {
            closeSocket();
            ui.post(() -> setStatus("Connection lost. Tap Connect."));
        }
    }

    private void closeSocket() {
        Socket s = socket;
        socket = null;
        out = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------- Scan

    private void scan() {
        setStatus("Scanning your Wi-Fi for the receiver …");
        new Thread(() -> {
            final String prefix = localPrefix();
            if (prefix == null) {
                ui.post(() -> setStatus("No Wi-Fi network found."));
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
                    setStatus("No receiver found on " + prefix + "x. Is it on, with Network Standby ON?");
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

    /** Returns e.g. "192.168.1." for the phone's current network. */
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
