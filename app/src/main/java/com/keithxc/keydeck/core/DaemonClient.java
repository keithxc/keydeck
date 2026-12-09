package com.keithxc.keydeck.core;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Low-latency loopback IPC client communicating with KeyDeckDaemon (uid=2000).
 * Keeps a persistent stream socket on a dedicated worker thread for 120Hz trackpad scrolling
 * and instant key injection without blocking the UI thread.
 */
public final class DaemonClient {
    public interface ResponseCallback {
        void onResult(String response);
    }

    private static final int CONNECT_TIMEOUT_MS = 350;
    private static final int READ_TIMEOUT_MS = 1000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "KeyDeckDaemonClient");
        t.setDaemon(true);
        return t;
    });

    private Socket socket;
    private BufferedWriter writer;
    private BufferedReader reader;

    public void sendAsync(String command) {
        sendAsync(command, null);
    }

    public void sendAsync(String command, ResponseCallback callback) {
        executor.execute(() -> {
            String resp = sendSyncInternal(command);
            if (callback != null) {
                callback.onResult(resp);
            }
        });
    }

    public void setEnabled(boolean enabled, ResponseCallback callback) {
        sendAsync("SET_ENABLED " + (enabled ? "1" : "0"), callback);
    }

    public void setSplitY(int splitY, ResponseCallback callback) {
        sendAsync("SET_SPLIT_Y " + splitY, callback);
    }

    public void toggleFullscreen(ResponseCallback callback) {
        sendAsync("TOGGLE_FULLSCREEN", callback);
    }

    public void setAllowlist(String csv) {
        sendAsync("SET_ALLOWLIST " + csv);
    }

    public void injectKey(int keyCode, int metaState) {
        sendAsync("INJECT_KEY " + keyCode + " " + metaState);
    }

    public void hidKey(int keyCode, int metaState) {
        sendAsync("HID_KEY " + keyCode + " " + metaState);
    }

    public void hidChar(char ch) {
        sendAsync("HID_CHAR " + (int) ch);
    }

    public void hidLangSwitch() {
        sendAsync("HID_LANG_SWITCH");
    }

    public void setPhysicalMode(boolean enabled, ResponseCallback callback) {
        sendAsync("SET_PHYSICAL_MODE " + (enabled ? "1" : "0"), callback);
    }

    public void scroll(float vDelta, float hDelta) {
        String cmd = String.format(Locale.US, "SCROLL %.3f %.3f", vDelta, hDelta);
        sendAsync(cmd);
    }

    public void getStatus(ResponseCallback callback) {
        sendAsync("STATUS", callback);
    }

    public void setIme(String imeId, ResponseCallback callback) {
        sendAsync("SET_IME " + imeId, callback);
    }

    public void restoreIme(ResponseCallback callback) {
        sendAsync("RESTORE_IME", callback);
    }

    public void setHome(String packageName, ResponseCallback callback) {
        sendAsync("SET_HOME " + packageName, callback);
    }

    public void restoreHome(ResponseCallback callback) {
        sendAsync("RESTORE_HOME", callback);
    }

    public void close() {
        executor.execute(this::closeSocket);
        executor.shutdown();
    }

    private synchronized String sendSyncInternal(String command) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ensureConnected();
                writer.write(command);
                writer.write('\n');
                writer.flush();
                String line = reader.readLine();
                if (line != null) {
                    return line;
                }
                closeSocket();
            } catch (Throwable t) {
                closeSocket();
            }
        }
        return "ERR disconnected";
    }

    private void ensureConnected() throws Exception {
        if (socket != null && socket.isConnected() && !socket.isClosed()) {
            return;
        }
        closeSocket();
        Socket s = new Socket();
        s.setTcpNoDelay(true);
        s.connect(new InetSocketAddress(KeyDeckConfig.DAEMON_HOST, KeyDeckConfig.DAEMON_PORT), CONNECT_TIMEOUT_MS);
        s.setSoTimeout(READ_TIMEOUT_MS);
        socket = s;
        writer = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
        reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
    }

    private void closeSocket() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (Throwable ignored) {
        }
        socket = null;
        writer = null;
        reader = null;
    }
}
