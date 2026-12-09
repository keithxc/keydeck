package com.keithxc.keydeck.home;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.ImageView;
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
 * BlackBerry / Unihertz Titan 2 keyboard-first Home Launcher for KeyDeck (v0.3.0).
 * Occupies strictly the upper viewport above the permanent lower keyboard deck; supports
 * instant type-to-search, arrow/Enter navigation, A-Z speed launch, and keyboard-surface scroll.
 */
public final class KeyDeckHomeActivity extends Activity implements HomeBridge.HomeReceiver {
    private static final int BG_OLED = 0xFF000000;
    private static final int SURFACE = 0xFF141414;
    private static final int SURFACE_SEL = 0xFF1A3533;
    private static final int BORDER = 0xFF262626;
    private static final int TEAL = 0xFF80CBC4;
    private static final int TEXT_MAIN = 0xFFF1F3F4;
    private static final int TEXT_SUB = 0xFF8E949B;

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

    private String query = "";
    private int selectedIndex = 0;
    private List<AppItem> currentItems = new ArrayList<>();
    private final List<View> selectableViews = new ArrayList<>();
    private boolean indexLoaded = false;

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
        getWindow().setStatusBarColor(BG_OLED);
        getWindow().setNavigationBarColor(BG_OLED);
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
        HomeBridge.attach(this);

