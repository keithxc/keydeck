package com.keithxc.keydeck.daemon;

import android.os.IBinder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;

/**
 * Privileged input injection helper running inside uid=2000 (shell / Shizuku).
 * Injects hardware key events (Ctrl/Alt/Esc/Tab/Arrows/Back/Home) and collision-free
 * SOURCE_MOUSE ACTION_SCROLL events for Unihertz Titan 2 style keyboard surface scrolling.
 */
final class InputInjector {
    private static final int INJECT_MODE_ASYNC = 0;

    private final Object inputManager;
    private final Method injectMethod;

    InputInjector() throws Exception {
        Class<?> smClass = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, "input");
        Class<?> stub = Class.forName("android.hardware.input.IInputManager$Stub");
        this.inputManager = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        this.injectMethod = inputManager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
    }

    boolean injectKey(int keyCode, int metaState) {
        try {
            long now = SystemClock.uptimeMillis();
            KeyEvent down = new KeyEvent(
                now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
            );
            KeyEvent up = new KeyEvent(
                now, now + 12, KeyEvent.ACTION_UP, keyCode, 0, metaState,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
            );
            boolean ok1 = (Boolean) injectMethod.invoke(inputManager, down, INJECT_MODE_ASYNC);
            boolean ok2 = (Boolean) injectMethod.invoke(inputManager, up, INJECT_MODE_ASYNC);
            return ok1 && ok2;
        } catch (Throwable t) {
            return false;
        }
    }

    boolean injectScroll(float targetX, float targetY, float vScroll, float hScroll) {
        try {
            long now = SystemClock.uptimeMillis();
            MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[]{
                new MotionEvent.PointerProperties()
            };
            props[0].id = 0;
            props[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;

            MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[]{
                new MotionEvent.PointerCoords()
            };
            coords[0].x = targetX;
            coords[0].y = targetY;
            coords[0].setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);
            coords[0].setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll);

            MotionEvent event = MotionEvent.obtain(
                now, now, MotionEvent.ACTION_SCROLL,
                1, props, coords,
                0, 0, 1.0f, 1.0f,
                0, 0, InputDevice.SOURCE_MOUSE, 0
            );
            try {
                return (Boolean) injectMethod.invoke(inputManager, event, INJECT_MODE_ASYNC);
            } finally {
                event.recycle();
            }
        } catch (Throwable t) {
            return false;
        }
    }
}
