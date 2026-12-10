package com.keithxc.keydeck.core;

/** Framework-free decisions shared by the task controller and overlay service. */
public final class ViewportPolicy {
    public enum TaskAction { NONE, CONSTRAIN, RESTORE_FULLSCREEN }
    public enum OverlayMode { HIDDEN, DECK, RESTORE_PILL }
    public enum TaskKind { APP, HOME, RECENTS }

    private ViewportPolicy() {}

    public static TaskKind classify(String pkg, String topClass, String taskDescription) {
        String description = taskDescription == null ? "" : taskDescription;
        if (description.contains("mActivityType=recents")) return TaskKind.RECENTS;
        if ("com.keithxc.keydeck".equals(pkg)) {
            if (topClass != null && topClass.endsWith(".home.KeyDeckHomeActivity")) return TaskKind.HOME;
            if (topClass != null && topClass.endsWith(".ui.MainActivity")) return TaskKind.APP;
        }
        return description.contains("mActivityType=home") ? TaskKind.HOME : TaskKind.APP;
    }

    public static final class ToggleDecision {
        public final boolean allowed;
        public final int overrideTaskId;
        public final TaskAction action;

        private ToggleDecision(boolean allowed, int overrideTaskId, TaskAction action) {
            this.allowed = allowed;
            this.overrideTaskId = overrideTaskId;
            this.action = action;
        }
    }

    public static ToggleDecision toggle(boolean enabled, int displayId, TaskKind kind,
            boolean landscape, boolean allowlisted, int focusedTaskId, int overrideTaskId) {
        if (!enabled || displayId != 0 || kind != TaskKind.APP || landscape || allowlisted) {
            return new ToggleDecision(false, overrideTaskId, TaskAction.NONE);
        }
        int next = overrideTaskId == focusedTaskId ? -1 : focusedTaskId;
        return new ToggleDecision(true, next,
            next == -1 ? TaskAction.CONSTRAIN : TaskAction.RESTORE_FULLSCREEN);
    }

    public static TaskAction taskAction(boolean enabled, TaskKind kind,
            boolean landscape, boolean fullscreen, boolean allowlisted) {
        if (!enabled || kind != TaskKind.APP) return TaskAction.NONE;
        return landscape || fullscreen || allowlisted
            ? TaskAction.RESTORE_FULLSCREEN : TaskAction.CONSTRAIN;
    }

    public static int retainOverride(int overrideTaskId, int focusedTaskId, TaskKind kind,
            boolean allowlisted) {
        return kind != TaskKind.APP || allowlisted || overrideTaskId != focusedTaskId ? -1 : overrideTaskId;
    }

    public static boolean isAllowlistedForeground(TaskKind kind, String pkg, boolean inAllowlist) {
        if (!inAllowlist || kind == TaskKind.RECENTS) return false;
        if (kind == TaskKind.HOME && "com.keithxc.keydeck".equals(pkg)) return false;
        return true;
    }

    public static boolean hideDeck(boolean enabled, boolean recents, boolean landscape,
            boolean fullscreen, boolean allowlisted) {
        return enabled && (recents || landscape || fullscreen || allowlisted);
    }

    /**
     * Keep the virtual /dev/uhid physical keyboard attached while KeyDeck's deck is actively serving
     * apps (including brief Recents switches to avoid hardware-keyboard churn), and detach it
     * whenever the user enters an allowlisted fullscreen app (e.g. Settings / DocumentsUI),
     * manual FULL mode, landscape, or disables KeyDeck/physical mode so native Gboard pops up.
     */
    public static boolean shouldAttachUhid(boolean enabled, boolean physicalMode,
            boolean allowlisted, boolean fullscreen, boolean landscape) {
        if (!enabled || !physicalMode) return false;
        return !allowlisted && !fullscreen && !landscape;
    }

    public static boolean showSoftImeWithHardKeyboard(boolean enabled, boolean physicalMode,
            boolean allowlisted, boolean fullscreen, boolean landscape) {
        return !shouldAttachUhid(enabled, physicalMode, allowlisted, fullscreen, landscape);
    }

    public static OverlayMode overlayMode(boolean enabled, boolean permission, boolean landscape,
            TaskKind kind, boolean fullscreen, boolean allowlisted,
            boolean hardHiddenPackage) {
        if (!enabled || !permission || landscape || kind == TaskKind.RECENTS) return OverlayMode.HIDDEN;
        if (!fullscreen && !allowlisted) return OverlayMode.DECK;
        if (allowlisted && !fullscreen && hardHiddenPackage) return OverlayMode.HIDDEN;
        return OverlayMode.RESTORE_PILL;
    }
}
