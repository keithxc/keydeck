package com.keithxc.keydeck.keyboard;

import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * Declarative BlackBerry / Unihertz Titan 2 sculptural QWERTY + utility strip layout model.
 * Shared identically between Resting Deck (Layer 2038) and Active IME (Layer 2011).
 */
public final class KeyModel {
    public enum Kind {
        CHAR,
        SHIFT,
        CTRL,
        ALT,
        SYM,
        DEL,
        ENTER,
        SPACE,
        BACK,
        HOME,
        LANG_SWITCH,
        PAD_TOGGLE,
        FULL_TOGGLE,
        UTIL_KEY
    }

    public static final class KeyDef {
        public final Kind kind;
        public final String label;
        public final String subLabel;
        public final int keyCode;
        public final float weight;

        public KeyDef(Kind kind, String label, String subLabel, int keyCode, float weight) {
            this.kind = kind;
            this.label = label;
            this.subLabel = subLabel;
            this.keyCode = keyCode;
            this.weight = weight;
        }
    }

    private KeyModel() {}

    public static List<KeyDef> buildUtilityRow() {
        List<KeyDef> row = new ArrayList<>();
        row.add(new KeyDef(Kind.UTIL_KEY, "ESC", "", KeyEvent.KEYCODE_ESCAPE, 0.95f));
        row.add(new KeyDef(Kind.UTIL_KEY, "TAB", "", KeyEvent.KEYCODE_TAB, 0.95f));
        row.add(new KeyDef(Kind.CTRL, "CTRL", "", KeyEvent.KEYCODE_CTRL_LEFT, 1.05f));
        row.add(new KeyDef(Kind.ALT, "ALT", "", KeyEvent.KEYCODE_ALT_LEFT, 0.9f));
        row.add(new KeyDef(Kind.UTIL_KEY, "←", "", KeyEvent.KEYCODE_DPAD_LEFT, 0.78f));
        row.add(new KeyDef(Kind.UTIL_KEY, "↓", "", KeyEvent.KEYCODE_DPAD_DOWN, 0.78f));
        row.add(new KeyDef(Kind.UTIL_KEY, "↑", "", KeyEvent.KEYCODE_DPAD_UP, 0.78f));
        row.add(new KeyDef(Kind.UTIL_KEY, "→", "", KeyEvent.KEYCODE_DPAD_RIGHT, 0.78f));
        row.add(new KeyDef(Kind.LANG_SWITCH, "中/EN", "", 0, 1.15f));
        row.add(new KeyDef(Kind.PAD_TOGGLE, "PAD", "", 0, 0.95f));
        row.add(new KeyDef(Kind.FULL_TOGGLE, "FULL", "", 0, 1.05f));
        return row;
    }

