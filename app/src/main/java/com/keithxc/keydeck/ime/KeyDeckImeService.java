package com.keithxc.keydeck.ime;

import android.content.Intent;
import android.graphics.Rect;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.text.InputType;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import com.keithxc.keydeck.core.DaemonClient;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.deck.DeckOverlayService;
import com.keithxc.keydeck.keyboard.KeyDeckView;

/**
 * Pixel-matched fixed-height InputMethodService (Layer 2011).
 * Sits directly atop DeckOverlayService (Layer 2038) with exact identical height so switching
 * between Resting and Typing produces zero flicker and zero upper-viewport vertical jump.
 */
public final class KeyDeckImeService extends InputMethodService implements KeyDeckView.Listener {
    private DaemonClient daemonClient;
    private KeyDeckView imeView;
    private boolean rawTerminalMode = false;

    @Override
    public void onCreate() {
        super.onCreate();
        daemonClient = new DaemonClient();
    }

    @Override
    public void onDestroy() {
        if (imeView != null) imeView.cancelPendingInput();
        if (daemonClient != null) {
            daemonClient.close();
        }
        super.onDestroy();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (imeView != null) imeView.cancelPendingInput();
        super.onFinishInputView(finishingInput);
    }

    @Override
    public void onFinishInput() {
        if (imeView != null) imeView.cancelPendingInput();
        super.onFinishInput();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        WindowMetrics metrics = wm.getMaximumWindowMetrics();
        Rect bounds = metrics.getBounds();
        int displayH = Math.max(bounds.width(), bounds.height());
        int navBarPx = metrics.getWindowInsets()
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
        if (navBarPx <= 0) {
            navBarPx = KeyDeckConfig.DEFAULT_NAV_BAR_PX;
        }
        int deckH = KeyDeckConfig.computeDeckHeightPx(this, displayH);

        Window win = getWindow() != null ? getWindow().getWindow() : null;
        if (win != null) {
            win.setDecorFitsSystemWindows(false);
            win.setNavigationBarColor(0x00000000);
            win.setNavigationBarContrastEnforced(false);
        }

        imeView = new KeyDeckView(this, KeyDeckView.Mode.TYPING, deckH, navBarPx, this);
        return imeView;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (imeView != null) imeView.cancelPendingInput();
        rawTerminalMode = (info == null || info.inputType == InputType.TYPE_NULL);
        if (imeView != null) {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            WindowMetrics metrics = wm.getMaximumWindowMetrics();
            Rect bounds = metrics.getBounds();
            int displayH = Math.max(bounds.width(), bounds.height());
            int navBarPx = metrics.getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom;
            if (navBarPx <= 0) navBarPx = KeyDeckConfig.DEFAULT_NAV_BAR_PX;
            imeView.updateGeometry(KeyDeckConfig.computeDeckHeightPx(this, displayH), navBarPx);
        }
    }

    @Override
    public void onComputeInsets(Insets outInsets) {
        super.onComputeInsets(outInsets);
        if (imeView != null) {
            outInsets.contentTopInsets = 0;
            outInsets.visibleTopInsets = 0;
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME;
        }
    }

    // --- KeyDeckView.Listener (Typing mode -> native InputConnection + daemon) ---

    @Override
    public void onCommitText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || text == null || text.isEmpty()) return;
        ic.commitText(text, 1);
    }

    @Override
    public void onKeyEvent(int keyCode, int metaState) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_HOME) {
            daemonClient.injectKey(keyCode, 0);
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            daemonClient.injectKey(keyCode, metaState);
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER && metaState == 0 && !rawTerminalMode) {
            EditorInfo info = getCurrentInputEditorInfo();
            int action = info != null ? (info.imeOptions & EditorInfo.IME_MASK_ACTION) : EditorInfo.IME_ACTION_NONE;
            boolean noEnterAction = info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
            if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action);
                return;
            }
        }
        sendHardwareKeyToIc(ic, keyCode, metaState);
    }

    @Override
    public void onDelete() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (rawTerminalMode) {
            sendHardwareKeyToIc(ic, KeyEvent.KEYCODE_DEL, 0);
            return;
        }
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            ic.commitText("", 1);
        } else {
            ic.deleteSurroundingText(1, 0);
        }
    }

    @Override
    public void onTrackpadScroll(float vDelta, float hDelta) {
        daemonClient.scroll(vDelta, hDelta);
    }

    @Override
    public void onCursorStep(int direction) {
        InputConnection ic = getCurrentInputConnection();
        int code = direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        if (ic != null) {
            sendHardwareKeyToIc(ic, code, 0);
        } else {
            daemonClient.injectKey(code, 0);
        }
    }

    @Override
    public void onLetterShortcut(char upperLetter) {
        // In typing mode, long-press commits sub-label instead of launching apps.
    }

    @Override
    public void onToggleFullscreen() {
        sendBroadcast(new Intent(DeckOverlayService.ACTION_TOGGLE_FULLSCREEN).setPackage(getPackageName()));
        requestHideSelf(0);
    }

    @Override
    public void onSwitchIme() {
        boolean switched = switchToNextInputMethod(false);
        if (!switched) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        }
    }

    private static void sendHardwareKeyToIc(InputConnection ic, int keyCode, int metaState) {
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(
            now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE,
            InputDevice.SOURCE_KEYBOARD
        );
        KeyEvent up = new KeyEvent(
            now, now + 10, KeyEvent.ACTION_UP, keyCode, 0, metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE,
            InputDevice.SOURCE_KEYBOARD
        );
        try { ic.sendKeyEvent(down); }
        finally { ic.sendKeyEvent(up); }
    }
}
