package com.keithxc.keydeck.home;

import static org.junit.Assert.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;

public class HomeBridgeTest {
    private ArrayDeque<Runnable> queue;
    private HomeBridge.Router router;
    private Receiver first;
    private HomeBridge.Router previous;

    @Before public void setUp() {
        queue = new ArrayDeque<>();
        router = new HomeBridge.Router(queue::add);
        first = new Receiver();
        previous = HomeBridge.router;
        HomeBridge.router = router;
    }
    @After public void tearDown() { HomeBridge.router = previous; }
    private void drain() { while (!queue.isEmpty()) queue.remove().run(); }

    @Test public void noReceiverReturnsFalseAndQueuesNothing() {
        assertFalse(HomeBridge.isHomeActive());
        assertFalse(HomeBridge.dispatchEnter());
        assertTrue(queue.isEmpty());
    }

    @Test public void asynchronousEventsPreservePayloadAndFifoOrder() {
        HomeBridge.attach(first);
        assertTrue(HomeBridge.isHomeActive());
        assertTrue(HomeBridge.dispatchChar("微信😀"));
        assertTrue(HomeBridge.dispatchDelete());
        assertTrue(HomeBridge.dispatchArrow(20));
        assertTrue(HomeBridge.dispatchEnter());
        assertTrue(HomeBridge.dispatchScroll(-1.25f));
        assertTrue(HomeBridge.dispatchClear());
        assertTrue(first.events.isEmpty());
        drain();
        assertEquals(Arrays.asList("char:微信😀", "delete", "arrow:20", "enter", "scroll:-1.25", "clear"), first.events);
    }

    @Test public void detachInvalidatesQueuedInputEvenWhenSameObjectReattaches() {
        HomeBridge.attach(first);
        HomeBridge.dispatchChar("stale");
        HomeBridge.detach(first);
        assertFalse(HomeBridge.isHomeActive());
        HomeBridge.attach(first);
        HomeBridge.dispatchChar("new");
        drain();
        assertEquals(Arrays.asList("char:new"), first.events);
    }

    @Test public void replacingReceiverDropsOldQueueAndOldDetachCannotDetachNewReceiver() {
        Receiver second = new Receiver();
        router.attach(first);
        router.dispatch(HomeBridge.HomeReceiver::onHomeEnter);
        router.attach(second);
        router.detach(first);
        assertTrue(router.isActive());
        router.dispatch(HomeBridge.HomeReceiver::onHomeDelete);
        drain();
        assertTrue(first.events.isEmpty());
        assertEquals(Arrays.asList("delete"), second.events);
    }

    @Test public void repeatedAttachDoesNotInvalidateCurrentSessionInput() {
        router.attach(first);
        router.dispatch(HomeBridge.HomeReceiver::onHomeEnter);
        router.attach(first);
        drain();
        assertEquals(Arrays.asList("enter"), first.events);
    }

    @Test public void resumedCallbackIsAsyncAndCannotOutliveItsForegroundSession() {
        List<String> calls = new ArrayList<>();
        router.setCallback(() -> calls.add("resumed"));
        router.attach(first);
        assertTrue(calls.isEmpty());
        router.detach(first);
        drain();
        assertTrue(calls.isEmpty());
        router.attach(first);
        drain();
        assertEquals(Arrays.asList("resumed"), calls);
        router.attach(first);
        router.setCallback(null);
        drain();
        assertEquals(Arrays.asList("resumed"), calls);
    }

    @Test public void callbackReplacementAndReceiverReplacementDiscardOldCallbacks() {
        List<String> calls = new ArrayList<>();
        router.setCallback(() -> calls.add("old"));
        router.attach(first);
        router.setCallback(() -> calls.add("new"));
        router.attach(new Receiver());
        drain();
        assertEquals(Arrays.asList("new"), calls);
    }

    @Test public void receiverMayDetachDuringEventAndRemainingQueuedWorkIsDropped() {
        router.attach(first);
        router.dispatch(r -> { r.onHomeEnter(); router.detach(r); });
        router.dispatch(HomeBridge.HomeReceiver::onHomeDelete);
        drain();
        assertEquals(Arrays.asList("enter"), first.events);
        assertFalse(router.isActive());
    }

    @Test public void rapidQueuedBackspaceUsesProductionUnicodeDeletion() {
        Receiver typing = new Receiver() {
            String query = "";
            @Override public void onHomeChar(String text) { query += text; }
            @Override public void onHomeDelete() {
                query = HomeLogic.deleteLastCodePoint(query);
                events.add(query);
            }
        };
        HomeBridge.attach(typing);
        HomeBridge.dispatchChar("A😀中");
        for (int i = 0; i < 5; i++) HomeBridge.dispatchDelete();
        drain();
        assertEquals(Arrays.asList("A😀", "A", "", "", ""), typing.events);
    }

    private static class Receiver implements HomeBridge.HomeReceiver {
        final List<String> events = new ArrayList<>();
        public void onHomeChar(String s) { events.add("char:" + s); }
        public void onHomeDelete() { events.add("delete"); }
        public void onHomeClear() { events.add("clear"); }
        public void onHomeArrow(int key) { events.add("arrow:" + key); }
        public void onHomeEnter() { events.add("enter"); }
        public void onHomeScroll(float d) { events.add("scroll:" + d); }
    }
}
