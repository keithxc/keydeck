package com.keithxc.keydeck.home;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.keithxc.keydeck.home.AppIndex.AppItem;

/**
 * Reusable pure-OLED UI builders for KeyDeckHomeActivity.
 */
final class HomeViews {
    static final int BG_OLED = 0xFF000000;
    static final int SURFACE = 0xFF141414;
    static final int SURFACE_SEL = 0xFF1A3533;
    static final int BORDER = 0xFF262626;
    static final int TEAL = 0xFF80CBC4;
    static final int TEXT_MAIN = 0xFFF1F3F4;
    static final int TEXT_SUB = 0xFF8E949B;

    private HomeViews() {}

    static TextView makeHeaderIconBtn(Context ctx, String icon, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(icon);
        tv.setTextColor(TEXT_MAIN);
        tv.setTextSize(19f);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(makeRoundedBg(SURFACE, BORDER, 48f));
        tv.setOnClickListener(click);
        return tv;
    }

    static TextView makeSectionLabel(Context ctx, String title) {
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(TEXT_SUB);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setPadding(6, 12, 6, 12);
        return tv;
    }

    static View makeGridCell(Context ctx, AppItem item, Drawable icon, boolean selected, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(10, 16, 10, 14);
        card.setBackground(makeRoundedBg(selected ? SURFACE_SEL : SURFACE, selected ? TEAL : BORDER, 22f));

        ImageView iv = new ImageView(ctx);
        if (icon != null) iv.setImageDrawable(icon);
        card.addView(iv, new LinearLayout.LayoutParams(104, 104));

        TextView label = new TextView(ctx);
        String prefix = item.shortcutLetter != 0 ? ("[" + item.shortcutLetter + "] ") : "";
        label.setText(prefix + item.label);
        label.setTextColor(selected ? TEAL : TEXT_MAIN);
        label.setTextSize(11.5f);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, 10, 0, 0);
        card.addView(label);

        card.setOnClickListener(click);
        return card;
    }

    static View makeListRow(Context ctx, AppItem item, Drawable icon, boolean selected, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(20, 16, 22, 16);
        row.setBackground(makeRoundedBg(selected ? SURFACE_SEL : SURFACE, selected ? TEAL : BORDER, 20f));

        ImageView iv = new ImageView(ctx);
        if (icon != null) iv.setImageDrawable(icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(82, 82);
        ilp.rightMargin = 22;
        row.addView(iv, ilp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(ctx);
        name.setText(item.label);
        name.setTextColor(TEXT_MAIN);
        name.setTextSize(15f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(name);

        TextView sub = new TextView(ctx);
        String sc = item.shortcutLetter != 0 ? ("Hold [" + item.shortcutLetter + "]  ·  ") : "";
        sub.setText(sc + item.packageName);
        sub.setTextColor(TEXT_SUB);
        sub.setTextSize(11f);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selected) {
            TextView enterTag = new TextView(ctx);
            enterTag.setTag("enter_tag");
            enterTag.setText("⏎");
            enterTag.setTextColor(TEAL);
            enterTag.setTextSize(18f);
            enterTag.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(enterTag);
        }

        row.setOnClickListener(click);
        return row;
    }

    static View makeScrubBanner(Context ctx, char letter, int count, boolean locked, boolean cancelled) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(10, 6, 10, 16);

        TextView big = new TextView(ctx);
        big.setText(String.valueOf(letter));
        big.setTextColor(cancelled ? TEXT_SUB : TEAL);
        big.setTextSize(26f);
        big.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        big.setPadding(0, 0, 22, 0);
        bar.addView(big);

        TextView meta = new TextView(ctx);
        String hint = cancelled
            ? "RELEASE TO CANCEL"
            : (locked ? ("LOCKED  ·  " + count + " APPS  ·  RELEASE TO LAUNCH")
                : (count + " APPS  ·  SLIDE LEFT TO PICK"));
        meta.setText(hint);
        meta.setTextColor(TEXT_SUB);
        meta.setTextSize(11f);
        meta.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        bar.addView(meta);
        return bar;
    }

    interface AppClickHandler {
        void onAppClick(AppItem item);
    }

    static void populateIconGrid(
        Context ctx, LinearLayout container, AppIndex index, java.util.List<AppItem> items,
        int baseIndex, int selectedIndex, java.util.List<View> outSelectable, AppClickHandler click
    ) {
        int cols = 4;
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                rlp.bottomMargin = 14;
                container.addView(row, rlp);
            }
            AppItem item = items.get(i);
            View cell = makeGridCell(ctx, item, index.ensureIcon(ctx, item), (baseIndex + i) == selectedIndex,
                v -> click.onAppClick(item));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = (i % cols == 0) ? 0 : 7;
            clp.rightMargin = (i % cols == cols - 1) ? 0 : 7;
            row.addView(cell, clp);
            outSelectable.add(cell);
        }
        if (row != null && items.size() % cols != 0) {
            for (int j = 0; j < cols - (items.size() % cols); j++) {
                row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    static void populateCompactList(
        Context ctx, LinearLayout container, AppIndex index, java.util.List<AppItem> items,
        int baseIndex, int selectedIndex, java.util.List<View> outSelectable, AppClickHandler click
    ) {
        for (int i = 0; i < items.size(); i++) {
            AppItem item = items.get(i);
            View rowView = makeListRow(ctx, item, index.ensureIcon(ctx, item), (baseIndex + i) == selectedIndex,
                v -> click.onAppClick(item));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lp.bottomMargin = 10;
            container.addView(rowView, lp);
            outSelectable.add(rowView);
        }
    }

    static View makeWebSearchRow(Context ctx, String query, View.OnClickListener click) {
        LinearLayout webRow = new LinearLayout(ctx);
        webRow.setOrientation(LinearLayout.HORIZONTAL);
        webRow.setGravity(Gravity.CENTER_VERTICAL);
        webRow.setPadding(28, 28, 28, 28);
        webRow.setBackground(makeRoundedBg(SURFACE_SEL, TEAL, 24f));

        TextView tv = new TextView(ctx);
        tv.setText("Search Google for \"" + query + "\"   ⏎");
        tv.setTextColor(TEXT_MAIN);
        tv.setTextSize(15f);
        webRow.addView(tv);
        webRow.setOnClickListener(click);
        return webRow;
    }

    static GradientDrawable makeRoundedBg(int fill, int stroke, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        d.setStroke(2, stroke);
        return d;
    }
}
