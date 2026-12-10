package com.keithxc.keydeck.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.home.HomeBridge;
import com.keithxc.keydeck.keyboard.KeyDeckRenderer.KeyBox;
import com.keithxc.keydeck.keyboard.KeyDeckRenderer.RenderState;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared keyboard layout and Unihertz Titan 2 capacitive gesture controller view.
 * Delegates visual rendering to KeyDeckRenderer.
 */
public final class KeyDeckView extends View {
    public enum Mode {
        RESTING,
        TYPING
    }

    public interface Listener {
        void onCommitText(String text);
        void onKeyEvent(int keyCode, int metaState);
        void onDelete();
        void onTrackpadScroll(float vDelta, float hDelta);
        void onCursorStep(int direction);
        void onLetterShortcut(char upperLetter);
        void onToggleFullscreen();
        default void onLongPressFullscreen() {}
        void onSwitchIme();
    }

    private static final int LONG_PRESS_MS = 400;
    private static final int DEL_REPEAT_START_MS = 340;
    private static final int DEL_REPEAT_INTERVAL_MS = 52;
    private static final float SCROLL_SENSITIVITY = 0.026f;
    private static final float FLING_DECAY = 0.89f;

    private final Listener listener;
    private final KeyDeckRenderer renderer = new KeyDeckRenderer();
    private final RenderState state = new RenderState();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<KeyModel.KeyDef> utilRow = KeyModel.buildUtilityRow();
    private final List<List<KeyModel.KeyDef>> qwertyRows = KeyModel.buildQwertyRows();
    private final List<List<KeyModel.KeyDef>> symRows = KeyModel.buildSymbolRows();
    private final List<KeyBox> boxes = new ArrayList<>();
    private final float[] fretYs = new float[5];

    private int fixedHeightPx;
    private int navBarInsetPx;
    private boolean longPressTriggered = false;
    private float downX, downY, lastX, lastY;
    private float cursorAccumX = 0f;
    private float scrollHapticAccum = 0f;
    private VelocityTracker velocityTracker;
    private float flingVelY = 0f;
    private float flingVelX = 0f;

