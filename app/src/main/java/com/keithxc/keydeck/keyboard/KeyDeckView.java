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
import com.keithxc.keydeck.core.KeyDeckGeometry;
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
    private static final float SCROLL_SENSITIVITY = 0.026f;
    private static final float FLING_DECAY = 0.89f;

    private final Listener listener;
    private final KeyDeckRenderer renderer = new KeyDeckRenderer();
    private final RenderState state = new RenderState();
    private final KeyboardInputController input;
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
    private boolean gestureActive;
    private boolean flingActive;
    private float flingVelY = 0f;
    private float flingVelX = 0f;

    private final Runnable bannerInvalidateRunnable = this::invalidate;
    private final Runnable longPressRunnable = this::handleLongPress;
    private final Runnable flingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!flingActive) return;
            if (Math.abs(flingVelY) < 0.06f && Math.abs(flingVelX) < 0.06f) {
                flingVelY = 0f;
                flingVelX = 0f;
                flingActive = false;
                return;
            }
            listener.onTrackpadScroll(flingVelY, flingVelX);
            if (!flingActive) return;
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
        this.input = new KeyboardInputController(state, new KeyboardInputController.Sink() {
            public void text(String text) { listener.onCommitText(text); }
            public void key(int code, int meta) { listener.onKeyEvent(code, meta); }
            public void delete() { listener.onDelete(); }
            public void repeatFeedback() { triggerHaptic(HapticFeedbackConstants.CLOCK_TICK); }
        }, new KeyboardInputController.Scheduler() {
            public void post(Runnable r, long delay) { handler.postDelayed(r, delay); }
            public void remove(Runnable r) { handler.removeCallbacks(r); }
        });
    }

    public void updateGeometry(int newHeightPx, int newNavBarInsetPx) {
        cancelPendingInput();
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
        handler.removeCallbacks(bannerInvalidateRunnable);
        handler.postDelayed(bannerInvalidateRunnable, 1450L);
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
        KeyDeckGeometry geometry = new KeyDeckGeometry(h, navBarInsetPx, density, gboard);
        float topPadding = geometry.topPadding;
        float statusBarH = geometry.statusBarHeight;
        float utilH = geometry.utilityHeight;
        float keyAreaTop = geometry.keyAreaTop;
        float rowH = geometry.rowHeight;
        float sidePad = geometry.sidePadding;
        float gapX = geometry.gapX;
        float gapY = geometry.gapY;

        layoutRow(utilRow, sidePad, w - sidePad, topPadding + statusBarH, utilH - 4f,
            gboard ? 6f : 8f, true);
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
        float availW = KeyDeckGeometry.availableRowWidth(left, right, row.size(), gapX);
        float x = left;
        for (KeyModel.KeyDef d : row) {
            float kw = KeyDeckGeometry.keyWidth(availW, d.weight, totalWeight);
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

        // Once hidden/cancelled, queued MOVE/UP events cannot target the next foreground app.
        if (action == MotionEvent.ACTION_DOWN) {
            gestureActive = true;
            if (velocityTracker != null) velocityTracker.recycle();
            velocityTracker = null;
        } else if (!gestureActive) return true;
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
                cancelTimers();
                removeCallbacks(flingRunnable);
                flingActive = false;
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
                    if (!input.beginHold(state.pressedBox.def)
                        && (state.pressedBox.def.kind == KeyModel.Kind.CHAR
                            || state.pressedBox.def.kind == KeyModel.Kind.SPACE
                            || state.pressedBox.def.kind == KeyModel.Kind.FULL_TOGGLE)) {
                        handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                    }
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                return handleMove(x, y);

            case MotionEvent.ACTION_UP:
                boolean held = input.finishHold();
                cancelTimers();
                if (state.trackpadDragging) {
                    velocityTracker.computeCurrentVelocity(16);
                    flingVelY = clamp(velocityTracker.getYVelocity() * SCROLL_SENSITIVITY * 0.85f, -4.5f, 4.5f);
                    flingVelX = clamp(-velocityTracker.getXVelocity() * SCROLL_SENSITIVITY * 0.65f, -3.0f, 3.0f);
                    if (Math.abs(flingVelY) > 0.15f || Math.abs(flingVelX) > 0.15f) {
                        flingActive = true;
                        postOnAnimation(flingRunnable);
                    }
                } else if (!held && !state.cursorDragging && !longPressTriggered && state.pressedBox != null) {
                    handleKeyTap(state.pressedBox.def);
                }
                resetTouchState();
                return true;

            case MotionEvent.ACTION_CANCEL:
                cancelPendingInput();
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                // Keep an established two-finger scroll until the final finger lifts.
                cancelTimers();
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

        if (state.pressedBox != null && KeyboardInputController.repeats(state.pressedBox.def)
            && !state.pressedBox.rect.contains(x, y)) {
            input.cancelHold();
            state.pressedBox = null;
        }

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
                while (gestureActive && cursorAccumX >= 28f) {
                    cursorAccumX -= 28f;
                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
                    listener.onCursorStep(1);
                }
                while (gestureActive && cursorAccumX <= -28f) {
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
                if (!gestureActive) return true;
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

        if (def.kind == KeyModel.Kind.FULL_TOGGLE) {
            longPressTriggered = true;
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
            listener.onLongPressFullscreen();
            return;
        }

        if (def.kind == KeyModel.Kind.SPACE) {
            longPressTriggered = true;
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
                    longPressTriggered = true;
                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
                    showBanner("LAUNCH  →  " + sc.label.toUpperCase());
                    listener.onLetterShortcut(ch);
                    return;
                }
            }
            if (!def.subLabel.isEmpty()) {
                longPressTriggered = true;
                triggerHaptic(HapticFeedbackConstants.LONG_PRESS);
                input.commitAlternate(def.subLabel);
                invalidate();
            }
        }
    }

    private void handleKeyTap(KeyModel.KeyDef def) {
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP);
        if (input.tap(def, state.symMode)) {
            invalidate();
            return;
        }
        switch (def.kind) {
            case SYM:
                state.symMode = !state.symMode;
                rebuildLayout(getWidth(), getHeight());
                break;
            case PAD_TOGGLE:
                state.padMode = !state.padMode;
                showBanner(state.padMode ? "TRACKPAD LOCKED" : "TRACKPAD NORMAL");
                break;
            case LANG_SWITCH:
                cancelPendingInput();
                showBanner("SWITCHING LANGUAGE");
                listener.onSwitchIme();
                break;
            case FULL_TOGGLE:
                listener.onToggleFullscreen();
                break;
            default: break;
        }
        invalidate();
    }

    /** Cancel timers, inertia and sticky shortcuts when the owning surface is paused/hidden. */
    public void cancelPendingInput() {
        cancelTimers();
        input.cancelInput();
        removeCallbacks(flingRunnable);
        flingActive = false;
        handler.removeCallbacks(bannerInvalidateRunnable);
        flingVelX = flingVelY = 0f;
        longPressTriggered = false;
        resetTouchState();
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus && input != null) cancelPendingInput();
    }

    @Override protected void onDetachedFromWindow() {
        cancelPendingInput();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE && input != null) cancelPendingInput();
    }

    private KeyBox findBox(float x, float y) {
        for (KeyBox b : boxes) {
            if (b.rect.contains(x, y)) return b;
        }
        return null;
    }

    private void cancelTimers() {
        handler.removeCallbacks(longPressRunnable);
        input.cancelHold();
    }

    private void resetTouchState() {
        gestureActive = false;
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
