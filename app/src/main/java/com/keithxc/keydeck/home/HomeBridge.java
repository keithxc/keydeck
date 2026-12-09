package com.keithxc.keydeck.home;

import android.os.Handler;
import android.os.Looper;

/**
 * Zero-latency in-process event bridge between DeckOverlayService (Resting Keyboard Deck)
 * and KeyDeckHomeActivity when KeyDeck Home is the active foreground screen.
 */
public final class HomeBridge {
    public interface HomeReceiver {
        void onHomeChar(String text);
        void onHomeDelete();
        void onHomeClear();
        void onHomeArrow(int keyCode);
        void onHomeEnter();
        void onHomeScroll(float vDelta);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile HomeReceiver activeReceiver = null;
    private static volatile Runnable onHomeResumedCallback = null;

    private HomeBridge() {}

    public static void attach(HomeReceiver receiver) {
        activeReceiver = receiver;
        Runnable cb = onHomeResumedCallback;
        if (cb != null) {
            MAIN.post(cb);
        }
    }

    public static void detach(HomeReceiver receiver) {
        if (activeReceiver == receiver) {
            activeReceiver = null;
        }
    }

    public static void setOnHomeResumedCallback(Runnable callback) {
        onHomeResumedCallback = callback;
    }

    public static boolean isHomeActive() {
        return activeReceiver != null;
    }

    public static boolean dispatchChar(String text) {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(() -> r.onHomeChar(text));
        return true;
    }

    public static boolean dispatchDelete() {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(r::onHomeDelete);
        return true;
    }

    public static boolean dispatchClear() {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(r::onHomeClear);
        return true;
    }

    public static boolean dispatchArrow(int keyCode) {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(() -> r.onHomeArrow(keyCode));
        return true;
    }

    public static boolean dispatchEnter() {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(r::onHomeEnter);
        return true;
    }

    public static boolean dispatchScroll(float vDelta) {
        HomeReceiver r = activeReceiver;
        if (r == null) return false;
        MAIN.post(() -> r.onHomeScroll(vDelta));
        return true;
    }
}
