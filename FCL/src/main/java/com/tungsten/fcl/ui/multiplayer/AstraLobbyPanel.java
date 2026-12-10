package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Responsive lobby-only layout. Network and session logic remain in PocoLobby. */
final class AstraLobbyPanel {
    private static final int PANEL = 0xFF11131F;
    private static final int CARD = 0xFF191C2B;
    private static final int BORDER = 0xFF393047;
    private static final int PURPLE = 0xFF7434BD;
    private static final int ACCENT = 0xFFC08AF6;
    private static final int TEXT = 0xFFF5F3FB;
    private static final int MUTED = 0xFFB9B4C8;

    private AstraLobbyPanel() {
    }

    static int dp(Activity a, float n) {
        return Math.round(a.getResources().getDisplayMetrics().density * n);
    }

    private static GradientDrawable shape(Activity a, int fill, int border) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(a, 12));
        d.setStroke(dp(a, 1), border);
        return d;
    }

    static LinearLayout column(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static TextView text(Activity a, String label, int size, boolean bold) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(bold ? TEXT : MUTED);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        t.setPadding(0, dp(a, 4), 0, dp(a, 5));
        return t;
    }

    static void field(Activity a, EditText e) {
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setBackground(shape(a, CARD, BORDER));
        e.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        e.setMinHeight(dp(a, 44));
    }

    static void choice(CompoundButton b) {
        b.setTextColor(TEXT);
        b.setTextSize(14);
        b.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{ACCENT, MUTED}));
    }

    static Button button(Activity a, String title, boolean primary, Runnable callback) {
        Button b = new Button(a);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0xFF8B8498, TEXT}));
        b.setMinHeight(dp(a, 44));
        b.setMinimumHeight(dp(a, 44));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(a, 10), dp(a, 6), dp(a, 10), dp(a, 6));
        b.setBackgroundTintList(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
                shape(a, primary ? PURPLE : CARD, primary ? ACCENT : BORDER), null));
        b.setOnClickListener(v -> callback.run());
        return b;
    }

    static void add(LinearLayout parent, View child, Activity a) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(a, 8);
        parent.addView(child, lp);
    }

    static LinearLayout actions(Activity a, View... buttons) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) {
                lp.leftMargin = dp(a, 8);
            }
            bar.addView(buttons[i], lp);
        }
        return bar;
    }

    static void player(Activity a, LinearLayout row) {
        row.setBackground(shape(a, CARD, BORDER));
        int p = dp(a, 8);
        row.setPadding(p, p, p, p);
    }

    static AlertDialog create(Activity a, String title, String subtitle,
                              LinearLayout body, LinearLayout footer) {
        LinearLayout panel = column(a);
        panel.setBackground(shape(a, PANEL, BORDER));
        int p = dp(a, 12);
        panel.setPadding(p, p, p, p);
        panel.addView(text(a, title, 22, true));
        if (!subtitle.isEmpty()) {
            panel.addView(text(a, subtitle, 12, false));
        }
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams bottom = new LinearLayout.LayoutParams(-1, -2);
        bottom.topMargin = dp(a, 8);
        panel.addView(footer, bottom);
        return new AlertDialog.Builder(a).setView(panel, 0, 0, 0, 0).create();
    }

    static void show(Activity a, AlertDialog dialog) {
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            View decor = a.getWindow().getDecorView();
            int width = decor.getWidth();
            int height = decor.getHeight();
            if (width <= 0) {
                width = a.getResources().getDisplayMetrics().widthPixels;
            }
            if (height <= 0) {
                height = a.getResources().getDisplayMetrics().heightPixels;
            }
            w.setLayout(Math.min(dp(a, 640), Math.max(1, width - dp(a, 28))),
                    Math.min(dp(a, 510), Math.max(1, height - dp(a, 24))));
        }
    }
}
