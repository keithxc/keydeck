package com.keithxc.keydeck.daemon;

import android.view.KeyEvent;
import com.keithxc.keydeck.keyboard.AsciiKeyMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class HidKeyMapTest {
    private static void stroke(HidKeyMap.HidStroke s, int mod, int usage) {
        assertNotNull(s);
        assertEquals(mod, s.modifiers & 255);
        assertEquals(usage, s.usage & 255);
    }

    @Test public void everyPrintableAsciiHasExactUsKeyboardStroke() {
        for (char c = 32; c <= 126; c++) assertNotNull("ASCII " + (int)c, HidKeyMap.fromChar(c));
        for (int i = 0; i < 26; i++) {
            stroke(HidKeyMap.fromChar((char)('a' + i)), 0, 4 + i);
            stroke(HidKeyMap.fromChar((char)('A' + i)), 2, 4 + i);
        }
        String plain = "1234567890-=[]\\;'`,./";
        String shifted = "!@#$%^&*()_+{}|:\"~<>?";
        int[] usages = {30,31,32,33,34,35,36,37,38,39,45,46,47,48,49,51,52,53,54,55,56};
        for (int i = 0; i < plain.length(); i++) {
            assertEquals("usage for " + plain.charAt(i), usages[i], HidKeyMap.fromChar(plain.charAt(i)).usage & 255);
            assertEquals("usage for " + shifted.charAt(i), usages[i], HidKeyMap.fromChar(shifted.charAt(i)).usage & 255);
            stroke(HidKeyMap.fromChar(plain.charAt(i)), 0, usages[i]);
            stroke(HidKeyMap.fromChar(shifted.charAt(i)), 2, usages[i]);
        }
        stroke(HidKeyMap.fromChar(' '), 0, 44);
        for (char c : new char[]{0, '\n', '\t', '\b', 127, '中', '\uD83D'}) assertNull(HidKeyMap.fromChar(c));
    }

    @Test public void allSupportedKeycodeFamiliesAndDescriptorBounds() {
        for (int i = 0; i < 26; i++) stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_A+i, 0), 0, 4+i);
        for (int i = 1; i <= 9; i++) {
            stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_0+i, 0), 0, 29+i);
            stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_NUMPAD_0+i, 0), 0, 88+i);
        }
        stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_0,0),0,39);
        stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_NUMPAD_0,0),0,98);
        for (int i = 0; i < 12; i++) stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_F1+i,0),0,58+i);
        int[][] pairs = {
            {KeyEvent.KEYCODE_ENTER, 0x28},
            {KeyEvent.KEYCODE_ESCAPE, 0x29},
            {KeyEvent.KEYCODE_DEL, 0x2A},
            {KeyEvent.KEYCODE_TAB, 0x2B},
            {KeyEvent.KEYCODE_SPACE, 0x2C},
            {KeyEvent.KEYCODE_MINUS, 0x2D},
            {KeyEvent.KEYCODE_EQUALS, 0x2E},
            {KeyEvent.KEYCODE_LEFT_BRACKET, 0x2F},
            {KeyEvent.KEYCODE_RIGHT_BRACKET, 0x30},
            {KeyEvent.KEYCODE_BACKSLASH, 0x31},
            {KeyEvent.KEYCODE_SEMICOLON, 0x33},
            {KeyEvent.KEYCODE_APOSTROPHE, 0x34},
            {KeyEvent.KEYCODE_GRAVE, 0x35},
            {KeyEvent.KEYCODE_COMMA, 0x36},
            {KeyEvent.KEYCODE_PERIOD, 0x37},
            {KeyEvent.KEYCODE_SLASH, 0x38},
            {KeyEvent.KEYCODE_CAPS_LOCK, 0x39},
            {KeyEvent.KEYCODE_SYSRQ, 0x46},
            {KeyEvent.KEYCODE_SCROLL_LOCK, 0x47},
            {KeyEvent.KEYCODE_BREAK, 0x48},
            {KeyEvent.KEYCODE_INSERT, 0x49},
            {KeyEvent.KEYCODE_MOVE_HOME, 0x4A},
            {KeyEvent.KEYCODE_PAGE_UP, 0x4B},
            {KeyEvent.KEYCODE_FORWARD_DEL, 0x4C},
            {KeyEvent.KEYCODE_MOVE_END, 0x4D},
            {KeyEvent.KEYCODE_PAGE_DOWN, 0x4E},
            {KeyEvent.KEYCODE_DPAD_RIGHT, 0x4F},
            {KeyEvent.KEYCODE_DPAD_LEFT, 0x50},
            {KeyEvent.KEYCODE_DPAD_DOWN, 0x51},
            {KeyEvent.KEYCODE_DPAD_UP, 0x52},
            {KeyEvent.KEYCODE_NUM_LOCK, 0x53},
            {KeyEvent.KEYCODE_NUMPAD_DIVIDE, 0x54},
            {KeyEvent.KEYCODE_NUMPAD_MULTIPLY, 0x55},
            {KeyEvent.KEYCODE_NUMPAD_SUBTRACT, 0x56},
            {KeyEvent.KEYCODE_NUMPAD_ADD, 0x57},
            {KeyEvent.KEYCODE_NUMPAD_ENTER, 0x58},
            {KeyEvent.KEYCODE_NUMPAD_DOT, 0x63},
            {KeyEvent.KEYCODE_MENU, 0x65}
        };
        for (int[] pair : pairs) {
            HidKeyMap.HidStroke actual = HidKeyMap.fromKeyCode(pair[0],0);
            assertNotNull("Android keycode " + pair[0], actual);
            assertEquals("modifiers for keycode " + pair[0], 0, actual.modifiers & 255);
            assertEquals("usage for keycode " + pair[0], pair[1], actual.usage & 255);
        }
        for (int code = 0; code < 400; code++) {
            HidKeyMap.HidStroke s = HidKeyMap.fromKeyCode(code, 0);
            if (s != null) assertTrue((s.usage & 255) <= 0x65);
        }
        for (int code : new int[]{-1,0,KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_HOME,KeyEvent.KEYCODE_VOLUME_UP,999})
            assertNull(HidKeyMap.fromKeyCode(code, 0));
    }

    @Test public void allEightDirectionalModifierBitsAndGenericFallbacks() {
        int[] meta = {KeyEvent.META_CTRL_LEFT_ON,KeyEvent.META_SHIFT_LEFT_ON,KeyEvent.META_ALT_LEFT_ON,
            KeyEvent.META_META_LEFT_ON,KeyEvent.META_CTRL_RIGHT_ON,KeyEvent.META_SHIFT_RIGHT_ON,
            KeyEvent.META_ALT_RIGHT_ON,KeyEvent.META_META_RIGHT_ON};
        for (int bits = 0; bits < 256; bits++) {
            int androidMeta = 0;
            for (int i = 0; i < 8; i++) if ((bits & (1<<i)) != 0) androidMeta |= meta[i];
            stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_A,androidMeta),bits,4);
        }
        int generic = KeyEvent.META_CTRL_ON|KeyEvent.META_ALT_ON|KeyEvent.META_SHIFT_ON|KeyEvent.META_META_ON;
        stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_A,generic),15,4);
        int right = KeyEvent.META_CTRL_RIGHT_ON|KeyEvent.META_ALT_RIGHT_ON|KeyEvent.META_SHIFT_RIGHT_ON|KeyEvent.META_META_RIGHT_ON;
        stroke(HidKeyMap.fromKeyCode(KeyEvent.KEYCODE_A,generic|right),240,4);
        int[] codes = {KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.KEYCODE_META_RIGHT};
        for (int i = 0; i < codes.length; i++) stroke(HidKeyMap.fromKeyCode(codes[i],0),1<<i,0);
    }

    @Test public void everyAsciiInjectionFallbackMatchesDirectHidStroke() {
        for (char c=32; c<=126; c++) {
            AsciiKeyMap.Stroke androidStroke=AsciiKeyMap.fromChar(c);
            assertNotNull("ASCII fallback " + c,androidStroke);
            HidKeyMap.HidStroke direct=HidKeyMap.fromChar(c);
            HidKeyMap.HidStroke routed=HidKeyMap.fromKeyCode(androidStroke.keyCode,androidStroke.metaState);
            assertNotNull("HID routed " + c,routed);
            assertEquals("ASCII usage " + c,direct.usage,routed.usage);
            assertEquals("ASCII modifiers " + c,direct.modifiers,routed.modifiers);
        }
        for (char c : new char[]{0,'\n',127,'中','\uD83D'}) assertNull(AsciiKeyMap.fromChar(c));
    }

    @Test public void androidSymbolKeysCarryImpliedShiftAlongsideExplicitModifiers() {
        int[][] pairs = {{KeyEvent.KEYCODE_AT,31},{KeyEvent.KEYCODE_POUND,32},
            {KeyEvent.KEYCODE_STAR,37},{KeyEvent.KEYCODE_PLUS,46}};
        for (int[] p : pairs) {
            assertNotNull("symbol keycode " + p[0], HidKeyMap.fromKeyCode(p[0],0));
            stroke(HidKeyMap.fromKeyCode(p[0],KeyEvent.META_CTRL_ON),3,p[1]);
        }
    }
}
