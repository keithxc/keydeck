package com.keithxc.keydeck.keyboard;

import android.view.KeyEvent;
import java.util.Locale;

/** Input decisions shared by the view and JVM tests; no Android runtime calls. */
final class KeyboardInputController {
    static class State {
        boolean shiftOn;
        boolean capsLock;
        boolean ctrlOn;
        boolean altOn;
    }

    interface Sink {
        void text(String text);
        void key(int code, int meta);
        void delete();
        default void repeatFeedback() {}
    }

    interface Scheduler {
        void post(Runnable callback, long delayMs);
        void remove(Runnable callback);
    }

    private final State state;
    private final Sink sink;
    private final Scheduler scheduler;
    private Runnable pending;
    private long generation;
    private boolean holding;
    private boolean holdEmitted;

    KeyboardInputController(State state, Sink sink, Scheduler scheduler) {
        this.state = state;
        this.sink = sink;
        this.scheduler = scheduler;
    }

    static boolean repeats(KeyModel.KeyDef def) {
        return def.kind == KeyModel.Kind.DEL || (def.kind == KeyModel.Kind.UTIL_KEY
            && (def.keyCode == KeyEvent.KEYCODE_TAB
                || def.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || def.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || def.keyCode == KeyEvent.KEYCODE_DPAD_UP || def.keyCode == KeyEvent.KEYCODE_DPAD_DOWN));
    }

    boolean beginHold(KeyModel.KeyDef def) {
        cancelHold();
        if (!repeats(def)) return false;
        holding = true;
        final int meta = metaState();
        final long token = generation;
        holdEmitted = false;
        pending = new Runnable() {
            @Override public void run() {
                if (generation != token || !holding) return;
                holdEmitted = true;
                try {
                    sink.repeatFeedback();
                    if (generation == token && holding) emitControl(def, meta);
                }
                finally { clearOneShot(); }
                if (generation == token && holding) scheduler.post(this, 52);
            }
        };
        scheduler.post(pending, 340);
        return true;
    }

    boolean finishHold() {
        boolean wasHolding = holding && holdEmitted;
        cancelHold();
        return wasHolding;
    }

    void cancelHold() {
        generation++;
        holding = false;
        holdEmitted = false;
        if (pending != null) scheduler.remove(pending);
        pending = null;
    }

    void cancelInput() {
        cancelHold();
        state.ctrlOn = state.altOn = state.shiftOn = state.capsLock = false;
    }

    boolean tap(KeyModel.KeyDef def, boolean symbols) {
        switch (def.kind) {
            case SHIFT:
                if (state.capsLock) state.capsLock = state.shiftOn = false;
                else if (state.shiftOn) state.capsLock = true;
                else state.shiftOn = true;
                return true;
            case CTRL: state.ctrlOn = !state.ctrlOn; return true;
            case ALT: state.altOn = !state.altOn; return true;
            case CHAR:
                commit(def, displayLabel(def, state, symbols));
                return true;
            case SPACE:
                // Shift+Space is also a hardware shortcut; caps alone stays ordinary spacing.
                if (state.shiftOn && !state.capsLock) {
                    try { sink.key(KeyEvent.KEYCODE_SPACE, metaState()); }
                    finally { clearOneShot(); }
                } else commit(def, " ");
                return true;
            case DEL:
            case ENTER:
            case UTIL_KEY:
            case BACK:
            case HOME:
                try { emitControl(def, metaState()); }
                finally { clearOneShot(); }
                return true;
            default: return false;
        }
    }

    void commitAlternate(String text) {
        // Long-press symbols obey the same sticky shortcut/shift policy as symbol keys.
        commit(new KeyModel.KeyDef(KeyModel.Kind.CHAR, text, "", 0, 1), text);
    }

    static String displayLabel(KeyModel.KeyDef def, State state, boolean symbols) {
        if (def.kind == KeyModel.Kind.CHAR && !symbols && def.label.length() == 1
            && Character.isLetter(def.label.charAt(0))) {
            return state.shiftOn || state.capsLock
                ? def.label.toUpperCase(Locale.ROOT) : def.label.toLowerCase(Locale.ROOT);
        }
        return def.label;
    }

    private void commit(KeyModel.KeyDef def, String text) {
        try {
            if (state.ctrlOn || state.altOn) {
                int code = def.keyCode;
                int impliedMeta = 0;
                if (code == 0) {
                    AsciiKeyMap.Stroke stroke = text.length() == 1 ? AsciiKeyMap.fromChar(text.charAt(0)) : null;
                    if (stroke == null) return;
                    code = stroke.keyCode;
                    impliedMeta = stroke.metaState;
                }
                sink.key(code, metaState() | impliedMeta);
            } else {
                sink.text(text);
            }
        } finally { clearOneShot(); }
    }

    private void emitControl(KeyModel.KeyDef def, int meta) {
        if (def.kind == KeyModel.Kind.BACK || def.kind == KeyModel.Kind.HOME) meta = 0;
        if (def.kind == KeyModel.Kind.DEL && meta == 0) sink.delete();
        else sink.key(def.keyCode, meta);
    }

    private void clearOneShot() {
        state.ctrlOn = state.altOn = false;
        if (!state.capsLock) state.shiftOn = false;
    }

    private int metaState() {
        int meta = 0;
        if (state.ctrlOn) meta |= KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (state.altOn) meta |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        if (state.shiftOn || state.capsLock) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        return meta;
    }

}
