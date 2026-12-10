package com.keithxc.keydeck.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.icu.text.Transliterator;
import com.keithxc.keydeck.core.KeyDeckConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Fast installed-application index with native ICU Chinese Pinyin sorting, A-Z Niagara buckets,
 * and prefix/initials/alias matching for KeyDeckHomeActivity.
 */
public final class AppIndex {
    public static final char SECTION_PINNED = '★';
    public static final char SECTION_OTHER = '#';

    public static final class AppItem {
        public final String label;
        public final String packageName;
        public final ComponentName component;
        public volatile Drawable icon;
        public final char shortcutLetter; // 0 if none
        public final char sectionChar;    // 'A'-'Z' or '#'
        final String labelLower;
        final String sortKey;
        final String initials;
        final String pinyinInitials;
        final String aliases;

        AppItem(String label, String packageName, ComponentName component, Drawable icon,
                char shortcutLetter, String aliases, String latinized) {
            this.label = label;
            this.packageName = packageName;
            this.component = component;
            this.icon = icon;
            this.shortcutLetter = shortcutLetter;
            this.labelLower = label.toLowerCase(Locale.ROOT);
            this.aliases = aliases;
            String cleanLatin = sanitizeLatin(latinized);
            this.sortKey = cleanLatin.isEmpty() ? this.labelLower : cleanLatin;
            this.sectionChar = extractSectionChar(this.sortKey);
            this.initials = extractInitials(this.labelLower);
            this.pinyinInitials = extractInitials(this.sortKey);
        }
    }

    public static final class LetterBucket {
        public final char letter;
        public final List<AppItem> apps;

        LetterBucket(char letter, List<AppItem> apps) {
            this.letter = letter;
            this.apps = apps;
        }
    }

    static final String PINYIN_TRANSFORM = "Han-Latin; Latin-ASCII";
    private final Function<String, String> latinizer;

    public AppIndex() { this(AppIndex::toLatinSortKey); }

    AppIndex(Function<String, String> latinizer) { this.latinizer = latinizer; }

    AppItem createItem(String label, String pkg, ComponentName component, Drawable icon, char shortcut) {
        return new AppItem(label, pkg, component, icon, shortcut,
            ALIAS_MAP.getOrDefault(pkg, ""), latinizer.apply(label));
    }

    private static final Map<String, String> ALIAS_MAP = new HashMap<>();
    private static volatile Transliterator hanTransliterator;
    private static volatile boolean transliteratorTried = false;

    static {
        ALIAS_MAP.put("com.tencent.mm", "wx weixin wechat 微信");
        ALIAS_MAP.put("com.eg.android.AlipayGphone", "zfb alipay 支付宝");
        ALIAS_MAP.put("com.android.chrome", "chrome browser liulanqi 浏览器");
        ALIAS_MAP.put("com.termux", "tm termux terminal shell zsh ssh 终端");
        ALIAS_MAP.put("com.twitter.android", "x twitter tuite 推特");
        ALIAS_MAP.put("com.reddit.frontpage", "reddit");
        ALIAS_MAP.put("com.android.settings", "settings shezhi sheiding 设置 設定");
        ALIAS_MAP.put("com.openai.chatgpt", "chatgpt gpt openai ai");
        ALIAS_MAP.put("com.google.android.apps.bard", "gemini bard google ai");
        ALIAS_MAP.put("md.obsidian", "obsidian note bijiben 笔记");
        ALIAS_MAP.put("com.google.android.youtube", "youtube yt ytb 油管");
        ALIAS_MAP.put("com.google.android.apps.youtube.music", "ytmusic music yinyue 音乐");
        ALIAS_MAP.put("com.keithxc.deskport.client", "deskport dp remote desktop");
        ALIAS_MAP.put("com.keithxc.silex", "silex note markdown");
        ALIAS_MAP.put("org.telegram.messenger", "tg telegram dianbao 电报");
        ALIAS_MAP.put("com.sec.android.app.camera", "camera xiangji 相机 相機");
        ALIAS_MAP.put("com.sec.android.gallery3d", "gallery photo xiangce 相册 相簿");
        ALIAS_MAP.put("com.instagram.android", "ig ins instagram");
        ALIAS_MAP.put("com.instagram.barcelona", "threads");
        ALIAS_MAP.put("com.x8bit.bitwarden", "bitwarden bw password mima 密码");
        ALIAS_MAP.put("com.android.vending", "play store googleplay 商店");
        ALIAS_MAP.put("com.taobao.taobao", "tb taobao 淘宝");
        ALIAS_MAP.put("com.jingdong.app.mall", "jd jingdong 京东");
        ALIAS_MAP.put("tv.danmaku.bili", "bili bilibili bzhan b站");
        ALIAS_MAP.put("com.xingin.xhs", "xhs xiaohongshu 小红书");
        ALIAS_MAP.put("com.autonavi.minimap", "gd gaode amap map ditu 高德 地图");
        ALIAS_MAP.put("com.google.android.apps.maps", "gmaps maps ditu 谷歌地图");
        ALIAS_MAP.put("com.keithxc.keydeck", "keydeck kd keyboard settings");
    }

