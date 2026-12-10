package com.keithxc.keydeck.deck;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;
import com.keithxc.keydeck.core.DaemonClient;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.core.ViewportPolicy;
import com.keithxc.keydeck.home.HomeBridge;
import com.keithxc.keydeck.keyboard.AsciiKeyMap;
import com.keithxc.keydeck.keyboard.KeyDeckView;
import com.keithxc.keydeck.ui.MainActivity;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Foreground service hosting the persistent Layer-2038 Resting Keyboard Deck.
 * Stays visually flush with the bottom of Display 0 directly beneath KeyDeckImeService (Layer 2011),
 * never steals focus from the upper mode=6 app, and implements Titan 2 scroll + A-Z app shortcuts.
 */
public final class DeckOverlayService extends Service implements KeyDeckView.Listener {
    public static final String ACTION_START = "com.keithxc.keydeck.ACTION_START";
    public static final String ACTION_STOP = "com.keithxc.keydeck.ACTION_STOP";
    public static final String ACTION_RELOAD_CONFIG = "com.keithxc.keydeck.ACTION_RELOAD_CONFIG";
    public static final String ACTION_TOGGLE_FULLSCREEN = "com.keithxc.keydeck.ACTION_TOGGLE_FULLSCREEN";

    private static final String CHANNEL_ID = "keydeck_active";
    private static final int NOTIFICATION_ID = 1001;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private DaemonClient daemonClient;
    private KeyDeckView deckView;
    private TextView restorePill;

    private boolean deckAttached = false;
    private boolean pillAttached = false;
    private boolean destroyed = false;
    private boolean fullscreenOverride = false;
    private boolean daemonAllowlisted = false;
    private boolean daemonRecents = false;
    private boolean isLandscape = false;
    private String currentTopPkg = "";
    private int currentTopTaskId = -1;
    private int displayHeightPx = KeyDeckConfig.DEFAULT_DISPLAY_HEIGHT;
    private int navBarPx = KeyDeckConfig.DEFAULT_NAV_BAR_PX;

    private volatile boolean watcherRunning = false;
    private volatile Socket watcherSocket;
    private Thread watcherThread;

