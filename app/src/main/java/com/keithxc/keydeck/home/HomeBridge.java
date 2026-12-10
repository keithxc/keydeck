package com.keithxc.keydeck.home;

import android.os.Handler;
import android.os.Looper;
import java.util.function.Consumer;

/** In-process event bridge; queued work belongs to one foreground receiver session. */
public final class HomeBridge {
    public interface HomeReceiver {
        void onHomeChar(String text);
        void onHomeDelete();
        void onHomeClear();
        void onHomeArrow(int keyCode);
        void onHomeEnter();
        void onHomeScroll(float vDelta);
    }

    // Lazy initialization also keeps routing independent of an Android Looper on the host.
    private static final class MainHandler {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }
    static Router router = new Router(task -> MainHandler.INSTANCE.post(task));

    private HomeBridge() {}

    public static void attach(HomeReceiver receiver) { router.attach(receiver); }
    public static void detach(HomeReceiver receiver) { router.detach(receiver); }
    public static void setOnHomeResumedCallback(Runnable callback) { router.setCallback(callback); }
    public static boolean isHomeActive() { return router.isActive(); }
    public static boolean dispatchChar(String text) { return router.dispatch(r -> r.onHomeChar(text)); }
    public static boolean dispatchDelete() { return router.dispatch(HomeReceiver::onHomeDelete); }
    public static boolean dispatchClear() { return router.dispatch(HomeReceiver::onHomeClear); }
    public static boolean dispatchArrow(int code) { return router.dispatch(r -> r.onHomeArrow(code)); }
    public static boolean dispatchEnter() { return router.dispatch(HomeReceiver::onHomeEnter); }
    public static boolean dispatchScroll(float delta) { return router.dispatch(r -> r.onHomeScroll(delta)); }

    /** The production routing state, with only the scheduling boundary supplied by Android. */
    static final class Router {
        private final Consumer<Runnable> post;
        private HomeReceiver receiver;
        private Runnable callback;
        private long session;

        Router(Consumer<Runnable> post) { this.post = post; }

        synchronized void attach(HomeReceiver next) {
            if (receiver != next) session++;
            receiver = next;
            Runnable resumed = callback;
            long attachedSession = session;
            if (next != null && resumed != null) post.accept(() -> {
                synchronized (Router.this) {
                    if (session == attachedSession && receiver == next && callback == resumed) resumed.run();
                }
            });
        }

        synchronized void detach(HomeReceiver previous) {
            if (receiver == previous) {
                receiver = null;
                session++;
            }
        }

        synchronized void setCallback(Runnable next) { callback = next; }
        synchronized boolean isActive() { return receiver != null; }

        synchronized boolean dispatch(Consumer<HomeReceiver> event) {
            HomeReceiver target = receiver;
            if (target == null) return false;
            long eventSession = session;
            post.accept(() -> {
                synchronized (Router.this) {
                    if (session == eventSession && receiver == target) event.accept(target);
                }
            });
            return true;
        }
    }
}
