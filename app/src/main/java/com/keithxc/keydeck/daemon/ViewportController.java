package com.keithxc.keydeck.daemon;

import android.content.ComponentName;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import com.keithxc.keydeck.core.KeyDeckConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Display-0 native WINDOWING_MODE_MULTI_WINDOW (6) upper-viewport bounds via
 * IWindowOrganizerController and listens to task transitions via ITaskStackListener.
 */
final class ViewportController {
    private static final int WINDOWING_MODE_FULLSCREEN = 1;
    private static final int WINDOWING_MODE_MULTI_WINDOW = 6;

    private final Object atm;
    private final Object wm;
    private final Object woc;
    private final Class<?> wctClass;
    private final Method applyTx;
    private final Method setWmMode;
    private final Method setBounds;
    private final Method getFocusedRootTaskInfo;
    private final Method getTaskBounds;
    private final Method getAllRootTaskInfosOnDisplay;
    private final Method getDefaultDisplayRotation;

    private final Map<Integer, Object> managedTaskTokens = new ConcurrentHashMap<>();
    private final Set<String> allowlist = Collections.synchronizedSet(new HashSet<>());

    private volatile boolean enabled = false;
    private volatile int displayWidth = 1440;
    private volatile int displayHeight = 3120;
    private volatile int splitY = 2120;
    private volatile int fullscreenOverrideTaskId = -1;
    private volatile String lastTopPackage = "";
    private volatile int lastTopTaskId = -1;
    private volatile boolean lastLandscape = false;

    private Object registeredListener;

