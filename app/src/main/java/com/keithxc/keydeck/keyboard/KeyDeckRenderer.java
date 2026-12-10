package com.keithxc.keydeck.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.home.HomeBridge;
import java.util.List;

/**
 * Dual-theme canvas renderer for KeyDeckView:
 *  - Gboard Material You Dark (default): exact #000000 OLED deck, borderless #2E2E2E rounded
 *    letter keys, #171717 tonal modifiers, full-capsule #80CBC4 teal Enter pill, borderless
 *    toolbar strip, and elevated Gboard key-press popup preview.
 *  - Obsidian Titan 2: matte charcoal deck with metallic horizontal frets and beveled rims.
 */
final class KeyDeckRenderer {
    static final class KeyBox {
        final KeyModel.KeyDef def;
        final RectF rect;
        final boolean isUtility;

        KeyBox(KeyModel.KeyDef def, RectF rect, boolean isUtility) {
            this.def = def;
            this.rect = rect;
            this.isUtility = isUtility;
        }
    }

    static final class RenderState {
        KeyDeckView.Mode mode;
        boolean gboardStyle = true;
        boolean shiftOn;
        boolean capsLock;
        boolean ctrlOn;
        boolean altOn;
        boolean symMode;
        boolean padMode;
        boolean fullscreenActive;
        boolean trackpadDragging;
        boolean cursorDragging;
        KeyBox pressedBox;
        float glideX;
        float glideY;
        String bannerText;
        long bannerExpireAt;
    }

    // Exact sampled Gboard Material You Dark palette from S24 Ultra
    private static final int GB_BG = 0xFF000000;
    private static final int GB_KEY_LETTER = 0xFF2E2E2E;
    private static final int GB_KEY_MOD = 0xFF171717;
    private static final int GB_KEY_PRESSED = 0xFF474747;
    private static final int GB_TEAL_PILL = 0xFF80CBC4;
    private static final int GB_TEAL_DARK_ICON = 0xFF06201E;
    private static final int GB_ACTIVE_FILL = 0xFF1A3533;
    private static final int GB_TEXT_PRIMARY = 0xFFF1F3F4;
    private static final int GB_TEXT_SUB = 0xFF9AA0A6;
    private static final int GB_TOOLBAR_TEXT = 0xFFC4C7C5;
    private static final int GB_POPUP_FILL = 0xFF3C4043;

    // Obsidian BlackBerry / Titan 2 palette
    private static final int OB_BG = 0xFF0A0B0E;
    private static final int OB_BEZEL = 0xFF39404F;
    private static final int OB_FRET = 0xFF252933;
    private static final int OB_KEY_FILL = 0xFF171A21;
    private static final int OB_KEY_UTIL = 0xFF13161C;
    private static final int OB_KEY_PRESSED = 0xFF2E3545;
    private static final int OB_KEY_RIM = 0xFF292E3A;
    private static final int OB_KEY_ACTIVE = 0xFF1F3B33;
    private static final int OB_TEXT_MAIN = 0xFFECEFF4;
    private static final int OB_TEXT_SUB = 0xFF7B8498;
    private static final int OB_ACCENT = 0xFF34D399;
    private static final int OB_CYAN = 0xFF38BDF8;
    private static final int OB_AMBER = 0xFFF59E0B;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fretPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint statusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface sansRegular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    private final Typeface monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
    private final RectF popupRect = new RectF();

    KeyDeckRenderer() {
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(2.0f);
        fretPaint.setColor(OB_FRET);
        fretPaint.setStrokeWidth(2.2f);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextAlign(Paint.Align.RIGHT);
        statusPaint.setTextAlign(Paint.Align.CENTER);
    }

    void draw(Context ctx, Canvas canvas, int w, int h, List<KeyBox> boxes, float[] fretYs, RenderState st) {
        if (st.gboardStyle) {
            drawGboard(ctx, canvas, w, h, boxes, st);
        } else {
            drawObsidian(ctx, canvas, w, h, boxes, fretYs, st);
        }
    }

