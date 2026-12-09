package com.keithxc.keydeck.daemon;

import android.system.Os;
import android.system.OsConstants;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Pure-Java Linux /dev/uhid USB HID Boot Keyboard emulator running as uid=2000 (shell, group uhid).
 * Makes Android recognize KeyDeck as a real physical hardware keyboard so Gboard / Fcitx5 / Rime
 * automatically enter physical-keyboard mode (slim candidate bar, full Xiaohe Shuangpin & Ctrl combos,
 * no soft keyboard pop-up when show_ime_with_hard_keyboard=0).
 */
final class UhidKeyboard {
    private static final int UHID_DESTROY = 1;
    private static final int UHID_CREATE2 = 11;
    private static final int UHID_INPUT2 = 12;
    private static final short BUS_BLUETOOTH = 0x05;
    private static final int UHID_EVENT_SIZE = 4380;

    // Standard USB HID 1.11 Boot Keyboard Descriptor (63 bytes, 8-byte input report)
    private static final byte[] KEYBOARD_REPORT_DESC = new byte[]{
        (byte) 0x05, (byte) 0x01, // Usage Page (Generic Desktop)
        (byte) 0x09, (byte) 0x06, // Usage (Keyboard)
        (byte) 0xA1, (byte) 0x01, // Collection (Application)
        (byte) 0x05, (byte) 0x07, //   Usage Page (Key Codes)
        (byte) 0x19, (byte) 0xE0, //   Usage Minimum (224 - Left Ctrl)
        (byte) 0x29, (byte) 0xE7, //   Usage Maximum (231 - Right GUI)
        (byte) 0x15, (byte) 0x00, //   Logical Minimum (0)
        (byte) 0x25, (byte) 0x01, //   Logical Maximum (1)
        (byte) 0x75, (byte) 0x01, //   Report Size (1)
        (byte) 0x95, (byte) 0x08, //   Report Count (8)
        (byte) 0x81, (byte) 0x02, //   Input (Data, Variable, Absolute) - Modifier byte
        (byte) 0x95, (byte) 0x01, //   Report Count (1)
        (byte) 0x75, (byte) 0x08, //   Report Size (8)
        (byte) 0x81, (byte) 0x01, //   Input (Constant) - Reserved byte
        (byte) 0x95, (byte) 0x05, //   Report Count (5)
        (byte) 0x75, (byte) 0x01, //   Report Size (1)
        (byte) 0x05, (byte) 0x08, //   Usage Page (LEDs)
        (byte) 0x19, (byte) 0x01, //   Usage Minimum (1)
        (byte) 0x29, (byte) 0x05, //   Usage Maximum (5)
        (byte) 0x91, (byte) 0x02, //   Output (Data, Variable, Absolute) - LED report
        (byte) 0x95, (byte) 0x01, //   Report Count (1)
        (byte) 0x75, (byte) 0x03, //   Report Size (3)
        (byte) 0x91, (byte) 0x01, //   Output (Constant) - LED padding
        (byte) 0x95, (byte) 0x06, //   Report Count (6)
        (byte) 0x75, (byte) 0x08, //   Report Size (8)
        (byte) 0x15, (byte) 0x00, //   Logical Minimum (0)
        (byte) 0x25, (byte) 0x65, //   Logical Maximum (101)
        (byte) 0x05, (byte) 0x07, //   Usage Page (Key Codes)
        (byte) 0x19, (byte) 0x00, //   Usage Minimum (0)
        (byte) 0x29, (byte) 0x65, //   Usage Maximum (101)
        (byte) 0x81, (byte) 0x00, //   Input (Data, Array) - 6 key slots
        (byte) 0xC0               // End Collection
    };

    private FileDescriptor fd;
    private volatile boolean open = false;

    synchronized boolean open() {
        if (open && fd != null) return true;
        try {
            fd = Os.open("/dev/uhid", OsConstants.O_RDWR | OsConstants.O_CLOEXEC, 0);
            byte[] createEv = buildCreate2Event();
            Os.write(fd, createEv, 0, createEv.length);
            open = true;
            startDrainThread();
            return true;
        } catch (Throwable t) {
            System.err.println("UhidKeyboard: failed to open /dev/uhid: " + t);
            close();
            return false;
        }
    }

    boolean isOpen() {
        return open && fd != null;
    }

    synchronized boolean tapStroke(HidKeyMap.HidStroke stroke) {
        if (!open || fd == null || stroke == null) return false;
        try {
            sendReport(stroke.modifiers, stroke.usage);
            Thread.sleep(6);
            sendReport((byte) 0, (byte) 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    synchronized boolean tapModifierOnly(int modMask) {
        if (!open || fd == null) return false;
        try {
            sendReport((byte) modMask, (byte) 0);
            Thread.sleep(10);
            sendReport((byte) 0, (byte) 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    synchronized void close() {
        open = false;
        if (fd != null) {
            try {
                ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
                buf.putInt(UHID_DESTROY);
                Os.write(fd, buf.array(), 0, 4);
            } catch (Throwable ignored) {
            }
            try {
                Os.close(fd);
            } catch (Throwable ignored) {
            }
            fd = null;
        }
    }

    private void sendReport(byte modifiers, byte usage) throws Exception {
        byte[] report = new byte[]{modifiers, 0, usage, 0, 0, 0, 0, 0};
        ByteBuffer buf = ByteBuffer.allocate(4 + 2 + report.length).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(UHID_INPUT2);
        buf.putShort((short) report.length);
        buf.put(report);
        Os.write(fd, buf.array(), 0, buf.capacity());
    }

    private static byte[] buildCreate2Event() {
        ByteBuffer buf = ByteBuffer.allocate(UHID_EVENT_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(UHID_CREATE2); // offset 0..3

        putFixedString(buf, 4, 128, "KeyDeck Physical Keyboard");
        putFixedString(buf, 132, 64, "keydeck/uhid0");
        putFixedString(buf, 196, 64, "keydeck-kbd-01");

        buf.position(260);
        buf.putShort((short) KEYBOARD_REPORT_DESC.length); // rd_size (260..261)
        buf.putShort(BUS_BLUETOOTH);                       // bus (262..263) -> recognized as real external BT keyboard!
        buf.putInt(0x18D1);                                // vendor
        buf.putInt(0x4EE0);                                // product
        buf.putInt(1);                                     // version
        buf.putInt(0);                                     // country (US)
        buf.put(KEYBOARD_REPORT_DESC);                     // rd_data (280..)
        return buf.array();
    }

    private static void putFixedString(ByteBuffer buf, int offset, int maxLen, String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(bytes.length, maxLen - 1);
        buf.position(offset);
        buf.put(bytes, 0, len);
    }

    private void startDrainThread() {
        Thread t = new Thread(() -> {
            byte[] sink = new byte[UHID_EVENT_SIZE];
            while (open && fd != null) {
                try {
                    int n = Os.read(fd, sink, 0, sink.length);
                    if (n <= 0) break;
                } catch (Throwable e) {
                    break;
                }
            }
        }, "KeyDeckUhidDrain");
        t.setDaemon(true);
        t.start();
    }
}