    public static List<List<KeyDef>> buildQwertyRows() {
        List<List<KeyDef>> rows = new ArrayList<>();

        // Row 1: Q - P with numeric sub-labels
        List<KeyDef> r1 = new ArrayList<>();
        r1.add(c("Q", "1", KeyEvent.KEYCODE_Q));
        r1.add(c("W", "2", KeyEvent.KEYCODE_W));
        r1.add(c("E", "3", KeyEvent.KEYCODE_E));
        r1.add(c("R", "4", KeyEvent.KEYCODE_R));
        r1.add(c("T", "5", KeyEvent.KEYCODE_T));
        r1.add(c("Y", "6", KeyEvent.KEYCODE_Y));
        r1.add(c("U", "7", KeyEvent.KEYCODE_U));
        r1.add(c("I", "8", KeyEvent.KEYCODE_I));
        r1.add(c("O", "9", KeyEvent.KEYCODE_O));
        r1.add(c("P", "0", KeyEvent.KEYCODE_P));
        rows.add(r1);

        // Row 2: A - L with programmer/punctuation sub-labels
        List<KeyDef> r2 = new ArrayList<>();
        r2.add(c("A", "@", KeyEvent.KEYCODE_A));
        r2.add(c("S", "#", KeyEvent.KEYCODE_S));
        r2.add(c("D", "$", KeyEvent.KEYCODE_D));
        r2.add(c("F", "_", KeyEvent.KEYCODE_F));
        r2.add(c("G", "&", KeyEvent.KEYCODE_G));
        r2.add(c("H", "-", KeyEvent.KEYCODE_H));
        r2.add(c("J", "+", KeyEvent.KEYCODE_J));
        r2.add(c("K", "(", KeyEvent.KEYCODE_K));
        r2.add(c("L", ")", KeyEvent.KEYCODE_L));
        rows.add(r2);

        // Row 3: Shift + Z - M + Backspace
        List<KeyDef> r3 = new ArrayList<>();
        r3.add(new KeyDef(Kind.SHIFT, "⇧", "", KeyEvent.KEYCODE_SHIFT_LEFT, 1.45f));
        r3.add(c("Z", "*", KeyEvent.KEYCODE_Z));
        r3.add(c("X", "\"", KeyEvent.KEYCODE_X));
        r3.add(c("C", "'", KeyEvent.KEYCODE_C));
        r3.add(c("V", ":", KeyEvent.KEYCODE_V));
        r3.add(c("B", ";", KeyEvent.KEYCODE_B));
        r3.add(c("N", "!", KeyEvent.KEYCODE_N));
        r3.add(c("M", "?", KeyEvent.KEYCODE_M));
        r3.add(new KeyDef(Kind.DEL, "⌫", "", KeyEvent.KEYCODE_DEL, 1.55f));
        rows.add(r3);

        // Row 4: Titan 2 ergonomic bottom row
        List<KeyDef> r4 = new ArrayList<>();
        r4.add(new KeyDef(Kind.SYM, "?123", "", 0, 1.35f));
        r4.add(new KeyDef(Kind.BACK, "◁", "", KeyEvent.KEYCODE_BACK, 1.05f));
        r4.add(c(",", "/", KeyEvent.KEYCODE_COMMA, 0.9f));
        r4.add(new KeyDef(Kind.SPACE, "SPACE", "◀ ▶", KeyEvent.KEYCODE_SPACE, 3.25f));
        r4.add(c(".", "~", KeyEvent.KEYCODE_PERIOD, 0.9f));
        r4.add(new KeyDef(Kind.HOME, "⌂", "", KeyEvent.KEYCODE_HOME, 1.05f));
        r4.add(new KeyDef(Kind.ENTER, "⏎", "", KeyEvent.KEYCODE_ENTER, 1.5f));
        rows.add(r4);

        return rows;
    }

    public static List<List<KeyDef>> buildSymbolRows() {
        List<List<KeyDef>> rows = new ArrayList<>();

        List<KeyDef> r1 = new ArrayList<>();
        String[] nums = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
        int[] numCodes = {
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4,
            KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8,
            KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_0
        };
        for (int i = 0; i < nums.length; i++) {
            r1.add(c(nums[i], "", numCodes[i]));
        }
        rows.add(r1);

        List<KeyDef> r2 = new ArrayList<>();
        String[] s2 = {"@", "#", "$", "_", "&", "-", "+", "(", ")", "/"};
        for (String ch : s2) r2.add(c(ch, "", 0));
        rows.add(r2);

        List<KeyDef> r3 = new ArrayList<>();
        String[] s3 = {"~", "`", "|", "\\", "[", "]", "{", "}", "="};
        for (String ch : s3) r3.add(c(ch, "", 0));
        r3.add(new KeyDef(Kind.DEL, "⌫", "", KeyEvent.KEYCODE_DEL, 1.35f));
        rows.add(r3);

        List<KeyDef> r4 = new ArrayList<>();
        r4.add(new KeyDef(Kind.SYM, "ABC", "", 0, 1.35f));
        r4.add(new KeyDef(Kind.BACK, "◁", "", KeyEvent.KEYCODE_BACK, 1.05f));
        r4.add(c("<", "", 0, 0.9f));
        r4.add(new KeyDef(Kind.SPACE, "SPACE", "◀ ▶", KeyEvent.KEYCODE_SPACE, 3.25f));
        r4.add(c(">", "", 0, 0.9f));
        r4.add(c(":", ";", 0, 1.05f));
        r4.add(new KeyDef(Kind.ENTER, "⏎", "", KeyEvent.KEYCODE_ENTER, 1.5f));
        rows.add(r4);

        return rows;
    }

    private static KeyDef c(String label, String sub, int keyCode) {
        return new KeyDef(Kind.CHAR, label, sub, keyCode, 1.0f);
    }

    private static KeyDef c(String label, String sub, int keyCode, float weight) {
        return new KeyDef(Kind.CHAR, label, sub, keyCode, weight);
    }
}