    private final List<AppItem> allApps = new ArrayList<>();
    private final List<AppItem> pinnedApps = new ArrayList<>();
    private final List<LetterBucket> buckets = new ArrayList<>();

    public synchronized void loadFast(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);

        Map<String, Character> pkgToShortcut = new HashMap<>();
        List<String> pinnedOrder = new ArrayList<>();
        for (Map.Entry<Character, KeyDeckConfig.ShortcutEntry> e : KeyDeckConfig.getShortcuts().entrySet()) {
            pkgToShortcut.put(e.getValue().packageName, e.getKey());
            pinnedOrder.add(e.getValue().packageName);
        }

        List<AppItem> loaded = new ArrayList<>();
        Set<String> seenComp = new HashSet<>();

        for (ResolveInfo ri : resolved) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            String cls = ri.activityInfo.name;
            String compKey = pkg + "/" + cls;
            if (!seenComp.add(compKey)) continue;

            CharSequence rawLabel = ri.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            char sc = pkgToShortcut.containsKey(pkg) ? pkgToShortcut.get(pkg) : 0;
            Drawable icon = null;
            if (sc != 0) {
                try {
                    icon = ri.loadIcon(pm);
                } catch (Throwable ignored) {
                }
            }
            AppItem item = createItem(label, pkg, new ComponentName(pkg, cls), icon, sc);
            loaded.add(item);
        }

        replaceApps(loaded, pinnedOrder);
    }

    synchronized void replaceApps(List<AppItem> items, List<String> pinnedOrder) {
        List<AppItem> loaded = new ArrayList<>(items);
        Map<String, AppItem> byPackage = new HashMap<>();
        for (AppItem item : loaded) byPackage.putIfAbsent(item.packageName, item);
        Collections.sort(loaded, (a, b) -> {
            int sa = a.sectionChar == SECTION_OTHER ? 0 : a.sectionChar;
            int sb = b.sectionChar == SECTION_OTHER ? 0 : b.sectionChar;
            if (sa != sb) return Integer.compare(sa, sb);
            int cmp = a.sortKey.compareTo(b.sortKey);
            return cmp != 0 ? cmp : a.labelLower.compareTo(b.labelLower);
        });

        List<AppItem> pinned = new ArrayList<>();
        for (String pkg : pinnedOrder) {
            AppItem item = byPackage.get(pkg);
            if (item != null) {
                pinned.add(item);
            }
        }

        allApps.clear();
        allApps.addAll(loaded);
        pinnedApps.clear();
        pinnedApps.addAll(pinned);
        rebuildBuckets();
    }

    private void rebuildBuckets() {
        buckets.clear();
        if (!pinnedApps.isEmpty()) {
            buckets.add(new LetterBucket(SECTION_PINNED, new ArrayList<>(pinnedApps)));
        }
        Map<Character, List<AppItem>> grouped = new LinkedHashMap<>();
        for (AppItem item : allApps) {
            List<AppItem> list = grouped.get(item.sectionChar);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(item.sectionChar, list);
            }
            list.add(item);
        }
        if (grouped.containsKey(SECTION_OTHER)) {
            buckets.add(new LetterBucket(SECTION_OTHER, grouped.get(SECTION_OTHER)));
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            if (grouped.containsKey(c)) {
                buckets.add(new LetterBucket(c, grouped.get(c)));
            }
        }
    }

    public Drawable ensureIcon(Context context, AppItem item) {
        if (item.icon != null) return item.icon;
        try {
            Drawable d = context.getPackageManager().getActivityIcon(item.component);
            item.icon = d;
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    public void hydrateRemainingIcons(Context context) {
        List<AppItem> snapshot = getAllApps();
        for (AppItem item : snapshot) {
            if (item.icon == null) {
                ensureIcon(context, item);
            }
        }
    }

    public synchronized List<AppItem> getPinnedApps() {
        return new ArrayList<>(pinnedApps);
    }

    public synchronized List<AppItem> getAllApps() {
        return new ArrayList<>(allApps);
    }

    public synchronized List<LetterBucket> getLetterBuckets() {
        return new ArrayList<>(buckets);
    }

    public synchronized List<AppItem> filter(String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return getAllApps();
        }

        List<Scored> scored = new ArrayList<>();
        for (AppItem item : allApps) {
            int score = scoreMatch(item, q);
            if (score > 0) {
                scored.add(new Scored(item, score));
            }
        }
        Collections.sort(scored, Comparator
            .comparingInt((Scored s) -> -s.score)
            .thenComparing(s -> s.item.sortKey));

        List<AppItem> result = new ArrayList<>(scored.size());
        for (Scored s : scored) {
            result.add(s.item);
        }
        return result;
    }

    private static int scoreMatch(AppItem item, String q) {
        int best = 0;
        if (q.length() == 1 && item.shortcutLetter != 0
            && Character.toLowerCase(item.shortcutLetter) == q.charAt(0)) {
            best = Math.max(best, 115);
        }
        if (item.labelLower.equals(q) || item.sortKey.equals(q)) {
            best = Math.max(best, 150);
        } else if (item.labelLower.startsWith(q)) {
            best = Math.max(best, 120);
        } else if (item.sortKey.startsWith(q)) {
            best = Math.max(best, 108);
        } else if (item.initials.startsWith(q) || item.pinyinInitials.startsWith(q)) {
            best = Math.max(best, 95);
        } else if (item.labelLower.contains(q) || item.sortKey.contains(q)) {
            best = Math.max(best, 70);
        }

        if (!item.aliases.isEmpty()) {
            for (String tok : item.aliases.split(" ")) {
                if (tok.equals(q)) {
                    best = Math.max(best, 140);
                } else if (tok.startsWith(q)) {
                    best = Math.max(best, 110);
                } else if (tok.contains(q)) {
                    best = Math.max(best, 65);
                }
            }
        }

        String pkgLower = item.packageName.toLowerCase(Locale.ROOT);
        if (pkgLower.contains(q)) {
            best = Math.max(best, 40);
        }
        return best;
    }

    private static String toLatinSortKey(String label) {
        if (label == null || label.isEmpty()) return "";
        boolean hasNonAscii = false;
        for (int i = 0; i < label.length(); i++) {
            if (label.charAt(i) > 127) {
                hasNonAscii = true;
                break;
            }
        }
        if (!hasNonAscii) return label.toLowerCase(Locale.ROOT);
        Transliterator tr = getHanTransliterator();
        if (tr != null) {
            try {
                synchronized (tr) {
                    return tr.transliterate(label).toLowerCase(Locale.ROOT);
                }
            } catch (Throwable ignored) {
            }
        }
        return label.toLowerCase(Locale.ROOT);
    }

    private static synchronized Transliterator getHanTransliterator() {
        if (!transliteratorTried) {
            transliteratorTried = true;
            try {
                hanTransliterator = Transliterator.getInstance(PINYIN_TRANSFORM);
            } catch (Throwable ignored) {
                hanTransliterator = null;
            }
        }
        return hanTransliterator;
    }

    private static String sanitizeLatin(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        boolean lastSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                lastSpace = false;
            } else if (Character.isWhitespace(c) || c == '-' || c == '_') {
                if (!lastSpace && sb.length() > 0) {
                    sb.append(' ');
                    lastSpace = true;
                }
            }
        }
        return sb.toString().trim();
    }

    private static char extractSectionChar(String sortKey) {
        if (sortKey == null || sortKey.isEmpty()) return SECTION_OTHER;
        char c = sortKey.charAt(0);
        if (c >= 'a' && c <= 'z') return (char) (c - 'a' + 'A');
        if (c >= 'A' && c <= 'Z') return c;
        return SECTION_OTHER;
    }

    private static String extractInitials(String s) {
        StringBuilder sb = new StringBuilder();
        boolean takeNext = true;
        for (int i = 0; i < s.length();) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isWhitespace(c) || c == '-' || c == '_' || c == '.') {
                takeNext = true;
            } else if (takeNext) {
                sb.appendCodePoint(c);
                takeNext = false;
            }
        }
        return sb.toString();
    }

    private static final class Scored {
        final AppItem item;
        final int score;

        Scored(AppItem item, int score) {
            this.item = item;
            this.score = score;
        }
    }
}
