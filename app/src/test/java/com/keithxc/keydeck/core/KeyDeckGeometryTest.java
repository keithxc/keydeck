package com.keithxc.keydeck.core;

import com.keithxc.keydeck.keyboard.KeyModel;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class KeyDeckGeometryTest {
    private static final float EPS = 0.001f;

    @Test public void qhdGboardRetainsExistingS24UltraBaseline() {
        KeyDeckGeometry g = new KeyDeckGeometry(1030, 56, 3.75f, true);
        assertEquals(1f, g.scale, EPS);
        assertEquals(165f, g.bottomChin, EPS);
        assertEquals(10f, g.topPadding, EPS);
        assertEquals(22f, g.statusBarHeight, EPS);
        assertEquals(103.8f, g.utilityHeight, EPS);
        assertEquals(151.8f, g.keyAreaTop, EPS);
        assertEquals(175.3f, g.rowHeight, EPS);
        assertEquals(18f, g.sidePadding, EPS);
        assertEquals(16f, g.gapX, EPS);
        assertEquals(28f, g.gapY, EPS);
        float keyHeight = g.rowHeight - g.gapY;
        assertEquals(147.3f, keyHeight, EPS);
        assertEquals(30f, KeyDeckGeometry.utilityTextSize(g.utilityHeight - 4), EPS);
        assertEquals(56f, KeyDeckGeometry.keyTextSize(keyHeight, false), EPS);
        assertEquals(36f, KeyDeckGeometry.keyTextSize(keyHeight, true), EPS);
        assertEquals(46f, KeyDeckGeometry.enterTextSize(keyHeight), EPS);
        assertEquals(34f, KeyDeckGeometry.symbolTextSize(keyHeight), EPS);
        assertEquals(28f, KeyDeckGeometry.spaceTextSize(500, keyHeight), EPS);
        assertEquals(22f, KeyDeckGeometry.hintTextSize(keyHeight), EPS);
    }

    @Test public void fhdGboardRetainsResponsiveHeightAndTextSizes() {
        KeyDeckGeometry g = new KeyDeckGeometry(772, 56, 2.8125f, true);
        assertEquals(0.7495146f, g.scale, EPS);
        assertEquals(124f, g.bottomChin, EPS);
        assertEquals(77.76f, g.utilityHeight, EPS);
        assertEquals(113.7367f, g.keyAreaTop, EPS);
        assertEquals(131.31728f, g.rowHeight, EPS);
        assertEquals(13.491262f, g.sidePadding, EPS);
        assertEquals(11.992233f, g.gapX, EPS);
        assertEquals(20.986408f, g.gapY, EPS);
        float keyHeight = g.rowHeight - g.gapY;
        assertEquals(110.33087f, keyHeight, EPS);
        assertEquals(26.5536f, KeyDeckGeometry.utilityTextSize(g.utilityHeight - 4), EPS);
        assertEquals(52.95882f, KeyDeckGeometry.keyTextSize(keyHeight, false), EPS);
        assertEquals(36f, KeyDeckGeometry.keyTextSize(keyHeight, true), EPS);
        assertEquals(46f, KeyDeckGeometry.enterTextSize(keyHeight), EPS);
        assertEquals(34f, KeyDeckGeometry.symbolTextSize(keyHeight), EPS);
        assertEquals(22f, KeyDeckGeometry.hintTextSize(keyHeight), EPS);
        assertEquals(24.48f, KeyDeckGeometry.spaceTextSize(360, keyHeight), EPS);
    }

    @Test public void obsidianRetainsBothResolutionBaselines() {
        KeyDeckGeometry qhd = new KeyDeckGeometry(1030, 56, 3.75f, false);
        assertEquals(155.8f, qhd.keyAreaTop, EPS);
        assertEquals(175.3f, qhd.rowHeight, EPS);
        assertEquals(14f, qhd.sidePadding, EPS);
        assertEquals(10f, qhd.gapX, EPS);
        assertEquals(12f, qhd.gapY, EPS);
        KeyDeckGeometry fhd = new KeyDeckGeometry(772, 56, 2.8125f, false);
        assertEquals(116.73476f, fhd.keyAreaTop, EPS);
        assertEquals(131.31728f, fhd.rowHeight, EPS);
        assertEquals(10.493204f, fhd.sidePadding, EPS);
        assertEquals(7.4951458f, fhd.gapX, EPS);
        assertEquals(8.994175f, fhd.gapY, EPS);
    }

    @Test public void navigationInsetAndScaleClampsRemainStable() {
        KeyDeckGeometry largeInset = new KeyDeckGeometry(772, 200, 2.8125f, true);
        assertEquals(200f, largeInset.bottomChin, EPS);
        assertTrue(largeInset.rowHeight > largeInset.gapY);
        KeyDeckGeometry small = new KeyDeckGeometry(500, 56, 2f, true);
        assertEquals(0.62f, small.scale, EPS);
        assertEquals(88f, small.bottomChin, EPS);
        KeyDeckGeometry tall = new KeyDeckGeometry(1300, 56, 4f, true);
        assertEquals(1f, tall.scale, EPS);
        assertEquals(168f, tall.bottomChin, EPS);
    }

    @Test public void allTypographyBranchesShrinkOnCompressedKeycaps() {
        assertEquals(14.4f, KeyDeckGeometry.utilityTextSize(40), EPS);
        assertEquals(11.2f, KeyDeckGeometry.spaceTextSize(200, 40), EPS);
        assertEquals(6.8f, KeyDeckGeometry.spaceTextSize(100, 100), EPS);
        assertEquals(16.8f, KeyDeckGeometry.enterTextSize(40), EPS);
        assertEquals(13.6f, KeyDeckGeometry.symbolTextSize(40), EPS);
        assertEquals(19.2f, KeyDeckGeometry.keyTextSize(40, false), EPS);
        assertEquals(14.4f, KeyDeckGeometry.keyTextSize(40, true), EPS);
        assertEquals(8.4f, KeyDeckGeometry.hintTextSize(40), EPS);
    }

    @Test public void actualFirstAndWeightedSpaceRowsKeepWidthsAtBothResolutions() {
        List<List<KeyModel.KeyDef>> rows = KeyModel.buildQwertyRows();
        KeyDeckGeometry qhd = new KeyDeckGeometry(1030, 56, 3.75f, true);
        KeyDeckGeometry fhd = new KeyDeckGeometry(772, 56, 2.8125f, true);
        assertEquals(126f, widthOf(rows.get(0), KeyModel.Kind.CHAR, 1440, qhd), EPS);
        assertEquals(94.50874f, widthOf(rows.get(0), KeyModel.Kind.CHAR, 1080, fhd), EPS);
        float qhdSpace = widthOf(rows.get(3), KeyModel.Kind.SPACE, 1440, qhd);
        float fhdSpace = widthOf(rows.get(3), KeyModel.Kind.SPACE, 1080, fhd);
        assertEquals(425.1f, qhdSpace, EPS);
        assertEquals(318.84583f, fhdSpace, EPS);
        assertEquals(28f, KeyDeckGeometry.spaceTextSize(qhdSpace, qhd.rowHeight - qhd.gapY), EPS);
        assertEquals(21.681517f, KeyDeckGeometry.spaceTextSize(fhdSpace, fhd.rowHeight - fhd.gapY), EPS);
        assertTrue(fhdSpace > 3f * widthOf(rows.get(0), KeyModel.Kind.CHAR, 1080, fhd));
    }

    private static float widthOf(List<KeyModel.KeyDef> row, KeyModel.Kind kind, int width,
            KeyDeckGeometry geometry) {
        float total = 0f;
        for (KeyModel.KeyDef key : row) total += key.weight;
        float available = KeyDeckGeometry.availableRowWidth(geometry.sidePadding,
            width - geometry.sidePadding, row.size(), geometry.gapX);
        for (KeyModel.KeyDef key : row) {
            if (key.kind == kind) return KeyDeckGeometry.keyWidth(available, key.weight, total);
        }
        throw new AssertionError("Missing key " + kind);
    }
}
