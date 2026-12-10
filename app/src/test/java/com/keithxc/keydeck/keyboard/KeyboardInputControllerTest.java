package com.keithxc.keydeck.keyboard;

import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class KeyboardInputControllerTest {
    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
    private static final int ALT = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
    private static KeyModel.KeyDef def(KeyModel.Kind kind, String label, int code) {
        return new KeyModel.KeyDef(kind,label,"",code,1);
    }
    private static final class Clock implements KeyboardInputController.Scheduler {
        static final class Entry {
            final Runnable r; final long time;
            Entry(Runnable r, long time) { this.r=r; this.time=time; }
        }
        long now;
        final List<Entry> entries = new ArrayList<>();
        public void post(Runnable r,long delay) { entries.add(new Entry(r,now+delay)); }
        public void remove(Runnable r) { entries.removeIf(e -> e.r == r); }
        void advance(long millis) {
            long target=now+millis;
            while (true) {
                Entry next=null;
                for (Entry e : entries) if (e.time<=target && (next==null || e.time<next.time)) next=e;
                if (next==null) break;
                entries.remove(next); now=next.time; next.r.run();
            }
            now=target;
        }
    }
    private static final class Fixture implements KeyboardInputController.Sink {
        final KeyboardInputController.State state = new KeyboardInputController.State();
        final Clock clock = new Clock();
        final List<String> events = new ArrayList<>();
        final KeyboardInputController input = new KeyboardInputController(state,this,clock);
        boolean throwNext;
        int repeatFeedback;
        public void text(String s) { record("text:"+s); }
        public void key(int c,int m) { record("key:"+c+":"+m); }
        public void delete() { record("delete"); }
        public void repeatFeedback() { repeatFeedback++; }
        void record(String s) {
            events.add(s);
            if (throwNext) { throwNext=false; throw new IllegalStateException("sink failure"); }
        }
        void tap(KeyModel.Kind k) { input.tap(def(k,"",0),false); }
        void letter() { input.tap(def(KeyModel.Kind.CHAR,"A",KeyEvent.KEYCODE_A),false); }
        void release(KeyModel.KeyDef d) { if (!input.finishHold()) input.tap(d,false); }
    }

    @Test public void shiftCycleOneShotThenCapsThenOff() {
        Fixture f=new Fixture();
        f.tap(KeyModel.Kind.SHIFT); f.letter(); f.letter();
        assertEquals("text:A",f.events.get(0)); assertEquals("text:a",f.events.get(1));
        f.tap(KeyModel.Kind.SHIFT); f.tap(KeyModel.Kind.SHIFT); f.letter(); f.letter();
        assertTrue(f.state.capsLock); assertEquals("text:A",f.events.get(3));
        f.tap(KeyModel.Kind.SHIFT); f.letter();
        assertFalse(f.state.shiftOn); assertFalse(f.state.capsLock);
        assertEquals("text:a",f.events.get(4));
    }

    @Test public void stickyCtrlAltComposeThenConsumeOnLettersAndControlKeys() {
        for (KeyModel.Kind kind : new KeyModel.Kind[]{KeyModel.Kind.CHAR,KeyModel.Kind.SPACE,
                KeyModel.Kind.ENTER,KeyModel.Kind.DEL,KeyModel.Kind.UTIL_KEY}) {
            Fixture f=new Fixture();
            f.tap(KeyModel.Kind.CTRL); f.tap(KeyModel.Kind.ALT); f.tap(KeyModel.Kind.SHIFT);
            int code=kind==KeyModel.Kind.CHAR ? KeyEvent.KEYCODE_A : kind==KeyModel.Kind.SPACE
                ? KeyEvent.KEYCODE_SPACE : kind==KeyModel.Kind.ENTER ? KeyEvent.KEYCODE_ENTER
                : kind==KeyModel.Kind.DEL ? KeyEvent.KEYCODE_DEL : KeyEvent.KEYCODE_DPAD_LEFT;
            f.input.tap(def(kind,"A",code),false);
            assertEquals("key:"+code+":"+(CTRL|ALT|SHIFT),f.events.get(0));
            assertFalse(f.state.ctrlOn); assertFalse(f.state.altOn); assertFalse(f.state.shiftOn);
        }
    }

    @Test public void ctrlAltToggleOffAndShiftSpaceConsumesOneShot() {
        Fixture f=new Fixture();
        f.tap(KeyModel.Kind.CTRL); f.tap(KeyModel.Kind.CTRL);
        f.tap(KeyModel.Kind.ALT); f.tap(KeyModel.Kind.ALT);
        f.letter(); assertEquals("text:a",f.events.get(0));
        f.tap(KeyModel.Kind.SHIFT);
        f.input.tap(def(KeyModel.Kind.SPACE,"SPACE",KeyEvent.KEYCODE_SPACE),false);
        assertFalse(f.state.shiftOn);
        assertEquals("key:"+KeyEvent.KEYCODE_SPACE+":"+SHIFT,f.events.get(1));
        f.tap(KeyModel.Kind.SHIFT); f.tap(KeyModel.Kind.SHIFT);
        f.input.tap(def(KeyModel.Kind.SPACE,"SPACE",KeyEvent.KEYCODE_SPACE),false);
        assertEquals("text: ",f.events.get(2)); assertTrue(f.state.capsLock);
    }

    @Test public void systemNavigationClearsStickyButDoesNotModifySystemAction() {
        for (KeyModel.Kind kind : new KeyModel.Kind[]{KeyModel.Kind.BACK,KeyModel.Kind.HOME}) {
            Fixture f=new Fixture(); f.tap(KeyModel.Kind.CTRL); f.tap(KeyModel.Kind.ALT); f.tap(KeyModel.Kind.SHIFT);
            int code=kind==KeyModel.Kind.BACK ? KeyEvent.KEYCODE_BACK : KeyEvent.KEYCODE_HOME;
            f.input.tap(def(kind,"",code),false);
            assertEquals("key:"+code+":0",f.events.get(0));
            assertFalse(f.state.ctrlOn); assertFalse(f.state.altOn); assertFalse(f.state.shiftOn);
        }
    }

    @Test public void allSymbolShortcutsAndLongPressAlternateObeyStickyModifiers() {
        String symbols="~!@#$%^&*()_+{}|:\"<>?`1234567890-=[]\\;',./";
        for (char c : symbols.toCharArray()) {
            Fixture f=new Fixture(); f.tap(KeyModel.Kind.CTRL);
            f.input.tap(def(KeyModel.Kind.CHAR,String.valueOf(c),0),true);
            String bases="`1234567890-=[]\\;',./";
            String shifts="~!@#$%^&*()_+{}|:\"<>?";
            int[] codes={68,8,9,10,11,12,13,14,15,16,7,69,70,71,72,73,74,75,55,56,76};
            int shifted=shifts.indexOf(c), index=shifted >= 0 ? shifted : bases.indexOf(c);
            assertEquals("symbol "+c, "key:"+codes[index]+":"+(CTRL|(shifted>=0 ? SHIFT : 0)),f.events.get(0));
            assertFalse(f.state.ctrlOn);
        }
        Fixture f=new Fixture(); f.tap(KeyModel.Kind.ALT);
        f.input.commitAlternate("@");
        assertEquals("key:"+KeyEvent.KEYCODE_2+":"+(ALT|SHIFT),f.events.get(0));
        assertFalse(f.state.altOn);
    }

    @Test public void shortPressReleaseSendsExactlyOnceAndLongPressRepeatsWithoutReleaseDuplicate() {
        for (int code : new int[]{KeyEvent.KEYCODE_TAB,KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DEL}) {
            KeyModel.KeyDef d=def(code==KeyEvent.KEYCODE_DEL ? KeyModel.Kind.DEL : KeyModel.Kind.UTIL_KEY,"",code);
            Fixture f=new Fixture();
            assertTrue(f.input.beginHold(d));
            f.clock.advance(339); assertTrue(f.events.isEmpty());
            f.release(d); assertEquals(1,f.events.size()); assertEquals(0,f.repeatFeedback);
            f.clock.advance(1000); assertEquals(1,f.events.size());
            f=new Fixture(); f.input.beginHold(d);
            f.clock.advance(340); assertEquals(1,f.events.size());
            f.clock.advance(104); assertEquals(3,f.events.size());
            f.release(d); f.clock.advance(1000); assertEquals(3,f.events.size()); assertEquals(3,f.repeatFeedback);
        }
    }

    @Test public void escapeRemainsSingleFireForLongHold() {
        Fixture f=new Fixture();
        KeyModel.KeyDef esc=def(KeyModel.Kind.UTIL_KEY,"ESC",KeyEvent.KEYCODE_ESCAPE);
        assertFalse(f.input.beginHold(esc));
        f.clock.advance(5000); assertTrue(f.events.isEmpty());
        f.release(esc); assertEquals(1,f.events.size()); assertTrue(f.clock.entries.isEmpty());
    }

    @Test public void startingScrollBeforeRepeatThresholdProducesNoMistype() {
        for (KeyModel.KeyDef d : new KeyModel.KeyDef[]{def(KeyModel.Kind.DEL,"",KeyEvent.KEYCODE_DEL),
                def(KeyModel.Kind.UTIL_KEY,"",KeyEvent.KEYCODE_TAB)}) {
            Fixture f=new Fixture(); f.input.beginHold(d); f.clock.advance(300);
            Runnable stale=f.clock.entries.get(0).r;
            f.input.cancelHold(); f.clock.advance(1000); stale.run();
            assertTrue(f.events.isEmpty()); assertTrue(f.clock.entries.isEmpty());
        }
    }

    @Test public void repeatingChordKeepsOriginalModifiersButNextKeyIsPlain() {
        Fixture f=new Fixture(); f.tap(KeyModel.Kind.CTRL); f.tap(KeyModel.Kind.SHIFT);
        KeyModel.KeyDef left=def(KeyModel.Kind.UTIL_KEY,"",KeyEvent.KEYCODE_DPAD_LEFT);
        f.input.beginHold(left); f.clock.advance(392); f.release(left); f.letter();
        assertEquals("key:"+KeyEvent.KEYCODE_DPAD_LEFT+":"+(CTRL|SHIFT),f.events.get(0));
        assertEquals(f.events.get(0),f.events.get(1));
        assertEquals("text:a",f.events.get(2));
    }

    @Test public void lifecycleCancelIsIdempotentAndRejectsAlreadyQueuedCallback() {
        Fixture f=new Fixture(); f.tap(KeyModel.Kind.CTRL); f.tap(KeyModel.Kind.ALT);
        f.tap(KeyModel.Kind.SHIFT); f.tap(KeyModel.Kind.SHIFT);
        f.input.beginHold(def(KeyModel.Kind.DEL,"",KeyEvent.KEYCODE_DEL));
        Runnable stale=f.clock.entries.get(0).r;
        f.input.cancelInput(); f.input.cancelInput(); stale.run(); f.clock.advance(2000);
        assertTrue(f.events.isEmpty()); assertTrue(f.clock.entries.isEmpty());
        assertFalse(f.state.ctrlOn); assertFalse(f.state.altOn);
        assertFalse(f.state.shiftOn); assertFalse(f.state.capsLock);
    }

    @Test public void callbackFailureStillConsumesStickyModifiersAndReentrantCancelStopsRepeat() {
        Fixture f=new Fixture(); f.tap(KeyModel.Kind.CTRL); f.throwNext=true;
        try { f.letter(); fail(); } catch (IllegalStateException expected) { }
        assertFalse(f.state.ctrlOn);
        KeyboardInputController.State state=new KeyboardInputController.State();
        Clock clock=new Clock();
        KeyboardInputController[] holder=new KeyboardInputController[1];
        holder[0]=new KeyboardInputController(state,new KeyboardInputController.Sink() {
            public void text(String s) { holder[0].cancelInput(); }
            public void key(int c,int m) { holder[0].cancelInput(); }
            public void delete() { holder[0].cancelInput(); }
        },clock);
        holder[0].beginHold(def(KeyModel.Kind.DEL,"",KeyEvent.KEYCODE_DEL));
        clock.advance(1000); assertTrue(clock.entries.isEmpty());
    }
}
