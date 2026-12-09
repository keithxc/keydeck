package com.keithxc.keydeck.core;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared configuration, geometry defaults, and Unihertz Titan 2 style A-Z shortcut bindings.
 */
public final class KeyDeckConfig {
    public static final String VERSION = "0.4.0";
    public static final String PREFS_NAME = "keydeck_prefs";
    public static final String DAEMON_HOST = "127.0.0.1";
    public static final int DAEMON_PORT = 42917;
    public static final String IME_ID = "com.keithxc.keydeck/.ime.KeyDeckImeService";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_SPLIT_RATIO = "split_ratio_pct";
    public static final String KEY_SCROLL_ASSISTANT = "scroll_assistant";
    public static final String KEY_CURSOR_ASSISTANT = "cursor_assistant";
    public static final String KEY_HAPTICS = "haptics";
    public static final String KEY_LETTER_SHORTCUTS = "letter_shortcuts";
    public static final String KEY_SHORTCUTS_IN_APPS = "shortcuts_in_apps";
    public static final String KEY_PHYSICAL_KBD_MODE = "physical_kbd_mode";
    public static final String KEY_FULLSCREEN_OVERRIDE = "fullscreen_override";
    public static final String KEY_STYLE = "keyboard_style";

    public static final String STYLE_GBOARD = "gboard";
    public static final String STYLE_OBSIDIAN = "obsidian";

    public static final int DEFAULT_SPLIT_RATIO_PCT = 67;
    public static final int DEFAULT_DISPLAY_HEIGHT = 3120;
    public static final int DEFAULT_NAV_BAR_PX = 56;
    public static final int MIN_IME_CHIN_PX = 168;

    public static final String DEFAULT_ALLOWLIST_CSV =
        "com.keithxc.keydeck,"
            + "com.android.settings,"
            + "com.sec.android.app.camera,"
            + "com.google.android.permissioncontroller,"
            + "com.android.permissioncontroller,"
            + "com.samsung.android.biometrics.app.setting,"
            + "com.android.systemui,"
            + "com.samsung.android.incallui,"
            + "com.android.incallui";

    private static final Map<Character, ShortcutEntry> DEFAULT_SHORTCUTS;

    static {
        Map<Character, ShortcutEntry> map = new LinkedHashMap<>();
        map.put('W', new ShortcutEntry("WeChat", "com.tencent.mm"));
        map.put('C', new ShortcutEntry("Chrome", "com.android.chrome"));
        map.put('T', new ShortcutEntry("Termux", "com.termux"));
        map.put('X', new ShortcutEntry("X", "com.twitter.android"));
        map.put('R', new ShortcutEntry("Reddit", "com.reddit.frontpage"));
        map.put('S', new ShortcutEntry("Settings", "com.android.settings"));
        map.put('G', new ShortcutEntry("ChatGPT", "com.openai.chatgpt"));
        map.put('B', new ShortcutEntry("Gemini", "com.google.android.apps.bard"));
        map.put('O', new ShortcutEntry("Obsidian", "md.obsidian"));
        map.put('Y', new ShortcutEntry("YouTube", "com.google.android.youtube"));
        map.put('D', new ShortcutEntry("DeskPort", "com.keithxc.deskport.client"));
        map.put('N', new ShortcutEntry("Silex", "com.keithxc.silex"));
        map.put('P', new ShortcutEntry("Telegram", "org.telegram.messenger"));
        map.put('K', new ShortcutEntry("Camera", "com.sec.android.app.camera"));
        map.put('M', new ShortcutEntry("Gallery", "com.sec.android.gallery3d"));
        DEFAULT_SHORTCUTS = Collections.unmodifiableMap(map);
    }

    public static final class ShortcutEntry {
        public final String label;
        public final String packageName;

        public ShortcutEntry(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    private KeyDeckConfig() {}

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getSplitRatioPct(Context context) {
        return prefs(context).getInt(KEY_SPLIT_RATIO, DEFAULT_SPLIT_RATIO_PCT);
    }

    public static void setSplitRatioPct(Context context, int pct) {
        int clamped = Math.max(60, Math.min(75, pct));
        prefs(context).edit().putInt(KEY_SPLIT_RATIO, clamped).apply();
    }

    public static int computeSplitY(Context context, int displayHeightPx) {
        int h = displayHeightPx > 0 ? displayHeightPx : DEFAULT_DISPLAY_HEIGHT;
        int pct = getSplitRatioPct(context);
        return Math.round(h * (pct / 100.0f));
    }

    public static int computeDeckHeightPx(Context context, int displayHeightPx) {
        int h = displayHeightPx > 0 ? displayHeightPx : DEFAULT_DISPLAY_HEIGHT;
        return Math.max(480, h - computeSplitY(context, h));
    }

    public static boolean isScrollAssistantEnabled(Context context) {
        return prefs(context).getBoolean(KEY_SCROLL_ASSISTANT, true);
    }

    public static void setScrollAssistantEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SCROLL_ASSISTANT, enabled).apply();
    }

    public static boolean isCursorAssistantEnabled(Context context) {
        return prefs(context).getBoolean(KEY_CURSOR_ASSISTANT, true);
    }

    public static void setCursorAssistantEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_CURSOR_ASSISTANT, enabled).apply();
    }

    public static boolean isHapticsEnabled(Context context) {
        return prefs(context).getBoolean(KEY_HAPTICS, true);
    }

    public static void setHapticsEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_HAPTICS, enabled).apply();
    }

    public static boolean isLetterShortcutsEnabled(Context context) {
        return prefs(context).getBoolean(KEY_LETTER_SHORTCUTS, true);
    }

    public static void setLetterShortcutsEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_LETTER_SHORTCUTS, enabled).apply();
    }

    public static boolean isShortcutsInAppsEnabled(Context context) {
        return prefs(context).getBoolean(KEY_SHORTCUTS_IN_APPS, false);
    }

    public static void setShortcutsInAppsEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SHORTCUTS_IN_APPS, enabled).apply();
    }

    public static boolean isPhysicalKeyboardMode(Context context) {
        return prefs(context).getBoolean(KEY_PHYSICAL_KBD_MODE, true);
    }

    public static void setPhysicalKeyboardMode(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_PHYSICAL_KBD_MODE, enabled).apply();
    }

    public static String getStyle(Context context) {
        return prefs(context).getString(KEY_STYLE, STYLE_GBOARD);
    }

    public static void setStyle(Context context, String style) {
        prefs(context).edit().putString(KEY_STYLE, style).apply();
    }

    public static boolean isGboardStyle(Context context) {
        return STYLE_GBOARD.equals(getStyle(context));
    }

    public static Map<Character, ShortcutEntry> getShortcuts() {
        return DEFAULT_SHORTCUTS;
    }

    public static ShortcutEntry getShortcut(char upperLetter) {
        return DEFAULT_SHORTCUTS.get(Character.toUpperCase(upperLetter));
    }
}
