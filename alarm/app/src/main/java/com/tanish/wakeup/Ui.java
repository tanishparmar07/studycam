package com.tanish.wakeup;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import java.util.Locale;
import java.util.Random;

final class Ui {
    private Ui() {}

    static final int BG = 0xFF070707;
    static final int CARD = 0xFF121212;
    static final int LINE = 0xFF262626;
    static final int RED = 0xFFD7261E;
    static final int TXT = 0xFFF4F1EA;
    static final int SUB = 0xFF8A8780;
    static final int DIM = 0xFF4E4C48;

    static Typeface cond() {
        return Typeface.create("sans-serif-condensed", Typeface.BOLD);
    }

    static Typeface serifI() {
        return Typeface.create("serif", Typeface.ITALIC);
    }

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable rr(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable outline(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(Math.max(1, dp(c, 1)), stroke);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static TextView tv(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView label(Context c, String s, int color) {
        TextView t = tv(c, s.toUpperCase(Locale.US), 11, color, true);
        t.setLetterSpacing(0.2f);
        return t;
    }

    static TextView big(Context c, String s, float sp, int color) {
        TextView t = tv(c, s, sp, color, true);
        t.setTypeface(cond());
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView serif(Context c, String s, float sp, int color) {
        TextView t = tv(c, s, sp, color, false);
        t.setTypeface(serifI());
        return t;
    }

    static View hair(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        return v;
    }

    static TextView btn(Context c, String s, int bg, int fg) {
        TextView t = tv(c, s, 14, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rr(c, bg, 6));
        int p = dp(c, 12);
        t.setPadding(p, p, p, p);
        t.setClickable(true);
        return t;
    }

    static TextView pill(Context c, String s, boolean filled) {
        TextView t = tv(c, s.toUpperCase(Locale.US), 12, filled ? 0xFFFFFFFF : TXT, true);
        t.setLetterSpacing(0.15f);
        t.setGravity(Gravity.CENTER);
        t.setBackground(filled ? rr(c, RED, 6) : outline(c, 0x00000000, 0xFF3A3A3A, 6));
        t.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        t.setClickable(true);
        return t;
    }

    static BitmapDrawable grain(Context c, int maxAlpha) {
        int n = 128;
        Random r = new Random(7);
        int[] px = new int[n * n];
        for (int i = 0; i < px.length; i++) {
            int a = r.nextInt(maxAlpha);
            px[i] = (a << 24) | (r.nextBoolean() ? 0xFFFFFF : 0x000000);
        }
        Bitmap bm = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        BitmapDrawable d = new BitmapDrawable(c.getResources(), bm);
        d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return d;
    }
}