    private final BroadcastReceiver configReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ACTION_RELOAD_CONFIG.equals(intent.getAction())) {
                applyGeometryAndSyncDaemon();
            } else if (ACTION_TOGGLE_FULLSCREEN.equals(intent.getAction())) {
                onToggleFullscreen();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        daemonClient = new DaemonClient();
        refreshDisplayMetrics();
        isLandscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_RELOAD_CONFIG);
        filter.addAction(ACTION_TOGGLE_FULLSCREEN);
        registerReceiver(configReceiver, filter, RECEIVER_NOT_EXPORTED);

        HomeBridge.setOnHomeResumedCallback(() -> {
            if (!isLandscape && KeyDeckConfig.isEnabled(this)) {
                fullscreenOverride = false;
                daemonAllowlisted = false;
                daemonRecents = false;
                if (deckView != null) deckView.cancelPendingInput();
                currentTopPkg = getPackageName();
                syncOverlayVisibility();
            }
        });
        startDaemonWatcher();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            KeyDeckConfig.setEnabled(this, false);
            stopDaemonWatcher();
            daemonClient.setEnabled(false, null);
            removeDeckWindow();
            removeRestorePill();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        startForegroundWithNotification();
        KeyDeckConfig.setEnabled(this, true);
        fullscreenOverride = false;
        applyGeometryAndSyncDaemon();
        startDaemonWatcher();
        syncOverlayVisibility();
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean nowLand = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (nowLand != isLandscape) {
            isLandscape = nowLand;
            syncOverlayVisibility();
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        stopDaemonWatcher();
        HomeBridge.setOnHomeResumedCallback(null);
        try {
            unregisterReceiver(configReceiver);
        } catch (Throwable ignored) {
        }
        removeDeckWindow();
        removeRestorePill();
        if (daemonClient != null) {
            daemonClient.setEnabled(false, null);
            daemonClient.close();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundWithNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(
            CHANNEL_ID, "KeyDeck Active", NotificationManager.IMPORTANCE_LOW
        );
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        Intent stopIntent = new Intent(this, DeckOverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        Notification notif = new Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("KeyDeck v" + KeyDeckConfig.VERSION + " Active")
            .setContentText("Upper viewport confined · Swipe keyboard to scroll")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, "Stop", stopPi).build())
            .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notif);
        }
    }

    private void refreshDisplayMetrics() {
        WindowMetrics metrics = windowManager.getMaximumWindowMetrics();
        Rect bounds = metrics.getBounds();
        displayHeightPx = Math.max(bounds.width(), bounds.height());
        int insetBottom = metrics.getWindowInsets()
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        navBarPx = insetBottom > 0 ? insetBottom : KeyDeckConfig.DEFAULT_NAV_BAR_PX;
    }

    private void applyGeometryAndSyncDaemon() {
        refreshDisplayMetrics();
        int splitY = KeyDeckConfig.computeSplitY(this, displayHeightPx);
        int deckH = KeyDeckConfig.computeDeckHeightPx(this, displayHeightPx);
        daemonClient.setAllowlist(KeyDeckConfig.getEffectiveAllowlistCsv(this));
        daemonClient.setPhysicalMode(KeyDeckConfig.isPhysicalKeyboardMode(this), null);
        daemonClient.setSplitY(splitY, null);
        daemonClient.setEnabled(true, null);

        if (deckView != null && deckAttached) {
            deckView.updateGeometry(deckH, navBarPx);
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) deckView.getLayoutParams();
            lp.height = deckH;
            windowManager.updateViewLayout(deckView, lp);
        }
    }

    private void attachDeckWindow() {
        removeRestorePill();
        if (deckAttached || !Settings.canDrawOverlays(this)) return;
        refreshDisplayMetrics();
        int deckH = KeyDeckConfig.computeDeckHeightPx(this, displayHeightPx);

        deckView = new KeyDeckView(this, KeyDeckView.Mode.RESTING, deckH, navBarPx, this);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            deckH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        );
        lp.gravity = Gravity.BOTTOM | Gravity.START;
        lp.setFitInsetsTypes(0);
        lp.setTitle("KeyDeckRestingDeck");
        windowManager.addView(deckView, lp);
        deckAttached = true;
    }

    private void removeDeckWindow() {
        if (!deckAttached || deckView == null) return;
        deckView.cancelPendingInput();
        try {
            windowManager.removeViewImmediate(deckView);
        } catch (Throwable ignored) {
        }
        deckView = null;
        deckAttached = false;
    }

    private void attachRestorePill() {
        removeDeckWindow();
        if (pillAttached || !Settings.canDrawOverlays(this)) return;

        TextView pill = new TextView(this);
        pill.setText("⌨ DECK");
        pill.setTextColor(0xFF34D399);
        pill.setTextSize(12f);
        pill.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        pill.setPadding(28, 16, 28, 16);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE611141B);
        bg.setCornerRadius(40f);
        bg.setStroke(2, 0xFF34D399);
        pill.setBackground(bg);
        pill.setOnClickListener(v -> {
            if (daemonAllowlisted && !fullscreenOverride && !currentTopPkg.isEmpty()) {
                onLongPressFullscreen();
            } else {
                onToggleFullscreen();
            }
        });
        pill.setOnLongClickListener(v -> {
            onLongPressFullscreen();
            return true;
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.x = 24;
        lp.y = navBarPx + 32;
        lp.setTitle("KeyDeckRestorePill");
        windowManager.addView(pill, lp);
        restorePill = pill;
        pillAttached = true;
    }

    private void removeRestorePill() {
        if (!pillAttached || restorePill == null) return;
        try {
            windowManager.removeViewImmediate(restorePill);
        } catch (Throwable ignored) {
        }
        restorePill = null;
        pillAttached = false;
    }

    // --- KeyDeckView.Listener (Resting mode -> direct HomeBridge or privileged daemon) ---

    @Override
    public void onCommitText(String text) {
        if (text == null || text.isEmpty()) return;
        if (HomeBridge.dispatchChar(text)) {
            return;
        }
        char c = text.charAt(0);
        if (KeyDeckConfig.isPhysicalKeyboardMode(this)) {
            daemonClient.hidChar(c);
            return;
        }
        AsciiKeyMap.Stroke stroke = AsciiKeyMap.fromChar(c);
        if (stroke != null) daemonClient.injectKey(stroke.keyCode, stroke.metaState);
    }

    @Override
    public void onKeyEvent(int keyCode, int metaState) {
        if (HomeBridge.isHomeActive()) {
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                HomeBridge.dispatchEnter();
                return;
            }
            if (keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BACK) {
                HomeBridge.dispatchClear();
                return;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                HomeBridge.dispatchArrow(keyCode);
                return;
            }
            if (keyCode == KeyEvent.KEYCODE_TAB) {
                HomeBridge.dispatchArrow(KeyEvent.KEYCODE_DPAD_RIGHT);
                return;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_HOME) {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
            return;
        }
        if (keyCode != 0) {
            if (KeyDeckConfig.isPhysicalKeyboardMode(this)) {
                daemonClient.hidKey(keyCode, metaState);
            } else {
                daemonClient.injectKey(keyCode, metaState);
            }
        }
    }

    @Override
    public void onDelete() {
        if (HomeBridge.dispatchDelete()) {
            return;
        }
        if (KeyDeckConfig.isPhysicalKeyboardMode(this)) {
            daemonClient.hidKey(KeyEvent.KEYCODE_DEL, 0);
        } else {
            daemonClient.injectKey(KeyEvent.KEYCODE_DEL, 0);
        }
    }

    @Override
    public void onTrackpadScroll(float vDelta, float hDelta) {
        if (HomeBridge.dispatchScroll(vDelta)) {
            return;
        }
        daemonClient.scroll(vDelta, hDelta);
    }

    @Override
    public void onCursorStep(int direction) {
        int code = direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        if (HomeBridge.dispatchArrow(code)) {
            return;
        }
        if (KeyDeckConfig.isPhysicalKeyboardMode(this)) {
            daemonClient.hidKey(code, 0);
        } else {
            daemonClient.injectKey(code, 0);
        }
    }

    @Override
    public void onLetterShortcut(char upperLetter) {
        KeyDeckConfig.ShortcutEntry sc = KeyDeckConfig.getShortcut(upperLetter);
        if (sc == null) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(sc.packageName);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } else if (deckView != null) {
            deckView.showBanner("NOT INSTALLED: " + sc.label.toUpperCase());
        }
    }

    @Override
    public void onToggleFullscreen() {
        final int requestedTask = currentTopTaskId;
        final String requestedPackage = currentTopPkg;
        daemonClient.toggleFullscreen(resp -> mainHandler.post(() -> {
            if (resp == null || !resp.startsWith("OK ") || requestedTask != currentTopTaskId
                    || !requestedPackage.equals(currentTopPkg)) return;
            fullscreenOverride = resp.contains("full=1");
            syncOverlayVisibility();
            if (!fullscreenOverride && deckView != null) {
                deckView.setFullscreenActive(false);
                deckView.showBanner("VIEWPORT RESTORED");
            }
        }));
    }

    @Override
    public void onLongPressFullscreen() {
        String targetPkg = currentTopPkg;
        if (targetPkg == null || targetPkg.isEmpty() || getPackageName().equals(targetPkg)) {
            if (deckView != null) {
                deckView.showBanner("HOLD FULL INSIDE AN APP");
            }
            return;
        }
        boolean nowAllowlisted = KeyDeckConfig.togglePersistentAllowlist(this, targetPkg);
        daemonClient.setAllowlist(KeyDeckConfig.getEffectiveAllowlistCsv(this));
        String shortName = targetPkg.contains(".")
            ? targetPkg.substring(targetPkg.lastIndexOf('.') + 1)
            : targetPkg;
        String msg = nowAllowlisted
            ? ("Always Fullscreen: " + shortName)
            : ("KeyDeck Restored: " + shortName);
        mainHandler.post(() -> {
            if (deckView != null && !nowAllowlisted) {
                deckView.showBanner(msg.toUpperCase());
            } else {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void syncOverlayVisibility() {
        if (destroyed) return;
        ViewportPolicy.OverlayMode mode = ViewportPolicy.overlayMode(KeyDeckConfig.isEnabled(this),
            Settings.canDrawOverlays(this), isLandscape,
            daemonRecents ? ViewportPolicy.TaskKind.RECENTS : ViewportPolicy.TaskKind.APP,
            fullscreenOverride, daemonAllowlisted, KeyDeckConfig.isHardHiddenPackage(currentTopPkg));
        if (mode == ViewportPolicy.OverlayMode.HIDDEN) {
            removeDeckWindow();
            removeRestorePill();
        } else if (mode == ViewportPolicy.OverlayMode.RESTORE_PILL) {
            attachRestorePill();
        } else {
            attachDeckWindow();
        }
    }

    private void startDaemonWatcher() {
        if (watcherRunning) return;
        watcherRunning = true;
        watcherThread = new Thread(this::watcherLoop, "KeyDeckDaemonWatcher");
        watcherThread.setDaemon(true);
        watcherThread.start();
    }

    private void stopDaemonWatcher() {
        watcherRunning = false;
        Socket s = watcherSocket;
        watcherSocket = null;
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void watcherLoop() {
        while (watcherRunning) {
            try (Socket s = new Socket()) {
                watcherSocket = s;
                s.setTcpNoDelay(true);
                s.connect(new InetSocketAddress(KeyDeckConfig.DAEMON_HOST, KeyDeckConfig.DAEMON_PORT), 500);
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                out.write("WATCH\n");
                out.flush();
                String line;
                while (watcherRunning && (line = in.readLine()) != null) {
                    if (line.startsWith("EVENT ")) {
                        handleDaemonEvent(line);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                watcherSocket = null;
            }
            if (watcherRunning) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ie) {
                    break;
                }
            }
        }
    }

    private void handleDaemonEvent(String line) {
        boolean full = line.contains("full=1");
        boolean allow = line.contains("allow=1");
        boolean recents = line.contains("recents=1");
        boolean land = line.contains("land=1");
        int taskId = -1;
        for (String part : line.split(" ")) {
            if (part.startsWith("task=")) {
                try { taskId = Integer.parseInt(part.substring(5)); } catch (NumberFormatException ignored) {}
            }
        }
        String pkg = "";
        int idx = line.indexOf("pkg=");
        if (idx >= 0) {
            pkg = line.substring(idx + 4).trim();
        }
        final String finalPkg = pkg;
        final int finalTaskId = taskId;
        mainHandler.post(() -> {
            if (deckView != null && (finalTaskId != currentTopTaskId || !finalPkg.equals(currentTopPkg))) {
                deckView.cancelPendingInput();
            }
            currentTopTaskId = finalTaskId;
            fullscreenOverride = full;
            daemonAllowlisted = allow;
            daemonRecents = recents;
            isLandscape = land;
            currentTopPkg = finalPkg;
            syncOverlayVisibility();
        });
    }

    @Override
    public void onSwitchIme() {
        if (KeyDeckConfig.isPhysicalKeyboardMode(this)) {
            daemonClient.hidLangSwitch();
            return;
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showInputMethodPicker();
        }
    }

}
