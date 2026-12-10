package com.keithxc.keydeck.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.home.AppIndex.AppItem;
import com.keithxc.keydeck.home.AppIndex.LetterBucket;
import java.util.ArrayList;
import java.util.List;

/**
 * Niagara Launcher-inspired right-edge A-Z wave scrubber with per-step linear-motor haptics.
 *
 * Ergonomics:
 * - Touch right strip & slide up/down: Gaussian wave bows letters leftward; every letter/app
 *   step emits a crisp CLOCK_TICK haptic.
 * - Slide slightly left while holding: locks the active letter bucket and switches into
 *   fine-gear vertical app picking (generous per-app vertical step + tick per app).
 * - Release finger: immediately launches the highlighted app (with CONFIRM haptic).
 * - Slide far left into cancel zone & release: cancels cleanly back to Home.
 * - Quick tap on a letter (<160ms, <20px): opens that letter's list for normal tap launch.
 */
public final class AlphabetWaveBar extends View {
    public interface Listener {
        void onScrubUpdate(char letter, List<AppItem> bucketApps, int appIndex, boolean lockedLetter, boolean cancelled);
        void onScrubCommit(AppItem app);
        void onScrubQuickTap(char letter, List<AppItem> bucketApps);
        void onScrubCancel();
    }

    private static final float RAIL_TOUCH_WIDTH_PX = 128f;
    private static final float LOCK_GEAR_OFFSET_PX = 170f;
    private static final float CANCEL_ZONE_X_PX = 110f;
    private static final float WAVE_SIGMA_PX = 120f;
    private static final float WAVE_MAX_SHIFT_PX = 82f;
    private static final float FINE_STEP_PX = 96f;
    private static final long QUICK_TAP_MAX_MS = 165L;
    private static final float QUICK_TAP_MAX_DIST_PX = 22f;

    private final Listener listener;
    private final List<LetterBucket> buckets = new ArrayList<>();

    private final Paint railTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillHintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private boolean scrubbing = false;
    private boolean letterLocked = false;
    private boolean cancelled = false;
    private long downTimeMs = 0L;
    private float downX = 0f;
    private float downY = 0f;
    private float touchX = 0f;
    private float touchY = 0f;
    private float lockAnchorY = 0f;
    private int lockAnchorAppIdx = 0;

    private int activeBucketIdx = -1;
    private int activeAppIdx = -1;

    public AlphabetWaveBar(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setHapticFeedbackEnabled(true);

        railTextPaint.setTypeface(Typeface.MONOSPACE);
        railTextPaint.setFakeBoldText(true);
        railTextPaint.setTextAlign(Paint.Align.CENTER);

        waveGlowPaint.setColor(0x3380CBC4);
        waveGlowPaint.setStyle(Paint.Style.FILL);

        pillFillPaint.setColor(0xF0121B1B);
        pillFillPaint.setStyle(Paint.Style.FILL);

        pillStrokePaint.setColor(HomeViews.TEAL);
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(3f);

        pillBadgePaint.setColor(HomeViews.TEAL);
        pillBadgePaint.setTypeface(Typeface.MONOSPACE);
        pillBadgePaint.setFakeBoldText(true);
        pillBadgePaint.setTextSize(46f);
        pillBadgePaint.setTextAlign(Paint.Align.CENTER);

        pillTitlePaint.setColor(HomeViews.TEXT_MAIN);
        pillTitlePaint.setTypeface(Typeface.DEFAULT_BOLD);
        pillTitlePaint.setTextSize(38f);

        pillHintPaint.setColor(HomeViews.TEXT_SUB);
        pillHintPaint.setTypeface(Typeface.MONOSPACE);
        pillHintPaint.setTextSize(24f);
    }

