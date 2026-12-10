package com.keithxc.keydeck.daemon;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UhidKeyboardTest {
    private static class Recorder implements UhidKeyboard.EventWriter {
        final List<String> events = new ArrayList<>();
        int calls, failAt = -1;
        public void write(byte[] event) throws IOException {
            calls++;
            if (calls == failAt) throw new IOException("deterministic failure");
            ByteBuffer bytes = ByteBuffer.wrap(event).order(ByteOrder.LITTLE_ENDIAN);
            int type = bytes.getInt();
            if (type == 1) { assertEquals(4,event.length); events.add("destroy"); return; }
            assertEquals(12,type);
            assertEquals(8,bytes.getShort());
            byte[] report = new byte[8]; bytes.get(report);
            assertEquals(14,event.length);
            for (int i : new int[]{1,3,4,5,6,7}) assertEquals(0,report[i]);
            events.add((report[0]&255)+":"+(report[2]&255));
        }
    }

    @Test public void chordPressReleaseOrderAndPlainKeyFollowup() {
        Recorder r = new Recorder();
        List<Long> sleeps = new ArrayList<>();
        UhidKeyboard k = new UhidKeyboard(r,sleeps::add);
        assertTrue(k.tapStroke(new HidKeyMap.HidStroke(5,4)));
        assertTrue(k.tapStroke(new HidKeyMap.HidStroke(0,5)));
        assertEquals(Arrays.asList("5:0","5:4","5:0","0:0","0:5","0:0"),r.events);
        assertEquals(Arrays.asList(6L,6L),sleeps);
    }

    @Test public void modifierOnlyAndNullStroke() {
        Recorder r = new Recorder();
        UhidKeyboard k = new UhidKeyboard(r,ms -> {});
        assertFalse(k.tapStroke(null));
        assertTrue(r.events.isEmpty());
        assertTrue(k.tapModifierOnly(0xA0));
        assertEquals(Arrays.asList("160:0","0:0"),r.events);
    }

    @Test public void everyChordWriteFailureAttemptsNeutralAndBrokenReleaseDestroysDevice() {
        for (int failure = 1; failure <= 4; failure++) {
            Recorder r = new Recorder(); r.failAt = failure;
            UhidKeyboard k = new UhidKeyboard(r,ms -> {});
            assertFalse("write "+failure,k.tapStroke(new HidKeyMap.HidStroke(3,4)));
            assertTrue(r.events.contains("0:0"));
            if (failure == 4) {
                assertFalse(k.isOpen());
                assertEquals("destroy",r.events.get(r.events.size()-1));
            } else {
                assertTrue(k.isOpen());
                assertEquals("0:0",r.events.get(r.events.size()-1));
            }
        }
    }

    @Test public void failedIntermediateReleaseWithNeutralSuccessAllowsNextPlainKey() {
        Recorder r=new Recorder(); r.failAt=3;
        UhidKeyboard k=new UhidKeyboard(r,ms -> {});
        assertFalse(k.tapStroke(new HidKeyMap.HidStroke(3,4)));
        assertTrue(k.isOpen());
        assertEquals("0:0",r.events.get(r.events.size()-1));
        assertTrue(k.tapStroke(new HidKeyMap.HidStroke(0,5)));
        assertEquals(Arrays.asList("3:0","3:4","0:0","0:5","0:0"),r.events);
    }

    @Test public void interruptionReleasesKeyAndPreservesInterruptFlag() {
        Recorder r = new Recorder();
        UhidKeyboard k = new UhidKeyboard(r,ms -> { throw new InterruptedException(); });
        try {
            assertFalse(k.tapStroke(new HidKeyMap.HidStroke(2,4)));
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(Arrays.asList("2:0","2:4","2:0","0:0"),r.events);
        } finally { Thread.interrupted(); }
    }

    @Test public void closeIsNeutralThenDestroyAndIdempotent() {
        Recorder r = new Recorder();
        UhidKeyboard k = new UhidKeyboard(r,ms -> {});
        k.close(); k.close();
        assertFalse(k.isOpen());
        assertFalse(k.open());
        assertFalse(k.tapModifierOnly(1));
        assertEquals(Arrays.asList("0:0","destroy"),r.events);
    }
}
