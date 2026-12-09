package com.keithxc.keydeck.daemon;

import android.view.KeyEvent;
import java.util.HashMap;
import java.util.Map;

/**
 * Maps Android KeyEvent keycodes and printable ASCII symbols to USB HID Keyboard Usage IDs
 * (USB HID Usage Tables v1.12, Section 10: Keyboard/Keypad Page 0x07).
 */
final class HidKeyMap {
    static final int MOD_LCTRL = 0x01;
    static final int MOD_LSHIFT = 0x02;
    static final int MOD_LALT = 0x04;
    static final int MOD_LMETA = 0x08;

    static final class HidStroke {
        final byte modifiers;
        final byte usage;

        HidStroke(int modifiers, int usage) {
            this.modifiers = (byte) modifiers;
            this.usage = (byte) usage;
        }
    }

    private static final Map<Integer, Integer> KEYCODE_TO_USAGE = new HashMap<>();
    private static final Map<Character, HidStroke> CHAR_TO_STROKE = new HashMap<>();

    static {
        // Letters A-Z -> HID 0x04..0x1D
        for (int i = 0; i < 26; i++) {
            int usage = 0x04 + i;
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_A + i, usage);
            CHAR_TO_STROKE.put((char) ('a' + i), new HidStroke(0, usage));
            CHAR_TO_STROKE.put((char) ('A' + i), new HidStroke(MOD_LSHIFT, usage));
        }

        // Digits 1-9 -> HID 0x1E..0x26, 0 -> HID 0x27
        for (int i = 1; i <= 9; i++) {
            int usage = 0x1E + (i - 1);
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_0 + i, usage);
            CHAR_TO_STROKE.put((char) ('0' + i), new HidStroke(0, usage));
        }
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_0, 0x27);
        CHAR_TO_STROKE.put('0', new HidStroke(0, 0x27));

        // Control & navigation keys
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_ENTER, 0x28);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_ESCAPE, 0x29);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_DEL, 0x2A);          // Backspace
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_TAB, 0x2B);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_SPACE, 0x2C);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_MINUS, 0x2D);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_EQUALS, 0x2E);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_LEFT_BRACKET, 0x2F);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_RIGHT_BRACKET, 0x30);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_BACKSLASH, 0x31);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_SEMICOLON, 0x33);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_APOSTROPHE, 0x34);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_GRAVE, 0x35);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_COMMA, 0x36);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_PERIOD, 0x37);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_SLASH, 0x38);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_CAPS_LOCK, 0x39);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_FORWARD_DEL, 0x4C);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_MOVE_HOME, 0x4A);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_MOVE_END, 0x4D);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_PAGE_UP, 0x4B);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_PAGE_DOWN, 0x4E);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_DPAD_RIGHT, 0x4F);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_DPAD_LEFT, 0x50);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_DPAD_DOWN, 0x51);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_DPAD_UP, 0x52);

        // Printable symbols -> US QWERTY HID strokes
        CHAR_TO_STROKE.put(' ', new HidStroke(0, 0x2C));
        CHAR_TO_STROKE.put('!', new HidStroke(MOD_LSHIFT, 0x1E));
        CHAR_TO_STROKE.put('@', new HidStroke(MOD_LSHIFT, 0x1F));
        CHAR_TO_STROKE.put('#', new HidStroke(MOD_LSHIFT, 0x20));
        CHAR_TO_STROKE.put('$', new HidStroke(MOD_LSHIFT, 0x21));
        CHAR_TO_STROKE.put('%', new HidStroke(MOD_LSHIFT, 0x22));
        CHAR_TO_STROKE.put('^', new HidStroke(MOD_LSHIFT, 0x23));
        CHAR_TO_STROKE.put('&', new HidStroke(MOD_LSHIFT, 0x24));
        CHAR_TO_STROKE.put('*', new HidStroke(MOD_LSHIFT, 0x25));
        CHAR_TO_STROKE.put('(', new HidStroke(MOD_LSHIFT, 0x26));
        CHAR_TO_STROKE.put(')', new HidStroke(MOD_LSHIFT, 0x27));
        CHAR_TO_STROKE.put('-', new HidStroke(0, 0x2D));
        CHAR_TO_STROKE.put('_', new HidStroke(MOD_LSHIFT, 0x2D));
        CHAR_TO_STROKE.put('=', new HidStroke(0, 0x2E));
        CHAR_TO_STROKE.put('+', new HidStroke(MOD_LSHIFT, 0x2E));
        CHAR_TO_STROKE.put('[', new HidStroke(0, 0x2F));
        CHAR_TO_STROKE.put('{', new HidStroke(MOD_LSHIFT, 0x2F));
        CHAR_TO_STROKE.put(']', new HidStroke(0, 0x30));
        CHAR_TO_STROKE.put('}', new HidStroke(MOD_LSHIFT, 0x30));
        CHAR_TO_STROKE.put('\\', new HidStroke(0, 0x31));
        CHAR_TO_STROKE.put('|', new HidStroke(MOD_LSHIFT, 0x31));
        CHAR_TO_STROKE.put(';', new HidStroke(0, 0x33));
        CHAR_TO_STROKE.put(':', new HidStroke(MOD_LSHIFT, 0x33));
        CHAR_TO_STROKE.put('\'', new HidStroke(0, 0x34));
        CHAR_TO_STROKE.put('"', new HidStroke(MOD_LSHIFT, 0x34));
        CHAR_TO_STROKE.put('`', new HidStroke(0, 0x35));
        CHAR_TO_STROKE.put('~', new HidStroke(MOD_LSHIFT, 0x35));
        CHAR_TO_STROKE.put(',', new HidStroke(0, 0x36));
        CHAR_TO_STROKE.put('<', new HidStroke(MOD_LSHIFT, 0x36));
        CHAR_TO_STROKE.put('.', new HidStroke(0, 0x37));
        CHAR_TO_STROKE.put('>', new HidStroke(MOD_LSHIFT, 0x37));
        CHAR_TO_STROKE.put('/', new HidStroke(0, 0x38));
        CHAR_TO_STROKE.put('?', new HidStroke(MOD_LSHIFT, 0x38));
    }

    private HidKeyMap() {}

    static HidStroke fromKeyCode(int keyCode, int metaState) {
        Integer usage = KEYCODE_TO_USAGE.get(keyCode);
        if (usage == null) return null;
        int mod = 0;
        if ((metaState & KeyEvent.META_CTRL_ON) != 0) mod |= MOD_LCTRL;
        if ((metaState & KeyEvent.META_SHIFT_ON) != 0) mod |= MOD_LSHIFT;
        if ((metaState & KeyEvent.META_ALT_ON) != 0) mod |= MOD_LALT;
        if ((metaState & KeyEvent.META_META_ON) != 0) mod |= MOD_LMETA;
        return new HidStroke(mod, usage);
    }

    static HidStroke fromChar(char c) {
        return CHAR_TO_STROKE.get(c);
    }
}