    ViewportController() throws Exception {
        Class<?> smClass = Class.forName("android.os.ServiceManager");
        IBinder atmBinder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, "activity_task");
        IBinder wmBinder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, "window");

        this.atm = Class.forName("android.app.IActivityTaskManager$Stub")
            .getMethod("asInterface", IBinder.class).invoke(null, atmBinder);
        this.wm = Class.forName("android.view.IWindowManager$Stub")
            .getMethod("asInterface", IBinder.class).invoke(null, wmBinder);
        this.woc = atm.getClass().getMethod("getWindowOrganizerController").invoke(atm);

        this.wctClass = Class.forName("android.window.WindowContainerTransaction");
        Class<?> tokenClass = Class.forName("android.window.WindowContainerToken");
        this.applyTx = woc.getClass().getMethod("applyTransaction", wctClass);
        this.setWmMode = wctClass.getMethod("setWindowingMode", tokenClass, int.class);
        this.setBounds = wctClass.getMethod("setBounds", tokenClass, Rect.class);

        this.getFocusedRootTaskInfo = atm.getClass().getMethod("getFocusedRootTaskInfo");
        this.getTaskBounds = atm.getClass().getMethod("getTaskBounds", int.class);
        this.getAllRootTaskInfosOnDisplay = atm.getClass().getMethod("getAllRootTaskInfosOnDisplay", int.class);
        this.getDefaultDisplayRotation = wm.getClass().getMethod("getDefaultDisplayRotation");

        refreshDisplayMetrics();
        setAllowlistCsv(KeyDeckConfig.DEFAULT_ALLOWLIST_CSV);
    }

    void refreshDisplayMetrics() {
        try {
            Point p = new Point();
            wm.getClass().getMethod("getInitialDisplaySize", int.class, Point.class).invoke(wm, 0, p);
            if (p.x > 0 && p.y > 0) {
                displayWidth = Math.min(p.x, p.y);
                displayHeight = Math.max(p.x, p.y);
            }
        } catch (Throwable ignored) {
        }
    }

    void registerTaskListener(Runnable onTaskEvent) {
        try {
            Class<?> iTslClass = Class.forName("android.app.ITaskStackListener");
            Class<?> stubClass = Class.forName("android.app.ITaskStackListener$Stub");
            Binder binder = new Binder() {
                @Override
                protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                    if (code >= IBinder.FIRST_CALL_TRANSACTION && code <= IBinder.LAST_CALL_TRANSACTION) {
                        onTaskEvent.run();
                        return true;
                    }
                    try {
                        return super.onTransact(code, data, reply, flags);
                    } catch (Throwable t) {
                        return true;
                    }
                }
            };
            registeredListener = stubClass.getMethod("asInterface", IBinder.class).invoke(null, binder);
            atm.getClass().getMethod("registerTaskStackListener", iTslClass).invoke(atm, registeredListener);
        } catch (Throwable t) {
            System.err.println("KeyDeckDaemon: registerTaskStackListener failed: " + t);
        }
    }

    void unregisterTaskListener() {
        if (registeredListener == null) return;
        try {
            Class<?> iTslClass = Class.forName("android.app.ITaskStackListener");
            atm.getClass().getMethod("unregisterTaskStackListener", iTslClass).invoke(atm, registeredListener);
        } catch (Throwable ignored) {
        }
        registeredListener = null;
    }

    void setAllowlistCsv(String csv) {
        allowlist.clear();
        if (csv == null) return;
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                allowlist.add(trimmed);
            }
        }
    }

    void setEnabled(boolean enable) {
        this.enabled = enable;
        if (!enable) {
            fullscreenOverrideTaskId = -1;
            restoreAllTasks();
        } else {
            reconcileForegroundTask();
        }
    }

    void setSplitY(int newSplitY) {
        int clamped = Math.max(800, Math.min(displayHeight - 400, newSplitY));
        this.splitY = clamped;
        if (enabled) {
            for (Map.Entry<Integer, Object> entry : managedTaskTokens.entrySet()) {
                try {
                    applyMode6Bounds(entry.getKey(), entry.getValue());
                } catch (Throwable ignored) {
                }
            }
            reconcileForegroundTask();
        }
    }

    boolean toggleFullscreenCurrent() {
        try {
            Object focused = getFocusedRootTaskInfo.invoke(atm);
            if (focused == null) return false;
            int taskId = focused.getClass().getField("taskId").getInt(focused);
            Object token = focused.getClass().getField("token").get(focused);
            if (fullscreenOverrideTaskId == taskId) {
                fullscreenOverrideTaskId = -1;
                if (enabled) {
                    applyMode6Bounds(taskId, token);
                }
                return false;
            } else {
                fullscreenOverrideTaskId = taskId;
                applyFullscreen(taskId, token);
                return true;
            }
        } catch (Throwable t) {
            return false;
        }
    }

    synchronized void reconcileForegroundTask() {
        if (!enabled) return;
        try {
            int rotation = (Integer) getDefaultDisplayRotation.invoke(wm);
            boolean landscape = (rotation == 1 || rotation == 3);
            lastLandscape = landscape;

            Object focused = getFocusedRootTaskInfo.invoke(atm);
            if (focused == null) return;

            int displayId = readIntField(focused, "displayId", 0);
            if (displayId != 0) return;

            int taskId = focused.getClass().getField("taskId").getInt(focused);
            Object token = focused.getClass().getField("token").get(focused);
            String pkg = extractPackageName(focused);
            lastTopTaskId = taskId;
            lastTopPackage = pkg;

            String infoStr = focused.toString();
            // Do not confine HOME or RECENTS root tasks
            if (infoStr.contains("mActivityType=home") || infoStr.contains("mActivityType=recents")) {
                return;
            }

            // Reset manual fullscreen override when switching to a different task
            if (fullscreenOverrideTaskId > 0 && fullscreenOverrideTaskId != taskId) {
                fullscreenOverrideTaskId = -1;
            }

            if (landscape || fullscreenOverrideTaskId == taskId || allowlist.contains(pkg)) {
                if (managedTaskTokens.containsKey(taskId)) {
                    applyFullscreen(taskId, token);
                    managedTaskTokens.remove(taskId);
                }
                return;
            }

            applyMode6Bounds(taskId, token);
        } catch (Throwable ignored) {
        }
    }

    synchronized void restoreAllTasks() {
        try {
            List<?> allTasks = (List<?>) getAllRootTaskInfosOnDisplay.invoke(atm, 0);
            if (allTasks != null) {
                for (Object task : allTasks) {
                    int taskId = task.getClass().getField("taskId").getInt(task);
                    String str = task.toString();
                    boolean isOurManaged = managedTaskTokens.containsKey(taskId);
                    boolean isStandardMultiWindow = str.contains("mActivityType=standard")
                        && str.contains("mWindowingMode=multi-window");
                    if (isOurManaged || isStandardMultiWindow) {
                        Object token = task.getClass().getField("token").get(task);
                        applyFullscreen(taskId, token);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        managedTaskTokens.clear();
    }

    private void applyMode6Bounds(int taskId, Object token) throws Exception {
        Rect target = new Rect(0, 0, displayWidth, splitY);
        Rect current = (Rect) getTaskBounds.invoke(atm, taskId);
        if (target.equals(current) && managedTaskTokens.containsKey(taskId)) {
            return;
        }
        Object wct = wctClass.getConstructor().newInstance();
        setWmMode.invoke(wct, token, WINDOWING_MODE_MULTI_WINDOW);
        setBounds.invoke(wct, token, target);
        applyTx.invoke(woc, wct);
        managedTaskTokens.put(taskId, token);
    }

    private void applyFullscreen(int taskId, Object token) throws Exception {
        Object wct = wctClass.getConstructor().newInstance();
        setWmMode.invoke(wct, token, WINDOWING_MODE_FULLSCREEN);
        setBounds.invoke(wct, token, new Rect());
        applyTx.invoke(woc, wct);
    }

    private static String extractPackageName(Object taskInfo) {
        try {
            Field topField = taskInfo.getClass().getField("topActivity");
            ComponentName top = (ComponentName) topField.get(taskInfo);
            if (top != null) return top.getPackageName();
            Field baseField = taskInfo.getClass().getField("baseActivity");
            ComponentName base = (ComponentName) baseField.get(taskInfo);
            if (base != null) return base.getPackageName();
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static int readIntField(Object obj, String fieldName, int fallback) {
        try {
            return obj.getClass().getField(fieldName).getInt(obj);
        } catch (Throwable t) {
            return fallback;
        }
    }

    boolean isEnabled() { return enabled; }
    int getDisplayWidth() { return displayWidth; }
    int getDisplayHeight() { return displayHeight; }
    int getSplitY() { return splitY; }
    boolean isFullscreenOverride() { return fullscreenOverrideTaskId > 0 && fullscreenOverrideTaskId == lastTopTaskId; }
    boolean isLandscape() { return lastLandscape; }
    String getLastTopPackage() { return lastTopPackage; }
    int getLastTopTaskId() { return lastTopTaskId; }
}