    private void drawGboard(Context ctx, Canvas canvas, int w, int h, List<KeyBox> boxes, RenderState st) {
        bgPaint.setColor(GB_BG);
        canvas.drawRect(0, 0, w, h, bgPaint);

        // Subtle 1px hairline at top only when dragging trackpad or showing banner
        if (st.trackpadDragging) {
            accentPaint.setColor(GB_TEAL_PILL);
            canvas.drawRect(0, 0, w, 3.0f, accentPaint);
        } else {
            accentPaint.setColor(0xFF1A1A1A);
            canvas.drawRect(0, 0, w, 1.5f, accentPaint);
        }

        drawBannerOverlayIfNeeded(canvas, w, st, true);

        boolean shortcutsEnabled = KeyDeckConfig.isLetterShortcutsEnabled(ctx);
        for (KeyBox box : boxes) {
            drawGboardKey(ctx, canvas, box, st, shortcutsEnabled);
        }

        // Gboard-style floating key press popup preview for character keys
        if (st.pressedBox != null && !st.trackpadDragging && !st.cursorDragging
            && !st.pressedBox.isUtility && st.pressedBox.def.kind == KeyModel.Kind.CHAR) {
            drawGboardPopup(canvas, st.pressedBox, st);
        }

        if (st.trackpadDragging && st.glideX >= 0) {
            accentPaint.setColor(0x2880CBC4);
            canvas.drawCircle(st.glideX, st.glideY, 64f, accentPaint);
            accentPaint.setColor(0xAA80CBC4);
            canvas.drawCircle(st.glideX, st.glideY, 14f, accentPaint);
        }
    }

    private void drawGboardKey(Context ctx, Canvas canvas, KeyBox box, RenderState st, boolean shortcutsEnabled) {
        RectF r = box.rect;
        KeyModel.Kind kind = box.def.kind;
        boolean pressed = (box == st.pressedBox && !st.trackpadDragging);
        boolean active = isModifierActive(kind, st);

        if (box.isUtility) {
            // Borderless Gboard toolbar strip: show soft pill only when active or pressed
            if (active || pressed) {
                keyPaint.setColor(active ? GB_ACTIVE_FILL : 0xFF222222);
                float rad = r.height() * 0.45f;
                canvas.drawRoundRect(r.left + 4f, r.top + 8f, r.right - 4f, r.bottom - 8f, rad, rad, keyPaint);
            }
            labelPaint.setTypeface(sansMedium);
            labelPaint.setTextSize(Math.min(30f, r.height() * 0.36f));
            labelPaint.setColor(active ? GB_TEAL_PILL : GB_TOOLBAR_TEXT);
            drawCenteredText(canvas, labelPaint, box.def.label, r.centerX(), r.centerY());
            return;
        }

        // Determine Gboard Material You key fill and corner radius
        int fill;
        int textColor = GB_TEXT_PRIMARY;
        float radius = 22f;

        if (kind == KeyModel.Kind.ENTER) {
            fill = pressed ? 0xFFA7DCD7 : GB_TEAL_PILL;
            textColor = GB_TEAL_DARK_ICON;
            radius = r.height() * 0.5f;
        } else if (kind == KeyModel.Kind.SYM) {
            fill = active ? GB_ACTIVE_FILL : (pressed ? GB_KEY_PRESSED : GB_KEY_MOD);
            textColor = active ? GB_TEAL_PILL : GB_TEXT_PRIMARY;
            radius = r.height() * 0.5f;
        } else if (kind == KeyModel.Kind.SHIFT || kind == KeyModel.Kind.DEL
            || kind == KeyModel.Kind.BACK || kind == KeyModel.Kind.HOME) {
            fill = active ? GB_ACTIVE_FILL : (pressed ? GB_KEY_PRESSED : GB_KEY_MOD);
            textColor = active ? GB_TEAL_PILL : GB_TEXT_PRIMARY;
            radius = 24f;
        } else if (kind == KeyModel.Kind.CHAR && (",".equals(box.def.label) || ".".equals(box.def.label))) {
            fill = pressed ? GB_KEY_PRESSED : GB_KEY_MOD;
            radius = 24f;
        } else {
            // Letters & Spacebar
            fill = pressed ? GB_KEY_PRESSED : GB_KEY_LETTER;
            radius = 22f;
        }

        keyPaint.setColor(fill);
        canvas.drawRoundRect(r, radius, radius, keyPaint);

        // Key legend typography (responsive to key box height/width, exact S24U sizes at QHD+)
        float kh = r.height();
        float kw = r.width();
        String display = displayLabel(box.def, st);
        if (kind == KeyModel.Kind.SPACE) {
            display = KeyDeckConfig.isPhysicalKeyboardMode(ctx)
                ? "KeyDeck HID · Swipe to Scroll"
                : (st.mode == KeyDeckView.Mode.TYPING ? "KeyDeck" : "KeyDeck · Swipe to Scroll");
            labelPaint.setTypeface(sansRegular);
            labelPaint.setTextSize(Math.min(28f, Math.min(kh * 0.28f, kw * 0.068f)));
            labelPaint.setColor(GB_TEXT_SUB);
        } else if (kind == KeyModel.Kind.ENTER) {
            labelPaint.setTypeface(sansBold);
            labelPaint.setTextSize(Math.min(46f, kh * 0.42f));
            labelPaint.setColor(textColor);
        } else if (kind == KeyModel.Kind.SYM) {
            labelPaint.setTypeface(sansMedium);
            labelPaint.setTextSize(Math.min(34f, kh * 0.34f));
            labelPaint.setColor(textColor);
        } else {
            labelPaint.setTypeface(sansRegular);
            labelPaint.setTextSize(display.length() > 1 ? Math.min(36f, kh * 0.36f) : Math.min(56f, kh * 0.48f));
            labelPaint.setColor(textColor);
        }
        drawCenteredText(canvas, labelPaint, display, r.centerX(), r.centerY());

        // Subtle corner hint (numbers/symbols in apps, shortcut badge on Home or when enabled in apps)
        if (kind == KeyModel.Kind.CHAR && !box.def.subLabel.isEmpty()) {
            subPaint.setTypeface(sansRegular);
            float subSz = Math.min(22f, kh * 0.21f);
            subPaint.setTextSize(subSz);
            boolean showShortcuts = st.mode == KeyDeckView.Mode.RESTING && shortcutsEnabled
                && !st.symMode && box.def.label.length() == 1
                && (HomeBridge.isHomeActive() || KeyDeckConfig.isShortcutsInAppsEnabled(ctx));
            if (showShortcuts && KeyDeckConfig.getShortcut(box.def.label.charAt(0)) != null) {
                KeyDeckConfig.ShortcutEntry sc = KeyDeckConfig.getShortcut(box.def.label.charAt(0));
                subPaint.setColor(0x9980CBC4);
                String tag = sc.label.length() > 3 ? sc.label.substring(0, 3) : sc.label;
                canvas.drawText(tag, r.right - 8f, r.top + subSz + 3f, subPaint);
            } else {
                subPaint.setColor(GB_TEXT_SUB);
                canvas.drawText(box.def.subLabel, r.right - 9f, r.top + subSz + 4f, subPaint);
            }
        }
    }