    private final Runnable longPressRunnable = this::handleLongPress;
    private final Runnable delRepeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (state.pressedBox != null && state.pressedBox.def.kind == KeyModel.Kind.DEL
                && !state.trackpadDragging) {
                triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
                listener.onDelete();
                handler.postDelayed(this, DEL_REPEAT_INTERVAL_MS);
            }
        }
    };
    private final Runnable flingRunnable = new Runnable() {
        @Override
        public void run() {
            if (Math.abs(flingVelY) < 0.06f && Math.abs(flingVelX) < 0.06f) {
                flingVelY = 0f;
                flingVelX = 0f;
                return;
            }
            listener.onTrackpadScroll(flingVelY, flingVelX);
            flingVelY *= FLING_DECAY;
            flingVelX *= FLING_DECAY;
            postOnAnimation(this);
        }
    };

    public KeyDeckView(Context context, Mode mode, int fixedHeightPx, int navBarInsetPx, Listener listener) {
        super(context);
        this.state.mode = mode;
        this.state.gboardStyle = KeyDeckConfig.isGboardStyle(context);
        this.state.glideX = -1f;
        this.state.glideY = -1f;
        this.fixedHeightPx = fixedHeightPx;
        this.navBarInsetPx = navBarInsetPx;
        this.listener = listener;
    }

    public void updateGeometry(int newHeightPx, int newNavBarInsetPx) {
        this.state.gboardStyle = KeyDeckConfig.isGboardStyle(getContext());
        this.fixedHeightPx = newHeightPx;
        this.navBarInsetPx = newNavBarInsetPx;
        requestLayout();
        rebuildLayout(getWidth(), newHeightPx);
        invalidate();
    }

    public void setFullscreenActive(boolean active) {
        state.fullscreenActive = active;
        invalidate();
    }

    public void showBanner(String message) {
        state.bannerText = message;
        state.bannerExpireAt = System.currentTimeMillis() + 1400L;
        invalidate();
        handler.postDelayed(this::invalidate, 1450L);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        if (w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        setMeasuredDimension(w, fixedHeightPx);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildLayout(w, h);
    }

    private void rebuildLayout(int w, int h) {
        boxes.clear();
        if (w <= 0 || h <= 0) return;

        boolean gboard = state.gboardStyle;
        float density = getResources().getDisplayMetrics().density;
        float minChin = Math.min(KeyDeckConfig.MIN_IME_CHIN_PX, Math.round(44f * density));
        float bottomChin = Math.max(navBarInsetPx, minChin);
        float usableH = Math.max(300f, h - bottomChin);
        float hScale = clamp(h / 1030f, 0.62f, 1.0f);
        float topPadding = (gboard ? 10f : 8f) * hScale;
        float statusBarH = (gboard ? 22f : 34f) * hScale;
        float utilH = Math.max(62f, usableH * 0.12f);
        float keyAreaTop = topPadding + statusBarH + utilH + (gboard ? 16f : 10f) * hScale;
        float keyAreaH = usableH - keyAreaTop - (gboard ? 12f : 8f) * hScale;
        float rowH = keyAreaH / 4.0f;
        float sidePad = (gboard ? 18f : 14f) * hScale;
        float gapX = (gboard ? 16f : 10f) * hScale;
        float gapY = (gboard ? 28f : 12f) * hScale;

        layoutRow(utilRow, sidePad, w - sidePad, topPadding + statusBarH, utilH - 4f, gboard ? 6f : 8f, true);
        fretYs[0] = keyAreaTop - 5f;

        List<List<KeyModel.KeyDef>> activeRows = state.symMode ? symRows : qwertyRows;
        for (int r = 0; r < activeRows.size(); r++) {
            List<KeyModel.KeyDef> row = activeRows.get(r);
            float rowInset = (!state.symMode && r == 1) ? w * (gboard ? 0.05f : 0.045f) : 0f;
            float top = keyAreaTop + r * rowH + gapY * 0.5f;
            layoutRow(row, sidePad + rowInset, w - sidePad - rowInset, top, rowH - gapY, gapX, false);
            fretYs[r + 1] = keyAreaTop + (r + 1) * rowH;
        }
    }

    private void layoutRow(
        List<KeyModel.KeyDef> row, float left, float right, float top, float height, float gapX, boolean isUtility
    ) {
        float totalWeight = 0f;
        for (KeyModel.KeyDef d : row) totalWeight += d.weight;
        float availW = (right - left) - gapX * (row.size() - 1);
        float x = left;
        for (KeyModel.KeyDef d : row) {
            float kw = availW * (d.weight / totalWeight);
            boxes.add(new KeyBox(d, new RectF(x, top, x + kw, top + height), isUtility));
            x += kw + gapX;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        renderer.draw(getContext(), canvas, getWidth(), getHeight(), boxes, fretYs, state);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        velocityTracker.addMovement(event);

        // Two-finger gesture immediately starts trackpad scroll even in Typing mode
        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() >= 2
            && KeyDeckConfig.isScrollAssistantEnabled(getContext())) {
            cancelTimers();
            state.pressedBox = null;
            state.cursorDragging = false;
            state.trackpadDragging = true;
            lastX = x;
            lastY = y;
            state.glideX = x;
            state.glideY = y;
            invalidate();
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(flingRunnable);
                flingVelX = 0f;
                flingVelY = 0f;
                downX = lastX = x;
                downY = lastY = y;
                longPressTriggered = false;
                state.trackpadDragging = false;
                state.cursorDragging = false;
                cursorAccumX = 0f;
                scrollHapticAccum = 0f;
                state.pressedBox = findBox(x, y);
                if (state.pressedBox != null) {
                    if (state.pressedBox.def.kind == KeyModel.Kind.DEL) {
                        handler.postDelayed(delRepeatRunnable, DEL_REPEAT_START_MS);
                    } else if (state.pressedBox.def.kind == KeyModel.Kind.CHAR
                        || state.pressedBox.def.kind == KeyModel.Kind.SPACE
                        || state.pressedBox.def.kind == KeyModel.Kind.FULL_TOGGLE) {
                        handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                    }
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                return handleMove(x, y);

            case MotionEvent.ACTION_UP:
                cancelTimers();
                if (state.trackpadDragging) {
                    velocityTracker.computeCurrentVelocity(16);
                    flingVelY = clamp(velocityTracker.getYVelocity() * SCROLL_SENSITIVITY * 0.85f, -4.5f, 4.5f);
                    flingVelX = clamp(-velocityTracker.getXVelocity() * SCROLL_SENSITIVITY * 0.65f, -3.0f, 3.0f);
                    if (Math.abs(flingVelY) > 0.15f || Math.abs(flingVelX) > 0.15f) {
                        postOnAnimation(flingRunnable);
                    }
                } else if (!state.cursorDragging && !longPressTriggered && state.pressedBox != null) {
                    handleKeyTap(state.pressedBox.def);
                }
                resetTouchState();
                return true;

            case MotionEvent.ACTION_CANCEL:
                cancelTimers();
                resetTouchState();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    private boolean handleMove(float x, float y) {
        float dxTotal = x - downX;
        float dyTotal = y - downY;
        float dx = x - lastX;
        float dy = y - lastY;
        lastX = x;
        lastY = y;

        // 1. Spacebar horizontal slide -> Titan 2 Cursor Assistant
        if (!state.trackpadDragging && state.pressedBox != null
            && state.pressedBox.def.kind == KeyModel.Kind.SPACE
            && KeyDeckConfig.isCursorAssistantEnabled(getContext())) {
            if (!state.cursorDragging && Math.abs(dxTotal) > 30f && Math.abs(dxTotal) > Math.abs(dyTotal) * 1.2f) {
                cancelTimers();
                state.cursorDragging = true;
                cursorAccumX = 0f;
                invalidate();
            }
            if (state.cursorDragging) {
                cursorAccumX += dx;
                while (cursorAccumX >= 28f) {
                    cursorAccumX -= 28f;
                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
                    listener.onCursorStep(1);
                }
                while (cursorAccumX <= -28f) {
                    cursorAccumX += 28f;
                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
                    listener.onCursorStep(-1);
                }
                return true;
            }
        }

        // 2. Keyboard surface swipe -> Titan 2 Capacitive Scroll Assistant
        // Works in RESTING (any direction > 34px), PAD lock, AND TYPING (vertical swipe > 48px)
        boolean scrollEnabled = KeyDeckConfig.isScrollAssistantEnabled(getContext())
            && (state.pressedBox == null || !state.pressedBox.isUtility);
        if (!state.cursorDragging && !state.trackpadDragging && scrollEnabled) {
            boolean restingTrigger = (state.mode == Mode.RESTING || state.padMode)
                && Math.hypot(dxTotal, dyTotal) > 42f;
            boolean typingVerticalTrigger = (state.mode == Mode.TYPING)
                && Math.abs(dyTotal) > 48f
                && Math.abs(dyTotal) > Math.abs(dxTotal) * 1.15f;
            if (restingTrigger || typingVerticalTrigger) {
                cancelTimers();
                state.pressedBox = null;
                state.trackpadDragging = true;
            }
        }

        if (state.trackpadDragging) {
            state.glideX = x;
            state.glideY = y;
            float vScroll = dy * SCROLL_SENSITIVITY;
            float hScroll = -dx * SCROLL_SENSITIVITY;
            if (Math.abs(vScroll) > 0.002f || Math.abs(hScroll) > 0.002f) {
                listener.onTrackpadScroll(vScroll, hScroll);
            }
            scrollHapticAccum += Math.abs(dy) + Math.abs(dx);
            if (scrollHapticAccum >= 125f) {
                scrollHapticAccum = 0f;
                triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
            }
            invalidate();
        }
        return true;
    }

    private void handleLongPress() {
        if (state.pressedBox == null || state.trackpadDragging || state.cursorDragging) return;
        KeyModel.KeyDef def = state.pressedBox.def;
        longPressTriggered = true;

        if (def.kind == KeyModel.Kind.FULL_TOGGLE) {
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
            listener.onLongPressFullscreen();
            return;
        }

        if (def.kind == KeyModel.Kind.SPACE) {
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
            showBanner("SWITCHING IME...");
            listener.onSwitchIme();
            return;
        }

        if (def.kind == KeyModel.Kind.CHAR && !state.symMode && def.label.length() == 1) {
            char ch = def.label.charAt(0);
            boolean allowAppLaunch = state.mode == Mode.RESTING
                && KeyDeckConfig.isLetterShortcutsEnabled(getContext())
                && (HomeBridge.isHomeActive() || KeyDeckConfig.isShortcutsInAppsEnabled(getContext()));
            if (allowAppLaunch && Character.isLetter(ch)) {
                KeyDeckConfig.ShortcutEntry sc = KeyDeckConfig.getShortcut(ch);
                if (sc != null) {
                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
                    showBanner("LAUNCH  →  " + sc.label.toUpperCase());
                    listener.onLetterShortcut(ch);
                    return;
                }
            }
            if (!def.subLabel.isEmpty()) {
                triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
                listener.onCommitText(def.subLabel);
            }
        }
    }

    private void handleKeyTap(KeyModel.KeyDef def) {
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP);
        switch (def.kind) {
            case SHIFT:
                if (state.shiftOn && !state.capsLock) {
                    state.capsLock = true;
                } else if (state.capsLock) {
                    state.capsLock = false;
                    state.shiftOn = false;
                } else {
                    state.shiftOn = true;
                }
                invalidate();
                return;
            case CTRL:
                state.ctrlOn = !state.ctrlOn;
                invalidate();
                return;
            case ALT:
                state.altOn = !state.altOn;
                invalidate();
                return;
            case SYM:
                state.symMode = !state.symMode;
                rebuildLayout(getWidth(), getHeight());
                invalidate();
                return;
            case PAD_TOGGLE:
                state.padMode = !state.padMode;
                showBanner(state.padMode ? "TRACKPAD LOCKED" : "TRACKPAD NORMAL");
                invalidate();
                return;
            case LANG_SWITCH:
                showBanner("SWITCHING LANGUAGE");
                listener.onSwitchIme();
                return;
            case FULL_TOGGLE:
                listener.onToggleFullscreen();
                return;
            case DEL:
                listener.onDelete();
                return;
            case SPACE:
                if (state.ctrlOn || state.altOn) {
                    listener.onKeyEvent(KeyEvent.KEYCODE_SPACE, buildMetaState());
                    clearOneShotModifiers();
                } else {
                    listener.onCommitText(" ");
                }
                return;
            case ENTER:
                listener.onKeyEvent(KeyEvent.KEYCODE_ENTER, buildMetaState());
                clearOneShotModifiers();
                return;
            case BACK:
                listener.onKeyEvent(KeyEvent.KEYCODE_BACK, 0);
                return;
            case HOME:
                listener.onKeyEvent(KeyEvent.KEYCODE_HOME, 0);
                return;
            case UTIL_KEY:
                listener.onKeyEvent(def.keyCode, buildMetaState());
                clearOneShotModifiers();
                return;
            case CHAR:
                if ((state.ctrlOn || state.altOn) && def.keyCode != 0) {
                    listener.onKeyEvent(def.keyCode, buildMetaState());
                    clearOneShotModifiers();
                } else {
                    listener.onCommitText(KeyDeckRenderer.displayLabel(def, state));
                    if (state.shiftOn && !state.capsLock) {
                        state.shiftOn = false;
                        invalidate();
                    }
                }
                return;
        }
    }

    private int buildMetaState() {
        int meta = 0;
        if (state.ctrlOn) meta |= KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (state.altOn) meta |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        if (state.shiftOn || state.capsLock) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        return meta;
    }

    private void clearOneShotModifiers() {
        boolean changed = state.ctrlOn || state.altOn || (state.shiftOn && !state.capsLock);
        state.ctrlOn = false;
        state.altOn = false;
        if (!state.capsLock) state.shiftOn = false;
        if (changed) invalidate();
    }

    private KeyBox findBox(float x, float y) {
        for (KeyBox b : boxes) {
            if (b.rect.contains(x, y)) return b;
        }
        return null;
    }

    private void cancelTimers() {
        handler.removeCallbacks(longPressRunnable);
        handler.removeCallbacks(delRepeatRunnable);
    }

    private void resetTouchState() {
        state.pressedBox = null;
        state.trackpadDragging = false;
        state.cursorDragging = false;
        state.glideX = -1f;
        state.glideY = -1f;
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
        invalidate();
    }

    private void triggerHaptic(int constant) {
        if (KeyDeckConfig.isHapticsEnabled(getContext())) {
            performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
