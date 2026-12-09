package com.keithxc.keydeck.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import com.keithxc.keydeck.core.DaemonClient;
import com.keithxc.keydeck.core.KeyDeckConfig;
import com.keithxc.keydeck.deck.DeckOverlayService;
import java.util.Map;

/**
 * Control dashboard and live Unihertz Titan 2 interaction playground for KeyDeck v0.2.0.
 */
public final class MainActivity extends Activity {
    private static final int BG_DARK = 0xFF0A0B0E;
    private static final int CARD_BG = 0xFF14171F;
    private static final int BORDER = 0xFF262B36;
    private static final int TEXT_PRIMARY = 0xFFECEFF4;
    private static final int TEXT_MUTED = 0xFF8B94A7;
    private static final int ACCENT = 0xFF34D399;
    private static final int ACCENT_ALT = 0xFF38BDF8;

    public static final String EXTRA_AUTOSTART = "autostart";
    public static final String EXTRA_AUTOSTOP = "autostop";

    private DaemonClient daemonClient;
    private TextView statusBadge;
    private TextView detailStatus;
    private Switch masterSwitch;
    private boolean updatingUi = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        daemonClient = new DaemonClient();
        getWindow().setStatusBarColor(BG_DARK);
        getWindow().setNavigationBarColor(BG_DARK);
        setContentView(buildUi());
        handleAutomationIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAutomationIntent(intent);
    }

    private void handleAutomationIntent(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra(EXTRA_AUTOSTART, false) && Settings.canDrawOverlays(this)) {
            startForegroundService(new Intent(this, DeckOverlayService.class).setAction(DeckOverlayService.ACTION_START));
            refreshStatusDelayed();
        } else if (intent.getBooleanExtra(EXTRA_AUTOSTOP, false)) {
            startService(new Intent(this, DeckOverlayService.class).setAction(DeckOverlayService.ACTION_STOP));
            refreshStatusDelayed();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override
    protected void onDestroy() {
        if (daemonClient != null) {
            daemonClient.close();
        }
        super.onDestroy();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG_DARK);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(42, 96, 42, 1180);
        scroll.addView(root);

        // Header
        TextView title = new TextView(this);
        title.setText("KEYDECK  v" + KeyDeckConfig.VERSION);
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(22f);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        root.addView(title);

        statusBadge = new TextView(this);
        statusBadge.setText("Checking uid=2000 daemon...");
        statusBadge.setTextColor(ACCENT_ALT);
        statusBadge.setTextSize(13f);
        statusBadge.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        statusBadge.setPadding(0, 8, 0, 24);
        root.addView(statusBadge);

        // Card 1: Master Control
        LinearLayout masterCard = makeCard(root, "MASTER CONTROL");
        masterSwitch = makeToggle(masterCard, "KeyDeck Mode (mode=6 Viewport + Deck)", KeyDeckConfig.isEnabled(this), checked -> {
            if (updatingUi) return;
            if (checked && !Settings.canDrawOverlays(this)) {
                updatingUi = true;
                masterSwitch.setChecked(false);
                updatingUi = false;
                startActivity(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
                ));
                return;
            }
            Intent svc = new Intent(this, DeckOverlayService.class)
                .setAction(checked ? DeckOverlayService.ACTION_START : DeckOverlayService.ACTION_STOP);
            if (checked) {
                startForegroundService(svc);
            } else {
                startService(svc);
            }
            refreshStatusDelayed();
        });

        detailStatus = new TextView(this);
        detailStatus.setTextColor(TEXT_MUTED);
        detailStatus.setTextSize(12f);
        detailStatus.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        detailStatus.setPadding(0, 8, 0, 14);
        masterCard.addView(detailStatus);

        LinearLayout imeRow = makeHorizontalRow(masterCard);
        addPillButton(imeRow, "Use KeyDeck IME", ACCENT, v ->
            daemonClient.setIme(KeyDeckConfig.IME_ID, r -> runOnUiThread(this::refreshStatus)));
        addPillButton(imeRow, "Restore Gboard", ACCENT_ALT, v ->
            daemonClient.restoreIme(r -> runOnUiThread(this::refreshStatus)));
        addPillButton(imeRow, "IME Picker", TEXT_MUTED, v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });

        LinearLayout homeRow = makeHorizontalRow(masterCard);
        addPillButton(homeRow, "Set KeyDeck Home", ACCENT, v ->
            daemonClient.setHome(getPackageName(), r -> runOnUiThread(() -> {
                refreshStatus();
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            })));
        addPillButton(homeRow, "Restore Orig Home", ACCENT_ALT, v ->
            daemonClient.restoreHome(r -> runOnUiThread(this::refreshStatus)));
        addPillButton(homeRow, "Open Home", BORDER, v ->
            startActivity(new Intent(this, com.keithxc.keydeck.home.KeyDeckHomeActivity.class)));

        // Card 2: Viewport Split Height & Keyboard Style
        LinearLayout geomCard = makeCard(root, "VIEWPORT & KEYBOARD STYLE");
        LinearLayout styleRow = makeHorizontalRow(geomCard);
        Button[] styleBtns = new Button[2];
        String[] styleIds = {KeyDeckConfig.STYLE_GBOARD, KeyDeckConfig.STYLE_OBSIDIAN};
        String[] styleLabels = {"Gboard Material You", "Titan Obsidian"};
        for (int i = 0; i < 2; i++) {
            final String sid = styleIds[i];
            boolean sel = sid.equals(KeyDeckConfig.getStyle(this));
            styleBtns[i] = addPillButton(styleRow, styleLabels[i], sel ? ACCENT : BORDER, v -> {
                KeyDeckConfig.setStyle(this, sid);
                for (int j = 0; j < 2; j++) {
                    ((GradientDrawable) styleBtns[j].getBackground()).setStroke(2, styleIds[j].equals(sid) ? ACCENT : BORDER);
                }
                sendBroadcast(new Intent(DeckOverlayService.ACTION_RELOAD_CONFIG).setPackage(getPackageName()));
            });
        }
        LinearLayout ratioRow = makeHorizontalRow(geomCard);
        int[] ratios = {65, 67, 70};
        Button[] ratioBtns = new Button[ratios.length];
        for (int i = 0; i < ratios.length; i++) {
            final int pct = ratios[i];
            boolean selected = KeyDeckConfig.getSplitRatioPct(this) == pct;
            ratioBtns[i] = addPillButton(ratioRow, pct + "% App", selected ? ACCENT : BORDER, v -> {
                KeyDeckConfig.setSplitRatioPct(this, pct);
                for (int j = 0; j < ratios.length; j++) {
                    GradientDrawable gd = (GradientDrawable) ratioBtns[j].getBackground();
                    gd.setStroke(2, ratios[j] == pct ? ACCENT : BORDER);
                }
                sendBroadcast(new Intent(DeckOverlayService.ACTION_RELOAD_CONFIG).setPackage(getPackageName()));
                refreshStatusDelayed();
            });
        }

        // Card 3: Titan 2 & Physical Keyboard Interactions
        LinearLayout titanCard = makeCard(root, "PHYSICAL KEYBOARD & TITAN 2");
        makeToggle(titanCard, "Physical Keyboard Mode (UHID + Gboard/Fcitx5)",
            KeyDeckConfig.isPhysicalKeyboardMode(this), c -> {
                KeyDeckConfig.setPhysicalKeyboardMode(this, c);
                daemonClient.setPhysicalMode(c, r -> runOnUiThread(this::refreshStatus));
                if (c) {
                    daemonClient.restoreIme(r -> runOnUiThread(this::refreshStatus));
                } else {
                    daemonClient.setIme(KeyDeckConfig.IME_ID, r -> runOnUiThread(this::refreshStatus));
                }
                sendBroadcast(new Intent(DeckOverlayService.ACTION_RELOAD_CONFIG).setPackage(getPackageName()));
            });
        makeToggle(titanCard, "Scroll Assistant (Swipe keys to scroll)", KeyDeckConfig.isScrollAssistantEnabled(this),
            c -> KeyDeckConfig.setScrollAssistantEnabled(this, c));
        makeToggle(titanCard, "Cursor Assistant (Slide Spacebar)", KeyDeckConfig.isCursorAssistantEnabled(this),
            c -> KeyDeckConfig.setCursorAssistantEnabled(this, c));
        makeToggle(titanCard, "Haptic Mechanical Ticks", KeyDeckConfig.isHapticsEnabled(this),
            c -> KeyDeckConfig.setHapticsEnabled(this, c));
        makeToggle(titanCard, "A-Z Long-Press Shortcuts (Home)", KeyDeckConfig.isLetterShortcutsEnabled(this),
            c -> KeyDeckConfig.setLetterShortcutsEnabled(this, c));
        makeToggle(titanCard, "A-Z Long-Press Inside Apps (off = 1-0 digits)", KeyDeckConfig.isShortcutsInAppsEnabled(this),
            c -> {
                KeyDeckConfig.setShortcutsInAppsEnabled(this, c);
                sendBroadcast(new Intent(DeckOverlayService.ACTION_RELOAD_CONFIG).setPackage(getPackageName()));
            });

        // Card 4: Quick Launch Test Apps
        LinearLayout launchCard = makeCard(root, "TEST IN REAL APPS (MODE=6)");
        LinearLayout appsRow = makeHorizontalRow(launchCard);
        addAppLaunchBtn(appsRow, "Termux", "com.termux");
        addAppLaunchBtn(appsRow, "Chrome", "com.android.chrome");
        addAppLaunchBtn(appsRow, "Settings", "com.android.settings");
        LinearLayout appsRow2 = makeHorizontalRow(launchCard);
        addAppLaunchBtn(appsRow2, "X", "com.twitter.android");
        addAppLaunchBtn(appsRow2, "WeChat", "com.tencent.mm");
        addAppLaunchBtn(appsRow2, "Reddit", "com.reddit.frontpage");

        // Card 5: Live Typing & Cursor Sandbox
        LinearLayout sandboxCard = makeCard(root, "TYPING & CURSOR SANDBOX");
        EditText edit = new EditText(this);
        edit.setHint("Tap here to test KeyDeck IME, Spacebar cursor swipe, Ctrl+A/C/V...");
        edit.setHintTextColor(TEXT_MUTED);
        edit.setTextColor(TEXT_PRIMARY);
        edit.setTextSize(15f);
        edit.setMinLines(3);
        edit.setGravity(Gravity.TOP | Gravity.START);
        edit.setPadding(24, 20, 24, 20);
        GradientDrawable editBg = new GradientDrawable();
        editBg.setColor(0xFF0E1016);
        editBg.setCornerRadius(18f);
        editBg.setStroke(2, BORDER);
        edit.setBackground(editBg);
        sandboxCard.addView(edit);

        // Card 6: A-Z Shortcut Map
        LinearLayout mapCard = makeCard(root, "A-Z LONG-PRESS SHORTCUTS (RESTING DECK)");
        StringBuilder sb = new StringBuilder();
        int col = 0;
        for (Map.Entry<Character, KeyDeckConfig.ShortcutEntry> e : KeyDeckConfig.getShortcuts().entrySet()) {
            sb.append("[").append(e.getKey()).append("] ").append(e.getValue().label);
            col++;
            sb.append(col % 3 == 0 ? "\n" : "   ·   ");
        }
        TextView scText = new TextView(this);
        scText.setText(sb.toString().trim());
        scText.setTextColor(TEXT_MUTED);
        scText.setTextSize(12f);
        scText.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        scText.setLineSpacing(8f, 1.0f);
        mapCard.addView(scText);

        return scroll;
    }

    private LinearLayout makeCard(LinearLayout parent, String header) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(30, 24, 30, 24);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD_BG);
        bg.setCornerRadius(24f);
        bg.setStroke(2, BORDER);
        card.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = 22;
        parent.addView(card, lp);

        TextView h = new TextView(this);
        h.setText(header);
        h.setTextColor(ACCENT);
        h.setTextSize(11f);
        h.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        h.setPadding(0, 0, 0, 14);
        card.addView(h);
        return card;
    }

    private Switch makeToggle(LinearLayout parent, String label, boolean initial, java.util.function.Consumer<Boolean> onChange) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(TEXT_PRIMARY);
        sw.setTextSize(14f);
        sw.setChecked(initial);
        sw.setPadding(0, 12, 0, 12);
        applySwitchTint(sw, initial);
        sw.setOnCheckedChangeListener((btn, checked) -> {
            applySwitchTint(sw, checked);
            onChange.accept(checked);
        });
        parent.addView(sw);
        return sw;
    }

    private static void applySwitchTint(Switch sw, boolean checked) {
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(checked ? ACCENT : 0xFF94A3B8));
        sw.setTrackTintList(android.content.res.ColorStateList.valueOf(checked ? 0xFF164E3E : 0xFF334155));
    }

    private LinearLayout makeHorizontalRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = 10;
        parent.addView(row, lp);
        return row;
    }

    private Button addPillButton(LinearLayout row, String text, int strokeColor, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(TEXT_PRIMARY);
        b.setTextSize(12f);
        b.setPadding(16, 12, 16, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1B202B);
        bg.setCornerRadius(16f);
        bg.setStroke(2, strokeColor);
        b.setBackground(bg);
        b.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = 10;
        row.addView(b, lp);
        return b;
    }

    private void addAppLaunchBtn(LinearLayout row, String label, String pkg) {
        addPillButton(row, label, BORDER, v -> {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            }
        });
    }

    private void refreshStatusDelayed() {
        statusBadge.postDelayed(this::refreshStatus, 250);
    }

    private void refreshStatus() {
        boolean overlayOk = Settings.canDrawOverlays(this);
        daemonClient.getStatus(resp -> runOnUiThread(() -> {
            boolean online = resp != null && resp.startsWith("OK ");
            statusBadge.setText(online ? "● DAEMON CONNECTED (uid=2000)" : "○ DAEMON OFFLINE — Run deploy script via ADB");
            statusBadge.setTextColor(online ? ACCENT : 0xFFF87171);
            detailStatus.setText("Overlay: " + (overlayOk ? "OK" : "MISSING")
                + "  |  Ratio: " + KeyDeckConfig.getSplitRatioPct(this) + "%\n"
                + (online ? resp : "Not connected to 127.0.0.1:" + KeyDeckConfig.DAEMON_PORT));
            updatingUi = true;
            boolean enabled = KeyDeckConfig.isEnabled(this);
            masterSwitch.setChecked(enabled);
            applySwitchTint(masterSwitch, enabled);
            updatingUi = false;
        }));
    }
}
