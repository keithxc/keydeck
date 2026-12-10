package com.keithxc.keydeck.daemon;

import android.view.KeyEvent;
import com.keithxc.keydeck.keyboard.AsciiKeyMap;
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
    static final int MOD_RCTRL = 0x10;
    static final int MOD_RSHIFT = 0x20;
    static final int MOD_RALT = 0x40;
    static final int MOD_RMETA = 0x80;

    static final class HidStroke {
        final byte modifiers;
        final byte usage;

        HidStroke(int modifiers, int usage) {
            this.modifiers = (byte) modifiers;
            this.usage = (byte) usage;
        }
    }

    private static final Map<Integer, Integer> KEYCODE_TO_USAGE = new HashMap<>();
    private static final Map<Integer, HidStroke> SPECIAL_STROKES = new HashMap<>();
    private static final HidStroke[] CHAR_TO_STROKE = new HidStroke[95];

    static {
        // Letters A-Z -> HID 0x04..0x1D
        for (int i = 0; i < 26; i++) {
            int usage = 0x04 + i;
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_A + i, usage);
        }

        // Digits 1-9 -> HID 0x1E..0x26, 0 -> HID 0x27
        for (int i = 1; i <= 9; i++) {
            int usage = 0x1E + (i - 1);
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_0 + i, usage);
        }
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_0, 0x27);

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

        for (int i = 0; i < 12; i++) {
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_F1 + i, 0x3A + i);
        }
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_SYSRQ, 0x46);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_SCROLL_LOCK, 0x47);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_BREAK, 0x48);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_INSERT, 0x49);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUM_LOCK, 0x53);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_DIVIDE, 0x54);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_MULTIPLY, 0x55);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, 0x56);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_ADD, 0x57);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_ENTER, 0x58);
        for (int i = 1; i <= 9; i++) {
            KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_0 + i, 0x58 + i);
        }
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_0, 0x62);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_NUMPAD_DOT, 0x63);
        KEYCODE_TO_USAGE.put(KeyEvent.KEYCODE_MENU, 0x65);
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_AT, new HidStroke(MOD_LSHIFT, 0x1F));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_POUND, new HidStroke(MOD_LSHIFT, 0x20));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_STAR, new HidStroke(MOD_LSHIFT, 0x25));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_PLUS, new HidStroke(MOD_LSHIFT, 0x2E));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_CTRL_LEFT, new HidStroke(MOD_LCTRL, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_CTRL_RIGHT, new HidStroke(MOD_RCTRL, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_SHIFT_LEFT, new HidStroke(MOD_LSHIFT, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_SHIFT_RIGHT, new HidStroke(MOD_RSHIFT, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_ALT_LEFT, new HidStroke(MOD_LALT, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_ALT_RIGHT, new HidStroke(MOD_RALT, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_META_LEFT, new HidStroke(MOD_LMETA, 0));
        SPECIAL_STROKES.put(KeyEvent.KEYCODE_META_RIGHT, new HidStroke(MOD_RMETA, 0));

        // Cache strokes from the shared ASCII mapping; character taps allocate nothing.
        for (char c = 32; c <= 126; c++) {
            AsciiKeyMap.Stroke stroke = AsciiKeyMap.fromChar(c);
            CHAR_TO_STROKE[c - 32] = fromKeyCode(stroke.keyCode, stroke.metaState);
        }
    }

    private HidKeyMap() {}

    static HidStroke fromKeyCode(int keyCode, int metaState) {
        HidStroke special = SPECIAL_STROKES.get(keyCode);
        Integer usage = KEYCODE_TO_USAGE.get(keyCode);
        if (special == null && usage == null) return null;
        int mod = modifiers(metaState);
        return special == null ? new HidStroke(mod, usage)
            : new HidStroke(mod | (special.modifiers & 0xFF), special.usage & 0xFF);
    }

    private static int modifiers(int meta) {
        return modifier(meta, KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_LEFT_ON,
                    KeyEvent.META_CTRL_RIGHT_ON, MOD_LCTRL, MOD_RCTRL)
            | modifier(meta, KeyEvent.META_SHIFT_ON, KeyEvent.META_SHIFT_LEFT_ON,
                    KeyEvent.META_SHIFT_RIGHT_ON, MOD_LSHIFT, MOD_RSHIFT)
            | modifier(meta, KeyEvent.META_ALT_ON, KeyEvent.META_ALT_LEFT_ON,
                    KeyEvent.META_ALT_RIGHT_ON, MOD_LALT, MOD_RALT)
            | modifier(meta, KeyEvent.META_META_ON, KeyEvent.META_META_LEFT_ON,
                    KeyEvent.META_META_RIGHT_ON, MOD_LMETA, MOD_RMETA);
    }

    private static int modifier(int meta, int generic, int left, int right, int leftBit, int rightBit) {
        int bits = ((meta & left) != 0 ? leftBit : 0) | ((meta & right) != 0 ? rightBit : 0);
        return bits == 0 && (meta & generic) != 0 ? leftBit : bits;
    }

    static HidStroke fromChar(char c) {
        return c < 32 || c > 126 ? null : CHAR_TO_STROKE[c - 32];
    }
}
