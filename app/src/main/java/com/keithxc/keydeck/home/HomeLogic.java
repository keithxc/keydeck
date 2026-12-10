package com.keithxc.keydeck.home;

import android.view.KeyEvent;

/** Shared pure decisions for Home keyboard navigation and the A-Z wave rail. */
final class HomeLogic {
    private HomeLogic() {}

    static String deleteLastCodePoint(String query) {
        return query.isEmpty() ? query : query.substring(0, query.offsetByCodePoints(query.length(), -1));
    }

    static int moveSelection(int selected, int count, int pinnedCount, int key) {
        if (count == 0) return 0;
        selected = clamp(selected, 0, count - 1);
        int step = selected < pinnedCount ? 4 : 1;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) selected--;
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) selected++;
        else if (key == KeyEvent.KEYCODE_DPAD_UP) selected -= step;
        else if (key == KeyEvent.KEYCODE_DPAD_DOWN) selected += step;
        return clamp(selected, 0, count - 1);
    }

    static float railPadding(float height) { return Math.min(26f, Math.max(0f, height / 4f)); }
    static float railHeight(float height) {
        return height > 0f ? height - 2f * railPadding(height) : 1f;
    }

    static int railBucket(float y, float height, int count) {
        if (count <= 0) return -1;
        float usable = railHeight(height);
        float relative = Math.max(0f, Math.min(usable, y - railPadding(height)));
        return clamp((int) (relative / (usable / count)), 0, count - 1);
    }

    static int railApp(float y, float height, int bucketCount, int appCount) {
        if (appCount <= 0 || bucketCount <= 0) return -1;
        float usable = railHeight(height);
        if (y >= railPadding(height) + usable) return appCount - 1;
        float relative = Math.max(0f, Math.min(usable, y - railPadding(height)));
        float slot = usable / bucketCount;
        int bucket = railBucket(y, height, bucketCount);
        float fraction = Math.max(0f, Math.min(1f, (relative - bucket * slot) / slot));
        return clamp((int) (fraction * appCount), 0, appCount - 1);
    }

    static int fineApp(int anchor, float deltaY, int count) {
        if (count <= 0) return -1;
        return (int) Math.max(0L, Math.min(count - 1L, (long) anchor + Math.round(deltaY / 96f)));
    }

    static String truncateTitle(String title, int maxCodePoints) {
        if (title.codePointCount(0, title.length()) <= maxCodePoints) return title;
        return title.substring(0, title.offsetByCodePoints(0, maxCodePoints - 1)) + "…";
    }

    private static int clamp(int n, int low, int high) { return Math.max(low, Math.min(high, n)); }
}
