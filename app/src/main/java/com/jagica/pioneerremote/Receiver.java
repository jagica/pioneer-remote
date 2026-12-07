package com.jagica.pioneerremote;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** TCP link to the receiver. Callbacks run on the UI thread. */
final class Receiver {

    interface Listener {
        void onConnected(String host, int port);

        void onDisconnected(String reason);

        void onLine(String line);
    }

    private static final int[] PORTS = {8102, 23};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Listener listener;
    private volatile Socket socket;
    private volatile OutputStream out;

    Receiver(Listener listener) {
        this.listener = listener;
    }

    boolean isConnected() {
        return out != null;
    }

    void connect(final String host) {
        io.execute(() -> {
            closeNow();
            for (int port : PORTS) {
                try {
                    Socket s = new Socket();
                    s.connect(new InetSocketAddress(host, port), 3000);
                    s.setTcpNoDelay(true);
                    socket = s;
                    out = s.getOutputStream();
                    startReader(s);
                    final int p = port;
                    ui.post(() -> listener.onConnected(host, p));
                    return;
                } catch (IOException ignored) {
                    // try next port
                }
            }
            ui.post(() -> listener.onDisconnected("No answer from " + host));
        });
    }

    void close() {
        io.execute(this::closeNow);
    }

    void shutdown() {
        close();
        io.shutdown();
    }

    /** Queue commands. "" sends a bare CR (wakes the network module). */
    void send(final String... cmds) {
        if (out == null) return;
        io.execute(() -> {
            for (String c : cmds) write(c);
        });
    }

    /** Queue a pause between commands. */
    void sleep(final long ms) {
        io.execute(() -> pause(ms));
    }

    private void write(String cmd) {
        OutputStream o = out;
        if (o == null) return;
        try {
            o.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII));
            o.flush();
            pause(50); // the receiver drops commands sent too fast
        } catch (IOException e) {
            closeNow();
            ui.post(() -> listener.onDisconnected("Connection lost"));
        }
    }

    private void startReader(final Socket s) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1))) {
                String line;
                while ((line = r.readLine()) != null) {
                    final String l = line.trim();
                    if (!l.isEmpty()) ui.post(() -> listener.onLine(l));
                }
            } catch (IOException ignored) {
                // socket closed
            }
            if (s == socket) {
                closeNow();
                ui.post(() -> listener.onDisconnected("Disconnected"));
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void closeNow() {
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

    static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
