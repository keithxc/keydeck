package com.keithxc.keydeck.home;

import static org.junit.Assert.*;
import android.view.KeyEvent;
import org.junit.Test;

public class HomeLogicTest {
    @Test public void deletionRemovesWholeCodePointsAndStopsAtEmpty() {
        String query = "a😀中🚀";
        String[] expected = {"a😀中", "a😀", "a", "", ""};
        for (String next : expected) {
            query = HomeLogic.deleteLastCodePoint(query);
            assertEquals(next, query);
        }
    }

    @Test public void titleEllipsisNeverSplitsSupplementaryCharacters() {
        assertEquals("😀😀…", HomeLogic.truncateTitle("😀😀😀😀", 3));
        assertEquals("😀中", HomeLogic.truncateTitle("😀中", 3));
    }

    @Test public void arrowMovementUsesGridOnlyForPinnedItemsAndClampsAtEdges() {
        assertEquals(4, HomeLogic.moveSelection(0, 10, 5, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(8, HomeLogic.moveSelection(4, 10, 5, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(6, HomeLogic.moveSelection(5, 10, 5, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(0, HomeLogic.moveSelection(2, 10, 5, KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(1, HomeLogic.moveSelection(0, 10, 0, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(0, HomeLogic.moveSelection(0, 10, 0, KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(0, HomeLogic.moveSelection(0, 10, 5, KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(9, HomeLogic.moveSelection(9, 10, 5, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(0, HomeLogic.moveSelection(100, 0, 0, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(0, HomeLogic.moveSelection(0, 1, 0, KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(3, HomeLogic.moveSelection(3, 10, 0, KeyEvent.KEYCODE_ENTER));
    }

    @Test public void railHasNoSelectionWithoutBucketsOrApps() {
        assertEquals(-1, HomeLogic.railBucket(0, 800, 0));
        assertEquals(-1, HomeLogic.railApp(0, 800, 0, 10));
        assertEquals(-1, HomeLogic.railApp(0, 800, 26, 0));
        assertEquals(-1, HomeLogic.fineApp(0, 1000, 0));
    }

    @Test public void railBoundaryCoordinatesStayWithinValidIndicesIncludingShortRails() {
        for (float height : new float[] {0, 0.5f, 1, 24, 50, 100, 172, 800, 2400}) {
            for (int buckets : new int[] {1, 2, 26, 28}) {
                assertEquals(0, HomeLogic.railBucket(-10000, height, buckets));
                assertEquals(buckets - 1, HomeLogic.railBucket(height + 10000, height, buckets));
                if (height > 0) {
                    assertEquals(buckets - 1, HomeLogic.railBucket(height, height, buckets));
                    assertEquals(1999, HomeLogic.railApp(height, height, buckets, 2000));
                    float trackBottom = HomeLogic.railPadding(height) + HomeLogic.railHeight(height);
                    assertTrue(trackBottom <= height);
                    assertEquals(buckets - 1, HomeLogic.railBucket(trackBottom, height, buckets));
                    assertEquals(1999, HomeLogic.railApp(trackBottom, height, buckets, 2000));
                }
                for (float y = -50; y <= height + 50; y += 3.25f) {
                    int b = HomeLogic.railBucket(y, height, buckets);
                    int a = HomeLogic.railApp(y, height, buckets, 17);
                    assertTrue(b >= 0 && b < buckets);
                    assertTrue(a >= 0 && a < 17);
                }
            }
        }
    }

    @Test public void railMapsEveryBucketAndAppInOrderUsingSameDrawingTrack() {
        float height = 852;
        float slot = HomeLogic.railHeight(height) / 26;
        float padding = HomeLogic.railPadding(height);
        for (int b = 0; b < 26; b++) {
            for (int a = 0; a < 5; a++) {
                float y = padding + (b + (a + 0.5f) / 5) * slot;
                assertEquals(b, HomeLogic.railBucket(y, height, 26));
                assertEquals(a, HomeLogic.railApp(y, height, 26, 5));
            }
        }
    }

    @Test public void fineScrubClampsWithoutOverflowAndKeepsComfortableStep() {
        assertEquals(2, HomeLogic.fineApp(2, 0, 10));
        assertEquals(3, HomeLogic.fineApp(2, 96, 10));
        assertEquals(1, HomeLogic.fineApp(2, -96, 10));
        assertEquals(9, HomeLogic.fineApp(2, Float.MAX_VALUE, 10));
        assertEquals(0, HomeLogic.fineApp(2, -Float.MAX_VALUE, 10));
        assertEquals(0, HomeLogic.fineApp(0, 960, 1));
    }
}
