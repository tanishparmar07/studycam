package com.tanish.wakeup;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.TextView;

final class Ui {
    private Ui() {}

    static final int BG = 0xFF0D0D0D;
    static final int CARD = 0xFF1B1B1B;
    static final int RED = 0xFFC43B3B;
    static final int TXT = 0xFFF2F2F2;
    static final int SUB = 0xFF9A9A9A;
    static final int BLUE = 0xFF2F4F8F;

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable rr(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static TextView tv(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView btn(Context c, String s, int bg, int fg) {
        TextView t = tv(c, s, 14, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rr(c, bg, 10));
        int p = dp(c, 12);
        t.setPadding(p, p, p, p);
        t.setClickable(true);
        return t;
    }
}
