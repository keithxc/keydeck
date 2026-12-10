package com.keithxc.keydeck.daemon;

import android.content.ComponentName;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.core.ViewportPolicy;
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
 *
 * Key safeguards (v0.4.2):
 * - Verifies BOTH windowingMode==6 AND bounds before skipping a WCT.
 * - Prunes destroyed task tokens so dead containers never clog TransitionChain.
 * - Occludes peeking background fullscreen tasks (e.g. Settings / PermissionController)
 *   behind foreground mode=6 apps so HIDE_NON_SYSTEM_OVERLAY_WINDOWS cannot poison subsequent apps.
 * - Emits instant state transitions so DeckOverlayService hides/restores the deck in lockstep.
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
    private final Method reorder2;
    private final Method reorder3;
    private final Method getFocusedRootTaskInfo;
    private final Method getTaskBounds;
    private final Method getAllRootTaskInfosOnDisplay;
    private final Method getDefaultDisplayRotation;

    private final Map<Integer, Object> managedTaskTokens = new ConcurrentHashMap<>();
    private final Set<String> allowlist = Collections.synchronizedSet(new HashSet<>());

    private volatile boolean enabled = false;
    private volatile int displayWidth = 1440;
    private volatile int displayHeight = 3120;
    private volatile int splitY = 2090;
    private volatile int fullscreenOverrideTaskId = -1;
    private volatile String lastTopPackage = "";
    private volatile int lastTopTaskId = -1;
    private volatile boolean lastLandscape = false;
    private volatile boolean lastTopIsHome = false;
    private volatile boolean lastTopIsRecents = false;
    private volatile boolean lastTopIsAllowlisted = false;
    private volatile String lastEventSignature = "";

    private Object registeredListener;
    private Runnable stateListener;
    private int reconcileTick = 0;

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
        Method r2 = null;
        Method r3 = null;
        try {
            r2 = wctClass.getMethod("reorder", tokenClass, boolean.class);
        } catch (Throwable ignored) {
        }
        try {
            r3 = wctClass.getMethod("reorder", tokenClass, boolean.class, boolean.class);
        } catch (Throwable ignored) {
        }
        this.reorder2 = r2;
        this.reorder3 = r3;

        this.getFocusedRootTaskInfo = atm.getClass().getMethod("getFocusedRootTaskInfo");
        this.getTaskBounds = atm.getClass().getMethod("getTaskBounds", int.class);
        this.getAllRootTaskInfosOnDisplay = atm.getClass().getMethod("getAllRootTaskInfosOnDisplay", int.class);
        this.getDefaultDisplayRotation = wm.getClass().getMethod("getDefaultDisplayRotation");

        refreshDisplayMetrics();
        setAllowlistCsv(KeyDeckConfig.DEFAULT_ALLOWLIST_CSV);
    }

    void setStateListener(Runnable listener) {
        this.stateListener = listener;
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

    synchronized void setAllowlistCsv(String csv) {
        allowlist.clear();
        if (csv != null) {
            for (String part : csv.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    allowlist.add(trimmed);
                }
            }
        }
        if (enabled) {
            reconcileForegroundTask();
        }
    }

    synchronized void setEnabled(boolean enable) {
        this.enabled = enable;
        if (!enable) {
            fullscreenOverrideTaskId = -1;
            lastTopIsAllowlisted = false;
            restoreAllTasks();
            notifyStateIfChanged();
        } else {
            reconcileForegroundTask();
        }
    }

    synchronized void setSplitY(int newSplitY) {
        int clamped = Math.max(800, Math.min(displayHeight - 400, newSplitY));
        this.splitY = clamped;
        if (!enabled) return;
        try {
            // A configuration reload while rotated must never briefly apply portrait bounds.
            int rotation = (Integer) getDefaultDisplayRotation.invoke(wm);
            if (rotation == 1 || rotation == 3) {
                reconcileForegroundTask();
                return;
            }
            List<?> allTasks = (List<?>) getAllRootTaskInfosOnDisplay.invoke(atm, 0);
            if (allTasks != null) {
                Set<Integer> liveIds = new HashSet<>();
                for (Object task : allTasks) {
                    int tid = task.getClass().getField("taskId").getInt(task);
                    liveIds.add(tid);
                    if (managedTaskTokens.containsKey(tid) && isStandardTask(task) && isMode6(task)) {
                        try {
                            Object token = task.getClass().getField("token").get(task);
                            applyMode6Bounds(tid, token, task);
                        } catch (Throwable ignored) {
                        }
                    }
                }
                managedTaskTokens.keySet().retainAll(liveIds);
            }
        } catch (Throwable ignored) {
        }
        reconcileForegroundTask();
    }

    synchronized boolean toggleFullscreenCurrent() {
        try {
            // One confirmed snapshot supplies both transaction token and event metadata.
            Object focused = getFocusedRootTaskInfo.invoke(atm);
            if (focused == null) return isFullscreenOverride();
            int taskId = focused.getClass().getField("taskId").getInt(focused);
            int displayId = readIntField(focused, "displayId", 0);
            int rotation = (Integer) getDefaultDisplayRotation.invoke(wm);
            boolean landscape = rotation == 1 || rotation == 3;
            String pkg = extractPackageName(focused);
            ViewportPolicy.TaskKind kind = classifyTask(focused);
            boolean allowlisted = allowlist.contains(pkg);
            ViewportPolicy.ToggleDecision decision = ViewportPolicy.toggle(enabled, displayId,
                kind, landscape, allowlisted, taskId, fullscreenOverrideTaskId);
            if (!decision.allowed) return isFullscreenOverride();
            Object token = focused.getClass().getField("token").get(focused);
            if (decision.action == ViewportPolicy.TaskAction.CONSTRAIN) {
                applyMode6Bounds(taskId, token, focused);
            } else {
                applyFullscreen(taskId, token);
                managedTaskTokens.remove(taskId);
            }
            // Preserve the established override and event if the platform rejected the WCT.
            fullscreenOverrideTaskId = decision.overrideTaskId;
            lastTopTaskId = taskId;
            lastTopPackage = pkg;
            lastLandscape = landscape;
            lastTopIsHome = false;
            lastTopIsRecents = false;
            lastTopIsAllowlisted = allowlisted;
            notifyStateIfChanged();
            return isFullscreenOverride();
        } catch (Throwable t) {
            return isFullscreenOverride();
        }
    }

    synchronized void reconcileForegroundTask() {
        if (!enabled) return;
        try {
            int rotation = (Integer) getDefaultDisplayRotation.invoke(wm);
            boolean landscape = (rotation == 1 || rotation == 3);
            lastLandscape = landscape;

            Object focused = getFocusedRootTaskInfo.invoke(atm);
            if (focused == null) {
                notifyStateIfChanged();
                return;
            }

            int displayId = readIntField(focused, "displayId", 0);
            if (displayId != 0) return;

            int taskId = focused.getClass().getField("taskId").getInt(focused);
            Object token = focused.getClass().getField("token").get(focused);
            String pkg = extractPackageName(focused);
            boolean taskChanged = (taskId != lastTopTaskId);
            lastTopTaskId = taskId;
            lastTopPackage = pkg;
            ViewportPolicy.TaskKind kind = classifyTask(focused);
            boolean recents = kind == ViewportPolicy.TaskKind.RECENTS;
            boolean home = kind == ViewportPolicy.TaskKind.HOME;
            boolean allowlisted = ViewportPolicy.isAllowlistedForeground(kind, pkg, allowlist.contains(pkg));
            fullscreenOverrideTaskId = ViewportPolicy.retainOverride(fullscreenOverrideTaskId,
                taskId, kind, allowlisted);
            ViewportPolicy.TaskAction action = ViewportPolicy.taskAction(enabled,
                kind, landscape, fullscreenOverrideTaskId == taskId, allowlisted);

            if (action == ViewportPolicy.TaskAction.NONE) {
                lastTopIsHome = home && !allowlisted;
                lastTopIsRecents = recents;
                lastTopIsAllowlisted = allowlisted;
                if (taskChanged || (++reconcileTick % 8 == 0)) {
                    pruneAndOccludeBackgroundTasks(taskId, false);
                }
                notifyStateIfChanged();
                return;
            }

            lastTopIsHome = false;
            lastTopIsRecents = false;
            lastTopIsAllowlisted = allowlisted;

            if (action == ViewportPolicy.TaskAction.RESTORE_FULLSCREEN) {
                if (managedTaskTokens.containsKey(taskId) || isMode6(focused)) {
                    applyFullscreen(taskId, token);
                    managedTaskTokens.remove(taskId);
                }
                if (taskChanged || (++reconcileTick % 8 == 0)) {
                    pruneAndOccludeBackgroundTasks(taskId, false);
                }
                notifyStateIfChanged();
                return;
            }

            applyMode6Bounds(taskId, token, focused);
            // Occlude peeking fullscreen background tasks (e.g. Settings/PermissionController)
            // behind this mode=6 task so their HIDE_NON_SYSTEM_OVERLAY_WINDOWS cannot hide KeyDeck!
            if (taskChanged || (++reconcileTick % 4 == 0)) {
                pruneAndOccludeBackgroundTasks(taskId, true);
            }
            notifyStateIfChanged();
        } catch (Throwable ignored) {
        }
    }

    private void pruneAndOccludeBackgroundTasks(int focusedTaskId, boolean occludePeeking) {
        try {
            List<?> allTasks = (List<?>) getAllRootTaskInfosOnDisplay.invoke(atm, 0);
            if (allTasks == null) return;
            Set<Integer> liveIds = new HashSet<>();
            Object wct = null;
            int reorderedCount = 0;
            for (Object task : allTasks) {
                int tid = task.getClass().getField("taskId").getInt(task);
                liveIds.add(tid);
                if (!occludePeeking || tid == focusedTaskId) continue;
                if (!isStandardTask(task) || !isTaskVisible(task)) continue;
                // Move any peeking background standard task (Settings, Camera, AR Drawing, old apps)
                // to the bottom of Display 0 beneath the opaque fullscreen HOME task so WindowManager
                // marks it 100% occluded (visible=false) without shrinking allowlisted apps!
                try {
                    Object token = task.getClass().getField("token").get(task);
                    if (wct == null) {
                        wct = wctClass.getConstructor().newInstance();
                    }
                    if (reorder2 != null) {
                        reorder2.invoke(wct, token, false);
                        reorderedCount++;
                    } else if (reorder3 != null) {
                        reorder3.invoke(wct, token, false, false);
                        reorderedCount++;
                    }
                } catch (Throwable t) {
                    System.err.println("KeyDeckDaemon: reorder background task " + tid + " failed: " + t);
                }
            }
            if (wct != null && reorderedCount > 0) {
                try {
                    applyTx.invoke(woc, wct);
                } catch (Throwable t) {
                    System.err.println("KeyDeckDaemon: apply reorder tx failed: " + t);
                }
            }
            managedTaskTokens.keySet().retainAll(liveIds);
        } catch (Throwable ignored) {
        }
    }

    synchronized void restoreAllTasks() {
        try {
            List<?> allTasks = (List<?>) getAllRootTaskInfosOnDisplay.invoke(atm, 0);
            if (allTasks != null) {
                for (Object task : allTasks) {
                    int taskId = task.getClass().getField("taskId").getInt(task);
                    boolean isOurManaged = managedTaskTokens.containsKey(taskId);
                    boolean isStandardMultiWindow = isStandardTask(task) && isMode6(task);
                    if (isOurManaged || isStandardMultiWindow) {
                        try {
                            Object token = task.getClass().getField("token").get(task);
                            applyFullscreen(taskId, token);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        managedTaskTokens.clear();
    }

    private void applyMode6Bounds(int taskId, Object token, Object taskInfo) throws Exception {
        Rect target = new Rect(0, 0, displayWidth, splitY);
        Rect current = (Rect) getTaskBounds.invoke(atm, taskId);
        boolean alreadyMode6 = isMode6(taskInfo);
        if (alreadyMode6 && target.equals(current) && managedTaskTokens.containsKey(taskId)) {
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

    private void notifyStateIfChanged() {
        String sig = buildEventLine();
        if (!sig.equals(lastEventSignature)) {
            lastEventSignature = sig;
            Runnable cb = stateListener;
            if (cb != null) {
                cb.run();
            }
        }
    }

    String buildEventLine() {
        return "EVENT hideDeck=" + (shouldHideDeck() ? 1 : 0)
            + " full=" + (isFullscreenOverride() ? 1 : 0)
            + " allow=" + (isAllowlistedForeground() ? 1 : 0)
            + " recents=" + (lastTopIsRecents ? 1 : 0)
            + " land=" + (lastLandscape ? 1 : 0)
            + " home=" + (lastTopIsHome ? 1 : 0)
            + " task=" + lastTopTaskId
            + " pkg=" + (lastTopPackage == null ? "" : lastTopPackage);
    }

    private static ViewportPolicy.TaskKind classifyTask(Object taskInfo) {
        return ViewportPolicy.classify(extractPackageName(taskInfo), extractTopClassName(taskInfo),
            taskInfo.toString());
    }

    private static boolean isHomeOrRecents(Object taskInfo) {
        return classifyTask(taskInfo) != ViewportPolicy.TaskKind.APP;
    }

    private static String extractTopClassName(Object taskInfo) {
        try {
            Field topField = taskInfo.getClass().getField("topActivity");
            ComponentName top = (ComponentName) topField.get(taskInfo);
            if (top != null) return top.getClassName();
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static boolean isStandardTask(Object taskInfo) {
        String s = taskInfo.toString();
        return s.contains("mActivityType=standard") && !isHomeOrRecents(taskInfo);
    }

    private static boolean isMode6(Object taskInfo) {
        try {
            Field cfgField = taskInfo.getClass().getField("configuration");
            Configuration cfg = (Configuration) cfgField.get(taskInfo);
            if (cfg != null) {
                Object winCfg = Configuration.class.getField("windowConfiguration").get(cfg);
                if (winCfg != null) {
                    int mode = (Integer) winCfg.getClass().getMethod("getWindowingMode").invoke(winCfg);
                    return mode == WINDOWING_MODE_MULTI_WINDOW;
                }
            }
        } catch (Throwable ignored) {
        }
        String s = taskInfo.toString();
        return s.contains("mWindowingMode=multi-window") || s.contains("mode=multi-window");
    }

    private static boolean isTaskVisible(Object taskInfo) {
        try {
            Field f = taskInfo.getClass().getField("isVisible");
            return f.getBoolean(taskInfo);
        } catch (Throwable ignored) {
        }
        String s = taskInfo.toString();
        return s.contains("isVisible=true") || s.contains("visible=true");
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
    boolean isAllowlistedForeground() { return !lastTopIsHome && lastTopIsAllowlisted; }
    boolean shouldHideDeck() { return ViewportPolicy.hideDeck(enabled, lastTopIsRecents,
        lastLandscape, isFullscreenOverride(), isAllowlistedForeground()); }
    boolean isLandscape() { return lastLandscape; }
    String getLastTopPackage() { return lastTopPackage; }
    int getLastTopTaskId() { return lastTopTaskId; }
}