    private void drawGboardPopup(Canvas canvas, KeyBox box, RenderState st) {
        RectF r = box.rect;
        float popW = r.width() * 1.18f;
        float popH = r.height() * 1.15f;
        float cx = r.centerX();
        float bottom = r.top - 10f;
        float top = Math.max(4f, bottom - popH);
        popupRect.set(cx - popW * 0.5f, top, cx + popW * 0.5f, bottom);
        keyPaint.setColor(GB_POPUP_FILL);
        canvas.drawRoundRect(popupRect, 28f, 28f, keyPaint);

        labelPaint.setTypeface(sansMedium);
        labelPaint.setTextSize(68f);
        labelPaint.setColor(GB_TEXT_PRIMARY);
        drawCenteredText(canvas, labelPaint, displayLabel(box.def, st), popupRect.centerX(), popupRect.centerY());
    }

    private void drawObsidian(Context ctx, Canvas canvas, int w, int h, List<KeyBox> boxes, float[] fretYs, RenderState st) {
        bgPaint.setColor(OB_BG);
        canvas.drawRect(0, 0, w, h, bgPaint);

        accentPaint.setColor(st.trackpadDragging ? OB_CYAN : OB_BEZEL);
        canvas.drawRect(0, 0, w, 3.5f, accentPaint);

        drawBannerOverlayIfNeeded(canvas, w, st, false);

        for (int i = 0; i < 4; i++) {
            if (fretYs[i] > 0) {
                canvas.drawLine(16f, fretYs[i], w - 16f, fretYs[i], fretPaint);
            }
        }

        boolean shortcutsEnabled = KeyDeckConfig.isLetterShortcutsEnabled(ctx);
        for (KeyBox box : boxes) {
            RectF r = box.rect;
            boolean pressed = (box == st.pressedBox && !st.trackpadDragging);
            boolean active = isModifierActive(box.def.kind, st);
            int fill = box.isUtility ? OB_KEY_UTIL : OB_KEY_FILL;
            if (active) fill = OB_KEY_ACTIVE;
            if (pressed) fill = OB_KEY_PRESSED;

            float radius = box.isUtility ? 14f : 18f;
            keyPaint.setColor(fill);
            canvas.drawRoundRect(r, radius, radius, keyPaint);
            rimPaint.setColor(active ? OB_ACCENT : (pressed ? OB_CYAN : OB_KEY_RIM));
            canvas.drawRoundRect(r, radius, radius, rimPaint);

            String display = displayLabel(box.def, st);
            labelPaint.setTypeface(sansBold);
            labelPaint.setTextSize(box.isUtility ? 28f : (display.length() > 2 ? 32f : 44f));
            labelPaint.setColor(active ? OB_ACCENT : OB_TEXT_MAIN);
            drawCenteredText(canvas, labelPaint, display, r.centerX(), r.centerY());

            if (!box.isUtility && box.def.kind == KeyModel.Kind.CHAR && !box.def.subLabel.isEmpty()) {
                subPaint.setTypeface(monoBold);
                subPaint.setTextSize(20f);
                boolean hasShortcut = (st.mode == KeyDeckView.Mode.RESTING && shortcutsEnabled
                    && !st.symMode && box.def.label.length() == 1
                    && KeyDeckConfig.getShortcut(box.def.label.charAt(0)) != null);
                if (hasShortcut) {
                    KeyDeckConfig.ShortcutEntry sc = KeyDeckConfig.getShortcut(box.def.label.charAt(0));
                    subPaint.setColor(OB_ACCENT);
                    String tag = sc.label.length() > 3 ? sc.label.substring(0, 3).toUpperCase() : sc.label.toUpperCase();
                    canvas.drawText(tag, r.right - 8f, r.top + 23f, subPaint);
                } else {
                    subPaint.setColor(OB_TEXT_SUB);
                    canvas.drawText(box.def.subLabel, r.right - 10f, r.top + 23f, subPaint);
                }
            }
        }
    }

