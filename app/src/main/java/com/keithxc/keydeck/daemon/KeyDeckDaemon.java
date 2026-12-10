package com.keithxc.keydeck.daemon;

import android.os.Looper;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.core.ViewportPolicy;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Privileged uid=2000 daemon launched via app_process (ADB / Shizuku-compatible).
 * Owns ViewportController (mode=6 bounds + ITaskStackListener) and InputInjector
 * (key events + SOURCE_MOUSE ACTION_SCROLL for Titan 2 keyboard trackpad scrolling).
 */
public final class KeyDeckDaemon {
    private final ViewportController viewport;
    private final InputInjector injector;
    private final UhidKeyboard uhidKeyboard = new UhidKeyboard();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final java.util.concurrent.ExecutorService imeSettingsExecutor =
        Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "KeyDeckImeToggle");
            t.setDaemon(true);
            return t;
        });
    private final CopyOnWriteArrayList<BufferedWriter> watchers = new CopyOnWriteArrayList<>();
    private final AtomicBoolean running = new AtomicBoolean(true);

    private volatile ScheduledFuture<?> pendingReconcile;
    private volatile ServerSocket serverSocket;
    private volatile String originalImeId = "";
    private volatile String originalHomePkg = "";
    private volatile boolean physicalMode = true;
    private volatile int desiredShowSoftIme = -1;
    private volatile int appliedShowSoftIme = -1;

    private KeyDeckDaemon() throws Exception {
        this.viewport = new ViewportController();
        this.injector = new InputInjector();
        this.originalImeId = readDefaultIme();
        this.originalHomePkg = readDefaultHome();
    }

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        KeyDeckDaemon daemon = new KeyDeckDaemon();
        daemon.run(args);
    }

    private void run(String[] args) throws Exception {
        boolean startEnabled = false;
        int initialSplitY = 2090;
        for (int i = 0; i < args.length; i++) {
            if ("--enabled".equals(args[i])) {
                startEnabled = true;
            } else if ("--no-physical".equals(args[i])) {
                physicalMode = false;
            } else if ("--split-y".equals(args[i]) && i + 1 < args.length) {
                initialSplitY = Integer.parseInt(args[++i]);
            }
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running.set(false);
            uhidKeyboard.close();
            restoreShowSoftImeSync();
            viewport.unregisterTaskListener();
            viewport.restoreAllTasks();
            closeServer();
        }));

        viewport.setSplitY(initialSplitY);
        viewport.setStateListener(this::onViewportStateChanged);
        viewport.registerTaskListener(this::scheduleReconcile);
        ensureResizableSettings();
        if (startEnabled) {
            viewport.setEnabled(true);
            syncUhidState(true);
        }

        // Lightweight safety reconcile for rotation & delayed activity transitions
        scheduler.scheduleAtFixedRate(() -> {
            if (running.get() && viewport.isEnabled()) {
                viewport.reconcileForegroundTask();
            }
        }, 500, 600, TimeUnit.MILLISECONDS);

        serverSocket = new ServerSocket(
            KeyDeckConfig.DAEMON_PORT, 16, InetAddress.getByName(KeyDeckConfig.DAEMON_HOST)
        );
        serverSocket.setReuseAddress(true);
        System.out.println("KeyDeckDaemon v" + KeyDeckConfig.VERSION
            + " listening on " + KeyDeckConfig.DAEMON_HOST + ":" + KeyDeckConfig.DAEMON_PORT
            + " display=" + viewport.getDisplayWidth() + "x" + viewport.getDisplayHeight()
            + " uhid=" + (uhidKeyboard.isOpen() ? 1 : 0)
            + " origIme=" + originalImeId
            + " origHome=" + originalHomePkg);

        while (running.get()) {
            try {
                Socket client = serverSocket.accept();
                client.setTcpNoDelay(true);
                Thread handler = new Thread(() -> handleClient(client), "KeyDeckClient");
                handler.setDaemon(true);
                handler.start();
            } catch (Throwable t) {
                if (running.get()) {
                    System.err.println("KeyDeckDaemon accept error: " + t);
                }
            }
        }

        uhidKeyboard.close();
        restoreShowSoftImeSync();
        viewport.unregisterTaskListener();
        viewport.restoreAllTasks();
        scheduler.shutdownNow();
        imeSettingsExecutor.shutdownNow();
    }

    private void syncUhidState(boolean shouldBeActive) {
        appliedShowSoftIme = -1;
        syncPhysicalImeHandoff(shouldBeActive);
    }

    private void onViewportStateChanged() {
        syncPhysicalImeHandoff(viewport.isEnabled());
        broadcastState();
    }

    private void syncPhysicalImeHandoff(boolean enabledNow) {
        boolean attachUhid = ViewportPolicy.shouldAttachUhid(
            enabledNow,
            physicalMode,
            viewport.isAllowlistedForeground(),
            viewport.isFullscreenOverride(),
            viewport.isLandscape()
        );
        if (attachUhid) {
            uhidKeyboard.open();
        } else {
            uhidKeyboard.close();
        }
        boolean showSoftIme = !attachUhid || !uhidKeyboard.isOpen();
        int target = showSoftIme ? 1 : 0;
        desiredShowSoftIme = target;
        if (target == appliedShowSoftIme) return;
        imeSettingsExecutor.execute(() -> {
            int latest = desiredShowSoftIme;
            if (latest < 0 || latest == appliedShowSoftIme) return;
            try {
                runShell("settings", "put", "secure", "show_ime_with_hard_keyboard", String.valueOf(latest));
                appliedShowSoftIme = latest;
            } catch (Throwable ignored) {
            }
        });
    }

    private void restoreShowSoftImeSync() {
        desiredShowSoftIme = 1;
        if (appliedShowSoftIme == 1) return;
        try {
            runShell("settings", "put", "secure", "show_ime_with_hard_keyboard", "1");
            appliedShowSoftIme = 1;
        } catch (Throwable ignored) {
        }
    }

    private void scheduleReconcile() {
        ScheduledFuture<?> prev = pendingReconcile;
        if (prev != null) {
            prev.cancel(false);
        }
        pendingReconcile = scheduler.schedule(viewport::reconcileForegroundTask, 18, TimeUnit.MILLISECONDS);
    }

    private void handleClient(Socket client) {
        try (Socket s = client;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (running.get() && (line = in.readLine()) != null) {
                String trimmed = line.trim();
                if ("WATCH".equals(trimmed)) {
                    runWatcherLoop(in, out);
                    break;
                }
                String response = dispatch(trimmed);
                out.write(response);
                out.write('\n');
                out.flush();
                if ("OK bye".equals(response)) {
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void runWatcherLoop(BufferedReader in, BufferedWriter out) {
        watchers.add(out);
        try {
            synchronized (out) {
                out.write(viewport.buildEventLine());
                out.write('\n');
                out.flush();
            }
            while (running.get() && in.readLine() != null) {
                // Keep socket alive until client disconnects
            }
        } catch (Throwable ignored) {
        } finally {
            watchers.remove(out);
        }
    }

    private void broadcastState() {
        if (watchers.isEmpty()) return;
        String event = viewport.buildEventLine();
        for (BufferedWriter out : watchers) {
            try {
                synchronized (out) {
                    out.write(event);
                    out.write('\n');
                    out.flush();
                }
            } catch (Throwable t) {
                watchers.remove(out);
            }
        }
    }

    private void ensureResizableSettings() {
        try {
            runShell("settings", "put", "global", "force_resizable_activities", "1");
            runShell("settings", "put", "global", "enable_non_resizable_multi_window", "1");
        } catch (Throwable ignored) {
        }
    }

    private String dispatch(String cmd) {
        if (cmd.isEmpty()) return "OK";
        String[] parts = cmd.split("\\s+");
        String op = parts[0];

        try {
            switch (op) {
                case "PING":
                    return "OK pong v=" + KeyDeckConfig.VERSION;
                case "STATUS":
                    return "OK enabled=" + (viewport.isEnabled() ? 1 : 0)
                        + " uhid=" + (uhidKeyboard.isOpen() ? 1 : 0)
                        + " splitY=" + viewport.getSplitY()
                        + " w=" + viewport.getDisplayWidth()
                        + " h=" + viewport.getDisplayHeight()
                        + " full=" + (viewport.isFullscreenOverride() ? 1 : 0)
                        + " allow=" + (viewport.isAllowlistedForeground() ? 1 : 0)
                        + " hideDeck=" + (viewport.shouldHideDeck() ? 1 : 0)
                        + " softIme=" + (desiredShowSoftIme >= 0 ? desiredShowSoftIme : 0)
                        + " land=" + (viewport.isLandscape() ? 1 : 0)
                        + " taskId=" + viewport.getLastTopTaskId()
                        + " pkg=" + viewport.getLastTopPackage();
                case "SET_ENABLED": {
                    boolean en = parts.length > 1 && "1".equals(parts[1]);
                    viewport.setEnabled(en);
                    syncUhidState(en);
                    return "OK enabled=" + (en ? 1 : 0) + " uhid=" + (uhidKeyboard.isOpen() ? 1 : 0);
                }
                case "SET_PHYSICAL_MODE": {
                    physicalMode = parts.length > 1 && "1".equals(parts[1]);
                    syncUhidState(viewport.isEnabled());
                    return "OK physical=" + (physicalMode ? 1 : 0) + " uhid=" + (uhidKeyboard.isOpen() ? 1 : 0);
                }
                case "SET_SPLIT_Y": {
                    if (parts.length < 2) return "ERR missing_split_y";
                    viewport.setSplitY(Integer.parseInt(parts[1]));
                    return "OK splitY=" + viewport.getSplitY();
                }
                case "TOGGLE_FULLSCREEN": {
                    boolean nowFull = viewport.toggleFullscreenCurrent();
                    return "OK full=" + (nowFull ? 1 : 0);
                }
                case "SET_ALLOWLIST": {
                    String csv = cmd.length() > op.length() ? cmd.substring(op.length()).trim() : "";
                    viewport.setAllowlistCsv(csv);
                    return "OK";
                }
                case "INJECT_KEY": {
                    if (parts.length < 2) return "ERR missing_key";
                    int keyCode = Integer.parseInt(parts[1]);
                    int meta = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
                    boolean ok = injector.injectKey(keyCode, meta);
                    return ok ? "OK" : "ERR inject_key";
                }
                case "HID_KEY": {
                    if (parts.length < 2) return "ERR missing_key";
                    int keyCode = Integer.parseInt(parts[1]);
                    int meta = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
                    if (uhidKeyboard.isOpen()) {
                        HidKeyMap.HidStroke stroke = HidKeyMap.fromKeyCode(keyCode, meta);
                        if (stroke != null) {
                            return uhidKeyboard.tapStroke(stroke) ? "OK" : "ERR hid_key";
                        }
                    }
                    return injector.injectKey(keyCode, meta) ? "OK" : "ERR inject_key";
                }
                case "HID_CHAR": {
                    if (parts.length < 2) return "ERR missing_char";
                    char ch = (char) Integer.parseInt(parts[1]);
                    if (uhidKeyboard.isOpen()) {
                        HidKeyMap.HidStroke stroke = HidKeyMap.fromChar(ch);
                        if (stroke != null) {
                            return uhidKeyboard.tapStroke(stroke) ? "OK" : "ERR hid_char";
                        }
                    }
                    return "ERR unmapped_char";
                }
                case "HID_LANG_SWITCH": {
                    if (uhidKeyboard.isOpen()) {
                        boolean ok = uhidKeyboard.tapStroke(
                            new HidKeyMap.HidStroke(HidKeyMap.MOD_LSHIFT, 0x2C)
                        );
                        return ok ? "OK" : "ERR hid_lang";
                    }
                    return injector.injectKey(android.view.KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0) ? "OK" : "ERR lang";
                }
                case "SCROLL": {
                    if (parts.length < 3) return "ERR missing_scroll";
                    float v = Float.parseFloat(parts[1]);
                    float h = Float.parseFloat(parts[2]);
                    float cx = viewport.getDisplayWidth() * 0.5f;
                    float cy = viewport.getSplitY() * 0.65f;
                    boolean ok = injector.injectScroll(cx, cy, v, h);
                    return ok ? "OK" : "ERR inject_scroll";
                }
                case "SET_IME": {
                    if (parts.length < 2) return "ERR missing_ime";
                    String target = parts[1];
                    runShell("ime", "enable", target);
                    runShell("ime", "set", target);
                    return "OK ime=" + target;
                }
                case "RESTORE_IME": {
                    if (!originalImeId.isEmpty() && !KeyDeckConfig.IME_ID.equals(originalImeId)) {
                        runShell("ime", "set", originalImeId);
                        return "OK ime=" + originalImeId;
                    }
                    return "OK ime=unchanged";
                }
                case "SET_HOME": {
                    if (parts.length < 2) return "ERR missing_home";
                    String pkg = parts[1];
                    runShell("cmd", "role", "add-role-holder", "--user", "0", "android.app.role.HOME", pkg);
                    return "OK home=" + pkg;
                }
                case "RESTORE_HOME": {
                    if (!originalHomePkg.isEmpty() && !"com.keithxc.keydeck".equals(originalHomePkg)) {
                        runShell("cmd", "role", "add-role-holder", "--user", "0", "android.app.role.HOME", originalHomePkg);
                        return "OK home=" + originalHomePkg;
                    }
                    return "OK home=unchanged";
                }
                case "SHUTDOWN": {
                    running.set(false);
                    uhidKeyboard.close();
                    restoreShowSoftImeSync();
                    viewport.unregisterTaskListener();
                    viewport.restoreAllTasks();
                    closeServer();
                    return "OK bye";
                }
                default:
                    return "ERR unknown_cmd";
            }
        } catch (Throwable t) {
            return "ERR " + t.getClass().getSimpleName() + ":" + t.getMessage();
        }
    }

    private void closeServer() {
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static final String ORIG_IME_FILE = "/data/local/tmp/keydeck_orig_ime";
    private static final String FALLBACK_IME = "com.google.android.inputmethod.latin/com.google.android.inputmethod.latin.LatinIME";
    private static final String ORIG_HOME_FILE = "/data/local/tmp/keydeck_orig_home";
    private static final String FALLBACK_HOME = "bitpit.launcher";

    private static String readDefaultHome() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{
                "cmd", "role", "get-role-holders", "--user", "0", "android.app.role.HOME"
            });
            String current;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String s = br.readLine();
                p.waitFor();
                current = s != null ? s.trim() : "";
            }
            if (!current.isEmpty() && !"com.keithxc.keydeck".equals(current)) {
                try (java.io.FileWriter fw = new java.io.FileWriter(ORIG_HOME_FILE)) {
                    fw.write(current);
                } catch (Throwable ignored) {
                }
                return current;
            }
            java.io.File f = new java.io.File(ORIG_HOME_FILE);
            if (f.exists()) {
                try (BufferedReader br = new BufferedReader(new java.io.FileReader(f))) {
                    String saved = br.readLine();
                    if (saved != null && !saved.trim().isEmpty() && !"com.keithxc.keydeck".equals(saved.trim())) {
                        return saved.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return FALLBACK_HOME;
    }

    private static String readDefaultIme() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"settings", "get", "secure", "default_input_method"});
            String current;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String s = br.readLine();
                p.waitFor();
                current = s != null ? s.trim() : "";
            }
            if (!current.isEmpty() && !KeyDeckConfig.IME_ID.equals(current)) {
                try (java.io.FileWriter fw = new java.io.FileWriter(ORIG_IME_FILE)) {
                    fw.write(current);
                } catch (Throwable ignored) {
                }
                return current;
            }
            java.io.File f = new java.io.File(ORIG_IME_FILE);
            if (f.exists()) {
                try (BufferedReader br = new BufferedReader(new java.io.FileReader(f))) {
                    String saved = br.readLine();
                    if (saved != null && !saved.trim().isEmpty() && !KeyDeckConfig.IME_ID.equals(saved.trim())) {
                        return saved.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return FALLBACK_IME;
    }

    private static void runShell(String... cmd) throws Exception {
        Process p = Runtime.getRuntime().exec(cmd);
        p.waitFor();
    }
}
