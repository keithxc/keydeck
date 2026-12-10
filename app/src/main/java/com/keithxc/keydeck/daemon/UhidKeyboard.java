package com.keithxc.keydeck.daemon;

import android.system.Os;
import android.system.OsConstants;
import java.io.FileDescriptor;
import java.io.IOException;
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

    interface EventWriter { void write(byte[] event) throws Exception; }
    interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final EventWriter eventWriter;
    private final boolean ownsDevice;
    private final Sleeper sleeper;
    private FileDescriptor fd;

    UhidKeyboard() {
        this.eventWriter = event -> {
            if (Os.write(fd, event, 0, event.length) != event.length) throw new IOException("Short UHID write");
        };
        this.ownsDevice = true;
        this.sleeper = Thread::sleep;
    }

    /** Deterministic transport seam; production and tests use identical report serialization. */
    UhidKeyboard(EventWriter writer, Sleeper sleeper) {
        this.eventWriter = java.util.Objects.requireNonNull(writer);
        this.ownsDevice = false;
        this.sleeper = java.util.Objects.requireNonNull(sleeper);
        this.open = true;
    }

    private volatile boolean open = false;

    synchronized boolean open() {
        if (isOpen()) return true;
        if (!ownsDevice) return false;
        try {
            fd = Os.open("/dev/uhid", OsConstants.O_RDWR | OsConstants.O_CLOEXEC, 0);
            byte[] createEv = buildCreate2Event();
            writeEvent(createEv);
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
        return open;
    }

    synchronized boolean tapStroke(HidKeyMap.HidStroke stroke) {
        if (!isOpen() || stroke == null) return false;
        boolean success = false;
        try {
            // Establish modifiers before the key, and release the key before modifiers.
            if (stroke.modifiers != 0 && stroke.usage != 0) sendReport(stroke.modifiers, (byte) 0);
            sendReport(stroke.modifiers, stroke.usage);
            sleeper.sleep(6);
            success = true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            // The finally block still releases a partially delivered chord.
        } finally {
            if (stroke.modifiers != 0 && stroke.usage != 0) {
                try { sendReport(stroke.modifiers, (byte) 0); }
                catch (Exception failure) { success = false; }
            }
            try { sendReport((byte) 0, (byte) 0); }
            catch (Exception failure) {
                success = false;
                close(); // Destroy only when neutral delivery fails and host state is uncertain.
            }
        }
        return success;
    }

    synchronized boolean tapModifierOnly(int modMask) {
        return tapStroke(new HidKeyMap.HidStroke(modMask, 0));
    }

    synchronized void close() {
        if (!open && fd == null) return;
        if (isOpen()) {
            try { sendReport((byte) 0, (byte) 0); } catch (Exception ignored) { }
        }
        open = false;
        try {
            ByteBuffer buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
            buf.putInt(UHID_DESTROY);
            writeEvent(buf.array());
        } catch (Exception ignored) { }
        if (fd != null) {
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
        writeEvent(buf.array());
    }

    private void writeEvent(byte[] event) throws Exception {
        eventWriter.write(event);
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
        final FileDescriptor drainFd = fd;
        Thread t = new Thread(() -> {
            byte[] sink = new byte[UHID_EVENT_SIZE];
            while (open && fd == drainFd) {
                try {
                    int n = Os.read(drainFd, sink, 0, sink.length);
                    if (n <= 0) break;
                } catch (Throwable e) {
                    break;
                }
            }
            synchronized (UhidKeyboard.this) {
                if (fd == drainFd && open) close();
            }
        }, "KeyDeckUhidDrain");
        t.setDaemon(true);
        t.start();
    }
}
