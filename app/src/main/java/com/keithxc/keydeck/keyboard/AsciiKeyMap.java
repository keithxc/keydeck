package com.keithxc.keydeck.keyboard;

import android.view.KeyEvent;

/** US keyboard mapping for all printable ASCII, shared by shortcuts and injection fallback. */
public final class AsciiKeyMap {
    public static final class Stroke {
        public final int keyCode;
        public final int metaState;

        private Stroke(int keyCode, int metaState) {
            this.keyCode = keyCode;
            this.metaState = metaState;
        }
    }

    private static final Stroke[] PRINTABLE = new Stroke[95];
    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;

    static {
        for (int i = 0; i < 26; i++) {
            put((char) ('a' + i), KeyEvent.KEYCODE_A + i, 0);
            put((char) ('A' + i), KeyEvent.KEYCODE_A + i, SHIFT);
        }
        put(' ', KeyEvent.KEYCODE_SPACE, 0);
        String plain = "`1234567890-=[]\\;',./";
        String shifted = "~!@#$%^&*()_+{}|:\"<>?";
        int[] codes = {
            KeyEvent.KEYCODE_GRAVE, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2,
            KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6,
            KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_0,
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_LEFT_BRACKET,
            KeyEvent.KEYCODE_RIGHT_BRACKET, KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_SEMICOLON,
            KeyEvent.KEYCODE_APOSTROPHE, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_SLASH
        };
        for (int i = 0; i < codes.length; i++) {
            put(plain.charAt(i), codes[i], 0);
            put(shifted.charAt(i), codes[i], SHIFT);
        }
    }

    private AsciiKeyMap() {}

    private static void put(char c, int code, int meta) {
        PRINTABLE[c - 32] = new Stroke(code, meta);
    }

    public static Stroke fromChar(char c) {
        return c < 32 || c > 126 ? null : PRINTABLE[c - 32];
    }
}
