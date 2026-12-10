package com.keithxc.keydeck.core;

/** Existing v0.4.5 pixel geometry and typography, shared with host regression tests. */
public final class KeyDeckGeometry {
    public final float scale, bottomChin, topPadding, statusBarHeight, utilityHeight;
    public final float keyAreaTop, rowHeight, sidePadding, gapX, gapY;

    public KeyDeckGeometry(int height, int navInset, float density, boolean gboard) {
        scale = Math.max(0.62f, Math.min(1f, height / 1030f));
        float minChin = Math.min(KeyDeckConfig.MIN_IME_CHIN_PX, Math.round(44f * density));
        bottomChin = Math.max(navInset, minChin);
        float usable = Math.max(300f, height - bottomChin);
        topPadding = (gboard ? 10f : 8f) * scale;
        statusBarHeight = (gboard ? 22f : 34f) * scale;
        utilityHeight = Math.max(62f, usable * 0.12f);
        keyAreaTop = topPadding + statusBarHeight + utilityHeight + (gboard ? 16f : 10f) * scale;
        rowHeight = (usable - keyAreaTop - (gboard ? 12f : 8f) * scale) / 4f;
        sidePadding = (gboard ? 18f : 14f) * scale;
        gapX = (gboard ? 16f : 10f) * scale;
        gapY = (gboard ? 28f : 12f) * scale;
    }

    public static float utilityTextSize(float height) { return Math.min(30f, height * 0.36f); }
    public static float spaceTextSize(float width, float height) {
        return Math.min(28f, Math.min(height * 0.28f, width * 0.068f));
    }
    public static float enterTextSize(float height) { return Math.min(46f, height * 0.42f); }
    public static float symbolTextSize(float height) { return Math.min(34f, height * 0.34f); }
    public static float keyTextSize(float height, boolean multipleCharacters) {
        return multipleCharacters ? Math.min(36f, height * 0.36f) : Math.min(56f, height * 0.48f);
    }
    public static float hintTextSize(float height) { return Math.min(22f, height * 0.21f); }

    public static float availableRowWidth(float left, float right, int keyCount, float gapX) {
        return (right - left) - gapX * (keyCount - 1);
    }

    public static float keyWidth(float availableWidth, float weight, float totalWeight) {
        return availableWidth * (weight / totalWeight);
    }
}