    private void drawBannerOverlayIfNeeded(Canvas canvas, int w, RenderState st, boolean gboard) {
        long now = System.currentTimeMillis();
        boolean hasBanner = (now < st.bannerExpireAt && st.bannerText != null && !st.bannerText.isEmpty());
        if (gboard && !hasBanner && !st.trackpadDragging && !st.cursorDragging && !st.padMode) {
            return; // Keep Gboard style ultra-clean unless an active gesture/banner is showing
        }
        statusPaint.setTypeface(gboard ? sansMedium : monoBold);
        statusPaint.setTextSize(24f);
        String text;
        int color;
        if (hasBanner) {
            text = st.bannerText;
            color = gboard ? GB_TEAL_PILL : OB_AMBER;
        } else if (st.trackpadDragging) {
            text = "TRACKPAD SCROLL";
            color = gboard ? GB_TEAL_PILL : OB_CYAN;
        } else if (st.cursorDragging) {
            text = "CURSOR SLIDE  ◀ ▶";
            color = gboard ? GB_TEAL_PILL : OB_CYAN;
        } else if (st.padMode) {
            text = "PAD LOCKED · SWIPE TO SCROLL";
            color = gboard ? GB_TEAL_PILL : OB_CYAN;
        } else {
            text = (st.mode == KeyDeckView.Mode.TYPING)
                ? "KEYDECK IME · 2-FINGER SCROLL · HOLD SPACE = IME"
                : "KEYDECK DECK · SWIPE TO SCROLL · HOLD A-Z = APP";
            color = OB_TEXT_SUB;
        }
        statusPaint.setColor(color);
        canvas.drawText(text, w * 0.5f, 30f, statusPaint);
    }

    private static void drawCenteredText(Canvas canvas, Paint paint, String text, float cx, float cy) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        float textY = cy - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(text, cx, textY, paint);
    }

    static String displayLabel(KeyModel.KeyDef def, RenderState st) {
        if (def.kind == KeyModel.Kind.CHAR && !st.symMode && def.label.length() == 1
            && Character.isLetter(def.label.charAt(0))) {
            return (st.shiftOn || st.capsLock) ? def.label.toUpperCase() : def.label.toLowerCase();
        }
        return def.label;
    }

    private static boolean isModifierActive(KeyModel.Kind kind, RenderState st) {
        switch (kind) {
            case SHIFT: return st.shiftOn || st.capsLock;
            case CTRL: return st.ctrlOn;
            case ALT: return st.altOn;
            case SYM: return st.symMode;
            case PAD_TOGGLE: return st.padMode;
            case FULL_TOGGLE: return st.fullscreenActive;
            default: return false;
        }
    }
}