        if (KeyDeckConfig.isEnabled(this) && Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, DeckOverlayService.class).setAction(DeckOverlayService.ACTION_START));
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(clockTicker);
        HomeBridge.detach(this);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Pressing HOME while already on Home clears search and scrolls back to top
        if (!query.isEmpty()) {
            query = "";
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
        if (!query.isEmpty()) {
            onHomeClear();
        }
    }

    private View buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_OLED);

        viewportContainer = new LinearLayout(this);
        viewportContainer.setOrientation(LinearLayout.VERTICAL);
        viewportContainer.setPadding(36, 128, 36, 12);
        root.addView(viewportContainer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, KeyDeckConfig.computeSplitY(this, KeyDeckConfig.DEFAULT_DISPLAY_HEIGHT)
        ));

        // Top Header: Clock + Date/Battery + Settings button
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(6, 6, 6, 18);

        LinearLayout timeCol = new LinearLayout(this);
        timeCol.setOrientation(LinearLayout.VERTICAL);
        clockView = new TextView(this);
        clockView.setTextColor(TEXT_MAIN);
        clockView.setTextSize(34f);
        clockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        timeCol.addView(clockView);

        dateBatteryView = new TextView(this);
        dateBatteryView.setTextColor(TEXT_SUB);
        dateBatteryView.setTextSize(12f);
        dateBatteryView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        timeCol.addView(dateBatteryView);

        header.addView(timeCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView reloadBtn = makeHeaderIconBtn("↻", v -> reloadAppsAsync());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(96, 96);
        rlp.rightMargin = 14;
        header.addView(reloadBtn, rlp);

        TextView settingsBtn = makeHeaderIconBtn("⚙", v ->
            startActivity(new Intent(this, MainActivity.class)));
        header.addView(settingsBtn, new LinearLayout.LayoutParams(96, 96));

        viewportContainer.addView(header);

        // Spotlight Search Bar
        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setPadding(28, 22, 24, 22);
        searchBar.setBackground(makeRoundedBg(SURFACE, BORDER, 28f));

        searchTextView = new TextView(this);
        searchTextView.setTextSize(15f);
        searchTextView.setSingleLine(true);
        searchTextView.setEllipsize(TextUtils.TruncateAt.START);
        searchBar.addView(searchTextView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        searchMetaView = new TextView(this);
        searchMetaView.setTextSize(12f);
        searchMetaView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        searchMetaView.setTextColor(TEAL);
        searchMetaView.setPadding(16, 0, 4, 0);
        searchMetaView.setOnClickListener(v -> onHomeClear());
        searchBar.addView(searchMetaView);

        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sblp.bottomMargin = 20;
        viewportContainer.addView(searchBar, sblp);

        // Scrollable Upper Viewport App List / Grid
        appScroll = new ScrollView(this);
        appScroll.setVerticalScrollBarEnabled(false);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setPadding(0, 0, 0, 28);
        appScroll.addView(contentContainer, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        viewportContainer.addView(appScroll, new LinearLayout.LayoutParams(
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

        viewportContainer.setPadding(36, Math.max(statusTop + 12, 110), 36, 8);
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
        dateBatteryView.setText(dateFmt.format(now).toUpperCase(Locale.US) + bat + "  ·  KEYDECK");
    }

    private void reloadAppsAsync() {
        loader.execute(() -> {
            appIndex.loadFast(getApplicationContext());
            indexLoaded = true;
            runOnUiThread(this::renderContent);
            appIndex.hydrateRemainingIcons(getApplicationContext());
            runOnUiThread(this::renderContent);
        });
    }

    private void renderContent() {
        contentContainer.removeAllViews();
        selectableViews.clear();
        if (!indexLoaded) return;

        if (query.isEmpty()) {
            renderIdleHome();
        } else {
            renderSearchResults();
        }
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
            addSectionLabel("PINNED  ·  HOLD A-Z OR ARROWS + ENTER");
            renderIconGrid(pinned, 0);
        }

        addSectionLabel("ALL APPS (" + all.size() + ")  ·  SWIPE KEYBOARD TO SCROLL");
        renderCompactList(all, pinned.size());
    }

    private void renderSearchResults() {
        List<AppItem> matches = appIndex.filter(query);
        currentItems = matches;
        clampSelection();
        updateSearchBarUi(matches.size());

        if (matches.isEmpty()) {
            LinearLayout webRow = new LinearLayout(this);
            webRow.setOrientation(LinearLayout.HORIZONTAL);
            webRow.setGravity(Gravity.CENTER_VERTICAL);
            webRow.setPadding(28, 28, 28, 28);
            webRow.setBackground(makeRoundedBg(SURFACE_SEL, TEAL, 24f));
            TextView tv = new TextView(this);
            tv.setText("Search Google for \"" + query + "\"   ⏎");
            tv.setTextColor(TEXT_MAIN);
            tv.setTextSize(15f);
            webRow.addView(tv);
            webRow.setOnClickListener(v -> launchWebSearch(query));
            contentContainer.addView(webRow);
            return;
        }

        addSectionLabel("MATCHES (" + matches.size() + ")  ·  ENTER TO LAUNCH");
        renderCompactList(matches, 0);
    }

    private void renderIconGrid(List<AppItem> items, int baseIndex) {
        int cols = 4;
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                rlp.bottomMargin = 14;
                contentContainer.addView(row, rlp);
            }
            int globalIdx = baseIndex + i;
            View cell = makeGridCell(items.get(i), globalIdx == selectedIndex);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = (i % cols == 0) ? 0 : 7;
            clp.rightMargin = (i % cols == cols - 1) ? 0 : 7;
            row.addView(cell, clp);
            selectableViews.add(cell);
        }
        // Pad incomplete final row
        if (row != null && items.size() % cols != 0) {
            int rem = cols - (items.size() % cols);
            for (int j = 0; j < rem; j++) {
                View spacer = new View(this);
                row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    private void renderCompactList(List<AppItem> items, int baseIndex) {
        for (int i = 0; i < items.size(); i++) {
            int globalIdx = baseIndex + i;
            View rowView = makeListRow(items.get(i), globalIdx == selectedIndex);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.bottomMargin = 10;
            contentContainer.addView(rowView, lp);
            selectableViews.add(rowView);
        }
    }

    private View makeGridCell(AppItem item, boolean selected) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(10, 16, 10, 14);
        card.setBackground(makeRoundedBg(selected ? SURFACE_SEL : SURFACE, selected ? TEAL : BORDER, 22f));

        // Top shortcut badge + icon
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER);

        ImageView iv = new ImageView(this);
        if (item.icon != null) iv.setImageDrawable(item.icon);
        topRow.addView(iv, new LinearLayout.LayoutParams(104, 104));
        card.addView(topRow);

        TextView label = new TextView(this);
        String prefix = item.shortcutLetter != 0 ? ("[" + item.shortcutLetter + "] ") : "";
        label.setText(prefix + item.label);
        label.setTextColor(selected ? TEAL : TEXT_MAIN);
        label.setTextSize(11.5f);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, 10, 0, 0);
        card.addView(label);

        card.setOnClickListener(v -> launchApp(item));
        return card;
    }

    private View makeListRow(AppItem item, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(20, 16, 22, 16);
        row.setBackground(makeRoundedBg(selected ? SURFACE_SEL : SURFACE, selected ? TEAL : BORDER, 20f));

        ImageView iv = new ImageView(this);
        android.graphics.drawable.Drawable d = appIndex.ensureIcon(this, item);
        if (d != null) iv.setImageDrawable(d);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(82, 82);
        ilp.rightMargin = 22;
        row.addView(iv, ilp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(item.label);
        name.setTextColor(TEXT_MAIN);
        name.setTextSize(15f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(name);

        TextView sub = new TextView(this);
        String sc = item.shortcutLetter != 0 ? ("Hold [" + item.shortcutLetter + "]  ·  ") : "";
        sub.setText(sc + item.packageName);
        sub.setTextColor(TEXT_SUB);
        sub.setTextSize(11f);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selected) {
            TextView enterTag = new TextView(this);
            enterTag.setText("⏎");
            enterTag.setTextColor(TEAL);
            enterTag.setTextSize(18f);
            enterTag.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(enterTag);
        }

        row.setOnClickListener(v -> launchApp(item));
        return row;
    }

    private void addSectionLabel(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(TEXT_SUB);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setPadding(6, 12, 6, 12);
        contentContainer.addView(tv);
    }

    private void updateSearchBarUi(int count) {
        boolean typing = !query.isEmpty();
        searchBar.setBackground(makeRoundedBg(SURFACE, typing ? TEAL : BORDER, 28f));
        if (typing) {
            searchTextView.setText(query + "▏");
            searchTextView.setTextColor(TEXT_MAIN);
            searchMetaView.setText(count + "  ✕");
        } else {
            searchTextView.setText("Type to launch apps  ·  Hold A-Z");
            searchTextView.setTextColor(TEXT_SUB);
            searchMetaView.setText(count > 0 ? (count + " APPS") : "");
        }
    }

    private void launchApp(AppItem item) {
        try {
            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setComponent(item.component);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(launch);
            query = "";
            selectedIndex = 0;
            renderContent();
        } catch (Throwable ignored) {
        }
    }

    private void launchWebSearch(String q) {
        try {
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
        if (currentItems.isEmpty()) {
            selectedIndex = 0;
        } else {
            selectedIndex = Math.max(0, Math.min(currentItems.size() - 1, selectedIndex));
        }
    }

    private void scrollSelectedIntoView() {
        if (selectedIndex >= 0 && selectedIndex < selectableViews.size()) {
            View target = selectableViews.get(selectedIndex);
            int top = target.getTop();
            View parent = (View) target.getParent();
            if (parent != null && parent != contentContainer) {
                top += parent.getTop();
            }
            appScroll.smoothScrollTo(0, Math.max(0, top - 140));
        }
    }

    // --- HomeBridge.HomeReceiver (direct zero-latency input from lower KeyDeck deck) ---

    @Override
    public void onHomeChar(String text) {
        if (text == null || text.isEmpty()) return;
        query = query + text;
        selectedIndex = 0;
        renderContent();
        appScroll.scrollTo(0, 0);
    }

    @Override
    public void onHomeDelete() {
        if (query.isEmpty()) return;
        query = query.substring(0, query.length() - 1);
        selectedIndex = 0;
        renderContent();
    }

    @Override
    public void onHomeClear() {
        if (query.isEmpty()) return;
        query = "";
        selectedIndex = 0;
        renderContent();
        appScroll.smoothScrollTo(0, 0);
    }

    @Override
    public void onHomeArrow(int keyCode) {
        if (currentItems.isEmpty()) return;
        int pinnedCount = query.isEmpty() ? appIndex.getPinnedApps().size() : 0;
        int step = 1;
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            selectedIndex = Math.max(0, selectedIndex - 1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            selectedIndex = Math.min(currentItems.size() - 1, selectedIndex + 1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            step = (selectedIndex < pinnedCount) ? 4 : 1;
            selectedIndex = Math.max(0, selectedIndex - step);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            step = (selectedIndex < pinnedCount) ? 4 : 1;
            selectedIndex = Math.min(currentItems.size() - 1, selectedIndex + step);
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
        // vDelta < 0 means thumb moved UP -> scroll content DOWN (positive scrollBy dy)
        int dy = Math.round(-vDelta * 130f);
        appScroll.scrollBy(0, dy);
    }

    private TextView makeHeaderIconBtn(String icon, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(icon);
        tv.setTextColor(TEXT_MAIN);
        tv.setTextSize(19f);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(makeRoundedBg(SURFACE, BORDER, 48f));
        tv.setOnClickListener(click);
        return tv;
    }

    private static GradientDrawable makeRoundedBg(int fill, int stroke, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        d.setStroke(2, stroke);
        return d;
    }
}
