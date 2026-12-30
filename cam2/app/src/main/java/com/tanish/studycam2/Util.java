package com.tanish.studycam2;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.Base64;
import android.view.Gravity;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class Util {
    private Util() {}

    static final int BG = 0xFF0B0D12;
    static final int CARD = 0xFF151926;
    static final int BLUE = 0xFF2B6CFF;
    static final int TXT = 0xFFE8EBF2;
    static final int SUB = 0xFF8D95AA;
    static final int GREEN = 0xFF27AE60;
    static final int RED = 0xFFC0392B;
    static final int AMBER = 0xFFFFD166;
    private static final String ALPHA = "abcdefghjkmnpqrstuvwxyz23456789";

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("sc2", Context.MODE_PRIVATE);
    }

    static String newSecret() {
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 16; i++) b.append(ALPHA.charAt(r.nextInt(ALPHA.length())));
        return b.toString();
    }

    static String rid() {
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(ALPHA.charAt(r.nextInt(ALPHA.length())));
        return b.toString();
    }

    /** Returns the clean 16 character code, or null when the text is not a valid code. */
    static String normCode(String s) {
        if (s == null) return null;
        String t = s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
        return t.length() == 16 ? t : null;
    }

    static String pretty(String s) {
        return s.substring(0, 4) + "-" + s.substring(4, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12, 16);
    }

    static String topic(String secret) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(("studycam2:" + secret).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder("sc-");
            for (int i = 0; i < 20; i++) b.append(String.format(Locale.US, "%02x", d[i]));
            return b.toString();
        } catch (Exception e) {
            return "sc-fallback";
        }
    }

    static String pack(String s) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            GZIPOutputStream g = new GZIPOutputStream(bo);
            g.write(s.getBytes(StandardCharsets.UTF_8));
            g.close();
            return Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP | Base64.URL_SAFE);
        } catch (Exception e) {
            return "";
        }
    }

    static String unpack(String s) {
        try {
            byte[] raw = Base64.decode(s, Base64.NO_WRAP | Base64.URL_SAFE);
            GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(raw));
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = g.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static String dur(long sec) {
        sec = Math.max(0, sec);
        long h = sec / 3600;
        long m = sec % 3600 / 60;
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }

    static String clock(long ms) {
        return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(ms));
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static GradientDrawable rr(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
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

    static TextView btn(Context c, String s, int bg) {
        TextView t = tv(c, s, 15, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rr(bg, dp(c, 12)));
        t.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
        t.setClickable(true);
        return t;
    }
}
