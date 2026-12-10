package com.keithxc.keydeck.home;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.deck.DeckOverlayService;
import com.keithxc.keydeck.home.AppIndex.AppItem;
import com.keithxc.keydeck.ui.MainActivity;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * BlackBerry / Unihertz Titan 2 keyboard-first Home Launcher for KeyDeck (v0.4.0).
 * Tracks Android Multi-Resume top-resumed focus cleanly via onTopResumedActivityChanged
 * so HomeBridge never intercepts gestures or keystrokes while another mode=6 app is active.
 */
public final class KeyDeckHomeActivity extends Activity
    implements HomeBridge.HomeReceiver, AlphabetWaveBar.Listener {
    private final AppIndex appIndex = new AppIndex();
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.US);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEE, MMM d", Locale.US);

    private LinearLayout viewportContainer;
    private TextView clockView;
    private TextView dateBatteryView;
    private LinearLayout searchBar;
    private TextView searchTextView;
    private TextView searchMetaView;
    private ScrollView appScroll;
    private LinearLayout contentContainer;
    private AlphabetWaveBar waveBar;

    private String query = "";
    private int selectedIndex = 0;
    private List<AppItem> currentItems = new ArrayList<>();
    private final List<View> selectableViews = new ArrayList<>();
    private boolean indexLoaded = false;
    private boolean topResumed = false;

    // Niagara-style right-edge scrubber state
    private boolean scrubbingActive = false;
    private boolean scrubLocked = false;
    private boolean scrubCancelled = false;
    private char activeLetter = 0;
    private List<AppItem> activeLetterApps = null;

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClockAndBattery();
            handler.postDelayed(this, 15000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(HomeViews.BG_OLED);
        getWindow().setNavigationBarColor(HomeViews.BG_OLED);
        setContentView(buildLayout());
        reloadAppsAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateViewportHeight();
        updateClockAndBattery();
        handler.removeCallbacks(clockTicker);
        handler.post(clockTicker);

        if (KeyDeckConfig.isEnabled(this) && Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, DeckOverlayService.class).setAction(DeckOverlayService.ACTION_START));
        }
    }

    @Override
    public void onTopResumedActivityChanged(boolean isTopResumedActivity) {
        super.onTopResumedActivityChanged(isTopResumedActivity);
        topResumed = isTopResumedActivity;
        if (isTopResumedActivity) {
            HomeBridge.attach(this);
        } else {
            HomeBridge.detach(this);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && topResumed) {
            HomeBridge.attach(this);
        } else if (!hasFocus) {
            HomeBridge.detach(this);
        }
    }

    @Override
    protected void onPause() {
        topResumed = false;
        handler.removeCallbacks(clockTicker);
        HomeBridge.detach(this);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!query.isEmpty() || activeLetter != 0) {
            query = "";
            clearLetterMode();
            selectedIndex = 0;
            renderContent();
        }
        if (appScroll != null) {
            appScroll.smoothScrollTo(0, 0);
        }
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!query.isEmpty() || activeLetter != 0) {
            onHomeClear();
        }
    }

    private View buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(HomeViews.BG_OLED);

        viewportContainer = new LinearLayout(this);
        viewportContainer.setOrientation(LinearLayout.VERTICAL);
        viewportContainer.setPadding(36, 128, 36, 12);
        root.addView(viewportContainer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, KeyDeckConfig.computeSplitY(this, KeyDeckConfig.DEFAULT_DISPLAY_HEIGHT)
        ));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(6, 6, 6, 18);

        LinearLayout timeCol = new LinearLayout(this);
        timeCol.setOrientation(LinearLayout.VERTICAL);
        clockView = new TextView(this);
        clockView.setTextColor(HomeViews.TEXT_MAIN);
        clockView.setTextSize(34f);
        clockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        timeCol.addView(clockView);

        dateBatteryView = new TextView(this);
        dateBatteryView.setTextColor(HomeViews.TEXT_SUB);
        dateBatteryView.setTextSize(12f);
        dateBatteryView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        timeCol.addView(dateBatteryView);
        header.addView(timeCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView reloadBtn = HomeViews.makeHeaderIconBtn(this, "↻", v -> reloadAppsAsync());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(96, 96);
        rlp.rightMargin = 14;
        header.addView(reloadBtn, rlp);

        TextView settingsBtn = HomeViews.makeHeaderIconBtn(this, "⚙", v ->
            startActivity(new Intent(this, MainActivity.class)));
        header.addView(settingsBtn, new LinearLayout.LayoutParams(96, 96));
        viewportContainer.addView(header);

        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setPadding(28, 22, 24, 22);
        searchBar.setBackground(HomeViews.makeRoundedBg(HomeViews.SURFACE, HomeViews.BORDER, 28f));

        searchTextView = new TextView(this);
        searchTextView.setTextSize(15f);
        searchTextView.setSingleLine(true);
        searchTextView.setEllipsize(TextUtils.TruncateAt.START);
        searchBar.addView(searchTextView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        searchMetaView = new TextView(this);
        searchMetaView.setTextSize(12f);
        searchMetaView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        searchMetaView.setTextColor(HomeViews.TEAL);
        searchMetaView.setPadding(16, 0, 4, 0);
        searchMetaView.setOnClickListener(v -> onHomeClear());
        searchBar.addView(searchMetaView);

        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sblp.bottomMargin = 20;
        viewportContainer.addView(searchBar, sblp);

        FrameLayout listHost = new FrameLayout(this);
        appScroll = new ScrollView(this);
        appScroll.setVerticalScrollBarEnabled(false);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(0, 0, 86, 28);
        appScroll.addView(contentContainer, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        listHost.addView(appScroll, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        waveBar = new AlphabetWaveBar(this, this);
        listHost.addView(waveBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        viewportContainer.addView(listHost, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        updateSearchBarUi(0);
        return root;
    }

    private void updateViewportHeight() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        WindowMetrics metrics = wm.getMaximumWindowMetrics();
        Rect bounds = metrics.getBounds();
        int displayH = Math.max(bounds.width(), bounds.height());
        int statusTop = metrics.getWindowInsets()
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        int splitY = KeyDeckConfig.computeSplitY(this, displayH);

        viewportContainer.setPadding(30, Math.max(statusTop + 12, 110), 12, 8);
        ViewGroup.LayoutParams lp = viewportContainer.getLayoutParams();
        if (lp.height != splitY) {
            lp.height = splitY;
            viewportContainer.setLayoutParams(lp);
        }
    }

    private void updateClockAndBattery() {
        Date now = new Date();
        clockView.setText(timeFmt.format(now));
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        int pct = bm != null ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
        String bat = pct >= 0 ? ("  ·  " + pct + "%") : "";
        String modeTag = KeyDeckConfig.isPhysicalKeyboardMode(this) ? "HID" : "IME";
        dateBatteryView.setText(dateFmt.format(now).toUpperCase(Locale.US) + bat + "  ·  KEYDECK " + modeTag);
    }

    private void reloadAppsAsync() {
        loader.execute(() -> {
            appIndex.loadFast(getApplicationContext());
            indexLoaded = true;
            runOnUiThread(() -> {
                if (waveBar != null) {
                    waveBar.setBuckets(appIndex.getLetterBuckets());
                }
                renderContent();
            });
            appIndex.hydrateRemainingIcons(getApplicationContext());
            runOnUiThread(this::renderContent);
        });
    }

    private void renderContent() {
        contentContainer.removeAllViews();
        selectableViews.clear();
        if (!indexLoaded) return;

        if (activeLetter != 0 && activeLetterApps != null) {
            renderLetterFocus();
        } else if (query.isEmpty()) {
            renderIdleHome();
        } else {
            renderSearchResults();
        }
    }

    private void renderLetterFocus() {
        currentItems = new ArrayList<>(activeLetterApps);
        clampSelection();
        updateSearchBarUi(currentItems.size());
        contentContainer.addView(HomeViews.makeScrubBanner(
            this, activeLetter, currentItems.size(), scrubLocked, scrubCancelled
        ));
        renderCompactList(currentItems, 0);
    }

    private void renderIdleHome() {
        List<AppItem> pinned = appIndex.getPinnedApps();
        List<AppItem> all = appIndex.getAllApps();
        currentItems = new ArrayList<>();
        currentItems.addAll(pinned);
        currentItems.addAll(all);
        clampSelection();
        updateSearchBarUi(all.size());

        if (!pinned.isEmpty()) {
            contentContainer.addView(HomeViews.makeSectionLabel(this, "PINNED  ·  HOLD A-Z OR ARROWS + ENTER"));
            renderIconGrid(pinned, 0);
        }

        contentContainer.addView(HomeViews.makeSectionLabel(this, "ALL APPS (" + all.size() + ")  ·  SWIPE KEYBOARD TO SCROLL"));
        renderCompactList(all, pinned.size());
    }

    private void renderSearchResults() {
        List<AppItem> matches = appIndex.filter(query);
        currentItems = matches;
        clampSelection();
        updateSearchBarUi(matches.size());

        if (matches.isEmpty()) {
            contentContainer.addView(HomeViews.makeWebSearchRow(this, query, v -> launchWebSearch(query)));
            return;
        }
        contentContainer.addView(HomeViews.makeSectionLabel(this, "MATCHES (" + matches.size() + ")  ·  ENTER TO LAUNCH"));
        renderCompactList(matches, 0);
    }

    private void renderIconGrid(List<AppItem> items, int baseIndex) {
        HomeViews.populateIconGrid(this, contentContainer, appIndex, items, baseIndex, selectedIndex, selectableViews, this::launchApp);
    }

    private void renderCompactList(List<AppItem> items, int baseIndex) {
        HomeViews.populateCompactList(this, contentContainer, appIndex, items, baseIndex, selectedIndex, selectableViews, this::launchApp);
    }

    private void updateSearchBarUi(int count) {
        boolean typing = !query.isEmpty();
        boolean filteringLetter = activeLetter != 0;
        searchBar.setBackground(HomeViews.makeRoundedBg(
            HomeViews.SURFACE, (typing || filteringLetter) ? HomeViews.TEAL : HomeViews.BORDER, 28f
        ));
        if (typing) {
            searchTextView.setText(query + "▏");
            searchTextView.setTextColor(HomeViews.TEXT_MAIN);
            searchMetaView.setText(count + "  ✕");
        } else if (filteringLetter) {
            searchTextView.setText("Index  [" + activeLetter + "]");
            searchTextView.setTextColor(HomeViews.TEAL);
            searchMetaView.setText(count + "  ✕");
        } else {
            searchTextView.setText("Type to search  ·  Slide right A-Z");
            searchTextView.setTextColor(HomeViews.TEXT_SUB);
            searchMetaView.setText(count > 0 ? (count + " APPS") : "");
        }
    }

    private void launchApp(AppItem item) {
        try {
            topResumed = false;
            HomeBridge.detach(this);
            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setComponent(item.component);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(launch);
            query = "";
            clearLetterMode();
            selectedIndex = 0;
            renderContent();
        } catch (Throwable ignored) {
        }
    }

    private void launchWebSearch(String q) {
        try {
            topResumed = false;
            HomeBridge.detach(this);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            query = "";
            selectedIndex = 0;
            renderContent();
        } catch (Throwable ignored) {
        }
    }

    private void clampSelection() {
        selectedIndex = currentItems.isEmpty() ? 0 : Math.max(0, Math.min(currentItems.size() - 1, selectedIndex));
    }

    private void scrollSelectedIntoView() {
        if (selectedIndex >= 0 && selectedIndex < selectableViews.size()) {
            View target = selectableViews.get(selectedIndex);
            int top = target.getTop();
            View parent = (View) target.getParent();
            if (parent != null && parent != contentContainer) top += parent.getTop();
            appScroll.smoothScrollTo(0, Math.max(0, top - 140));
        }
    }

    @Override
    public void onHomeChar(String text) {
        if (text == null || text.isEmpty()) return;
        clearLetterMode();
        query = query + text;
        selectedIndex = 0;
        renderContent();
        appScroll.scrollTo(0, 0);
    }

    @Override
    public void onHomeDelete() {
        if (activeLetter != 0) {
            onHomeClear();
            return;
        }
        if (query.isEmpty()) return;
        query = query.substring(0, query.length() - 1);
        selectedIndex = 0;
        renderContent();
    }

    @Override
    public void onHomeClear() {
        if (query.isEmpty() && activeLetter == 0) return;
        query = "";
        clearLetterMode();
        selectedIndex = 0;
        renderContent();
        appScroll.smoothScrollTo(0, 0);
    }

    @Override
    public void onHomeArrow(int keyCode) {
        if (currentItems.isEmpty()) return;
        int pinnedCount = query.isEmpty() ? appIndex.getPinnedApps().size() : 0;
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            selectedIndex = Math.max(0, selectedIndex - 1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            selectedIndex = Math.min(currentItems.size() - 1, selectedIndex + 1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            selectedIndex = Math.max(0, selectedIndex - (selectedIndex < pinnedCount ? 4 : 1));
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            selectedIndex = Math.min(currentItems.size() - 1, selectedIndex + (selectedIndex < pinnedCount ? 4 : 1));
        }
        renderContent();
        scrollSelectedIntoView();
    }

    @Override
    public void onHomeEnter() {
        if (!currentItems.isEmpty() && selectedIndex >= 0 && selectedIndex < currentItems.size()) {
            launchApp(currentItems.get(selectedIndex));
        } else if (!query.isEmpty()) {
            launchWebSearch(query);
        }
    }

    @Override
    public void onHomeScroll(float vDelta) {
        appScroll.scrollBy(0, Math.round(-vDelta * 130f));
    }

    // --- AlphabetWaveBar.Listener (Niagara-style right-edge haptic wave scrubber) ---

    @Override
    public void onScrubUpdate(char letter, List<AppItem> bucketApps, int appIndex, boolean lockedLetter, boolean cancelled) {
        boolean structureChanged = (!scrubbingActive || activeLetter != letter
            || scrubLocked != lockedLetter || scrubCancelled != cancelled);
        scrubbingActive = true;
        scrubLocked = lockedLetter;
        scrubCancelled = cancelled;
        query = "";
        activeLetter = letter;
        activeLetterApps = bucketApps;
        selectedIndex = appIndex;

        if (structureChanged) {
            renderContent();
        } else {
            updateRowSelectionFast(appIndex);
        }
        scrollSelectedIntoView();
    }

    @Override
    public void onScrubCommit(AppItem app) {
        clearLetterMode();
        launchApp(app);
    }

    @Override
    public void onScrubQuickTap(char letter, List<AppItem> bucketApps) {
        scrubbingActive = false;
        scrubLocked = false;
        scrubCancelled = false;
        query = "";
        if (letter == AppIndex.SECTION_PINNED) {
            clearLetterMode();
            selectedIndex = 0;
            renderContent();
            appScroll.smoothScrollTo(0, 0);
            return;
        }
        activeLetter = letter;
        activeLetterApps = bucketApps;
        selectedIndex = 0;
        renderContent();
        appScroll.scrollTo(0, 0);
    }

    @Override
    public void onScrubCancel() {
        clearLetterMode();
        selectedIndex = 0;
        renderContent();
        appScroll.smoothScrollTo(0, 0);
    }

    private void clearLetterMode() {
        scrubbingActive = false;
        scrubLocked = false;
        scrubCancelled = false;
        activeLetter = 0;
        activeLetterApps = null;
    }

    private void updateRowSelectionFast(int newIndex) {
        for (int i = 0; i < selectableViews.size(); i++) {
            View row = selectableViews.get(i);
            boolean sel = (!scrubCancelled && i == newIndex);
            row.setBackground(HomeViews.makeRoundedBg(
                sel ? HomeViews.SURFACE_SEL : HomeViews.SURFACE,
                sel ? HomeViews.TEAL : HomeViews.BORDER,
                20f
            ));
            View tag = row.findViewWithTag("enter_tag");
            if (tag != null) {
                tag.setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
            }
        }
    }
}