    public void setBuckets(List<LetterBucket> newBuckets) {
        buckets.clear();
        if (newBuckets != null) {
            buckets.addAll(newBuckets);
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (buckets.isEmpty()) return false;
        float x = event.getX();
        float y = event.getY();
        int action = event.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (x < getWidth() - RAIL_TOUCH_WIDTH_PX) {
                    return false;
                }
                scrubbing = true;
                letterLocked = false;
                cancelled = false;
                downTimeMs = event.getEventTime();
                downX = touchX = x;
                downY = touchY = y;
                activeBucketIdx = -1;
                activeAppIdx = -1;
                getParent().requestDisallowInterceptTouchEvent(true);
                updateSelectionFromTouch(x, y);
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!scrubbing) return false;
                touchX = x;
                touchY = y;
                updateSelectionFromTouch(x, y);
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
                if (!scrubbing) return false;
                finishScrub(event.getEventTime(), x, y);
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (!scrubbing) return false;
                resetScrub();
                listener.onScrubCancel();
                return true;

            default:
                return scrubbing;
        }
    }

    private void updateSelectionFromTouch(float x, float y) {
        float padTop = 26f;
        float padBottom = 26f;
        float usableH = Math.max(120f, getHeight() - padTop - padBottom);
        float slotH = usableH / buckets.size();

        boolean nowCancelled = (x < CANCEL_ZONE_X_PX);
        boolean wantLock = !nowCancelled && (x < getWidth() - LOCK_GEAR_OFFSET_PX);

        if (nowCancelled != cancelled) {
            cancelled = nowCancelled;
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
        }

        int prevBucket = activeBucketIdx;
        int prevApp = activeAppIdx;

        if (!wantLock) {
            // Gear 1: right-edge fast letter + proportional app scrub
            letterLocked = false;
            float relY = clamp(y - padTop, 0f, usableH - 0.01f);
            int bIdx = clampInt((int) (relY / slotH), 0, buckets.size() - 1);
            LetterBucket bucket = buckets.get(bIdx);
            float frac = clamp((relY - bIdx * slotH) / slotH, 0f, 0.999f);
            int aIdx = bucket.apps.isEmpty() ? 0 : clampInt((int) (frac * bucket.apps.size()), 0, bucket.apps.size() - 1);
            activeBucketIdx = bIdx;
            activeAppIdx = aIdx;
        } else {
            // Gear 2: locked current letter -> comfortable vertical precision picking across every app in bucket
            if (!letterLocked || activeBucketIdx < 0 || activeBucketIdx >= buckets.size()) {
                if (activeBucketIdx < 0 || activeBucketIdx >= buckets.size()) {
                    float relY = clamp(y - padTop, 0f, usableH - 0.01f);
                    activeBucketIdx = clampInt((int) (relY / slotH), 0, buckets.size() - 1);
                    activeAppIdx = 0;
                }
                letterLocked = true;
                lockAnchorY = y;
                lockAnchorAppIdx = Math.max(0, activeAppIdx);
                triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
            }
            LetterBucket bucket = buckets.get(activeBucketIdx);
            if (!bucket.apps.isEmpty()) {
                int deltaSteps = Math.round((y - lockAnchorY) / FINE_STEP_PX);
                activeAppIdx = clampInt(lockAnchorAppIdx + deltaSteps, 0, bucket.apps.size() - 1);
            }
        }

        if (!cancelled && (activeBucketIdx != prevBucket || activeAppIdx != prevApp)) {
            if (activeBucketIdx != prevBucket) {
                triggerHaptic(HapticFeedbackConstants.VIRTUAL_KEY);
            } else {
                triggerHaptic(HapticFeedbackConstants.CLOCK_TICK);
            }
        }

        if (activeBucketIdx >= 0 && activeBucketIdx < buckets.size()) {
            LetterBucket bucket = buckets.get(activeBucketIdx);
            listener.onScrubUpdate(bucket.letter, bucket.apps, activeAppIdx, letterLocked, cancelled);
        }
    }

    private void finishScrub(long upTimeMs, float x, float y) {
        long elapsed = upTimeMs - downTimeMs;
        float dist = (float) Math.hypot(x - downX, y - downY);
        int bIdx = activeBucketIdx;
        int aIdx = activeAppIdx;
        boolean wasCancelled = cancelled;
        resetScrub();

        if (wasCancelled || bIdx < 0 || bIdx >= buckets.size()) {
            listener.onScrubCancel();
            return;
        }
        LetterBucket bucket = buckets.get(bIdx);
        if (elapsed <= QUICK_TAP_MAX_MS && dist <= QUICK_TAP_MAX_DIST_PX) {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP);
            listener.onScrubQuickTap(bucket.letter, bucket.apps);
            return;
        }
        if (!bucket.apps.isEmpty() && aIdx >= 0 && aIdx < bucket.apps.size()) {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP);
            listener.onScrubCommit(bucket.apps.get(aIdx));
        } else {
            listener.onScrubCancel();
        }
    }

    private void resetScrub() {
        scrubbing = false;
        letterLocked = false;
        cancelled = false;
        activeBucketIdx = -1;
        activeAppIdx = -1;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (buckets.isEmpty()) return;

        float w = getWidth();
        float h = getHeight();
        float padTop = 26f;
        float padBottom = 26f;
        float usableH = Math.max(120f, h - padTop - padBottom);
        float slotH = usableH / buckets.size();
        float baseX = w - 40f;

        float idleTextSize = clamp(slotH * 0.64f, 24f, 36f);
        float peakTextSize = idleTextSize * 1.75f;

        for (int i = 0; i < buckets.size(); i++) {
            LetterBucket b = buckets.get(i);
            float cy = padTop + (i + 0.5f) * slotH;
            float wave = 0f;
            if (scrubbing) {
                float refY = letterLocked ? (padTop + (activeBucketIdx + 0.5f) * slotH) : touchY;
                float dy = cy - refY;
                wave = (float) Math.exp(-(dy * dy) / (2f * WAVE_SIGMA_PX * WAVE_SIGMA_PX));
            }
            float cx = baseX - wave * WAVE_MAX_SHIFT_PX;
            boolean isActive = scrubbing && (i == activeBucketIdx);

            if (isActive && !cancelled) {
                canvas.drawCircle(cx, cy, peakTextSize * 0.68f, waveGlowPaint);
            }

            railTextPaint.setTextSize(idleTextSize + wave * (peakTextSize - idleTextSize));
            if (isActive) {
                railTextPaint.setColor(cancelled ? 0xFF9AA0A6 : 0xFFFFFFFF);
            } else if (wave > 0.25f) {
                railTextPaint.setColor(cancelled ? 0xFF70757A : HomeViews.TEAL);
            } else if (b.letter == AppIndex.SECTION_PINNED) {
                railTextPaint.setColor(0xFF68ABA4);
            } else {
                railTextPaint.setColor(0xFF7B838D);
            }

            Paint.FontMetrics fm = railTextPaint.getFontMetrics();
            float textY = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(String.valueOf(b.letter), cx, textY, railTextPaint);
        }

        if (scrubbing && activeBucketIdx >= 0 && activeBucketIdx < buckets.size()) {
            drawFloatingPill(canvas, w, h, padTop, slotH);
        }
    }

    private void drawFloatingPill(Canvas canvas, float w, float h, float padTop, float slotH) {
        LetterBucket bucket = buckets.get(activeBucketIdx);
        AppItem item = (!bucket.apps.isEmpty() && activeAppIdx >= 0 && activeAppIdx < bucket.apps.size())
            ? bucket.apps.get(activeAppIdx)
            : null;

        String title = cancelled
            ? "Cancel"
            : (item != null ? item.label : String.valueOf(bucket.letter));
        if (title.length() > 18) {
            title = title.substring(0, 17) + "…";
        }
        String hint = cancelled
            ? "RELEASE TO RETURN"
            : (letterLocked
                ? ("LOCKED " + bucket.letter + "  ·  " + (activeAppIdx + 1) + "/" + bucket.apps.size())
                : "RELEASE TO OPEN  ·  ← LOCK");

        float pillW = Math.min(w - 170f, 520f);
        float pillH = 124f;
        float rightEdge = w - 150f;
        float leftEdge = Math.max(16f, rightEdge - pillW);
        float anchorY = letterLocked ? (padTop + (activeBucketIdx + 0.5f) * slotH) : touchY;
        float top = clamp(anchorY - pillH * 0.5f, 18f, h - pillH - 18f);

        pillRect.set(leftEdge, top, rightEdge, top + pillH);
        pillStrokePaint.setColor(cancelled ? 0xFF5F6368 : HomeViews.TEAL);
        canvas.drawRoundRect(pillRect, 30f, 30f, pillFillPaint);
        canvas.drawRoundRect(pillRect, 30f, 30f, pillStrokePaint);

        float badgeCx = leftEdge + 54f;
        float badgeCy = top + pillH * 0.5f;
        pillBadgePaint.setColor(cancelled ? 0xFF9AA0A6 : HomeViews.TEAL);
        Paint.FontMetrics bfm = pillBadgePaint.getFontMetrics();
        canvas.drawText(cancelled ? "✕" : String.valueOf(bucket.letter), badgeCx, badgeCy - (bfm.ascent + bfm.descent) * 0.5f, pillBadgePaint);

        float textX = leftEdge + 104f;
        pillTitlePaint.setColor(cancelled ? 0xFFBDC1C6 : HomeViews.TEXT_MAIN);
        canvas.drawText(title, textX, top + 56f, pillTitlePaint);
        pillHintPaint.setColor(cancelled ? 0xFF80868B : HomeViews.TEAL);
        canvas.drawText(hint, textX, top + 96f, pillHintPaint);
    }

    private void triggerHaptic(int constant) {
        if (KeyDeckConfig.isHapticsEnabled(getContext())) {
            performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
