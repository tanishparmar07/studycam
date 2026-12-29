package com.tanish.wakeup;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

public class RingActivity extends Activity {
    private static final int[][] PAL = {
        {0xFF000000, 0xFFFFFFFF, 0xFFE04848},
        {0xFFE9E8E4, 0xFF111111, 0xFFC43B3B},
        {0xFF141414, 0xFFFFFFFF, 0xFFFFFFFF},
        {0xFF2A0D0D, 0xFFFFFFFF, 0xFFFF5A5A},
        {0xFF0B1220, 0xFFFFFFFF, 0xFFFFB703},
        {0xFF1A1A1A, 0xFFF5F5F5, 0xFFFF3B3B}
    };
    private static final String[] FACES = {"sans-serif-black", "sans-serif-condensed", "serif", "sans-serif-medium", "sans-serif"};

    private FrameLayout root;
    private FrameLayout overlay;
    private ImageView bg;
    private String card = "";
    private String label = "";
    private String timeTxt = "";
    private boolean textCard;
    private int[] pal = PAL[0];
    private Typeface face = Typeface.DEFAULT_BOLD;
    private String quote = "";
    private String warn1 = "";
    private int W;
    private int H;
    private boolean leaving = false;
    private boolean retried = false;
    private final Random rnd = new Random();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km != null && Build.VERSION.SDK_INT >= 26) km.requestDismissKeyguard(this, null);
        hideBars();
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        setup();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        retried = false;
        setup();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        if (!RingService.ringing) goHome();
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onBackPressed() {
        // the alarm can only be stopped the hard way
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP) return true;
        return super.onKeyDown(code, e);
    }

    private void goHome() {
        if (leaving) return;
        leaving = true;
        Intent m = new Intent(this, MainActivity.class);
        m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(m);
        finish();
    }

    private void setup() {
        if (!RingService.ringing) {
            goHome();
            return;
        }
        SharedPreferences sp = Data.sp(this);
        card = sp.getString("ring_card", "");
        label = sp.getString("ring_label", "Alarm");
        timeTxt = sp.getString("ring_time", "");
        textCard = card.startsWith("t:");
        warn1 = Lines.WARN1[rnd.nextInt(Lines.WARN1.length)];
        root.removeAllViews();
        bg = null;
        if (textCard) {
            int qi = 0;
            try {
                qi = Integer.parseInt(card.substring(2));
            } catch (Exception e) {
                // ignore
            }
            if (qi < 0 || qi >= Lines.QUOTES.length) qi = 0;
            quote = Lines.QUOTES[qi];
            pal = PAL[rnd.nextInt(PAL.length)];
            face = Typeface.create(FACES[rnd.nextInt(FACES.length)], Typeface.BOLD);
            View color = new View(this);
            color.setBackgroundColor(pal[0]);
            root.addView(color, new FrameLayout.LayoutParams(-1, -1));
            View grain = new View(this);
            grain.setBackground(grainDrawable());
            root.addView(grain, new FrameLayout.LayoutParams(-1, -1));
        } else {
            bg = new ImageView(this);
            bg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(bg, new FrameLayout.LayoutParams(-1, -1));
            final String id = card;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final Bitmap bm = Deck.load(RingActivity.this, id, 1600);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isDestroyed() || !id.equals(card)) return;
                            if (bm != null && bg != null) {
                                bg.setImageBitmap(bm);
                            } else if (!retried) {
                                retried = true;
                                Data.sp(RingActivity.this).edit()
                                    .putString("ring_card", "t:" + rnd.nextInt(Lines.QUOTES.length)).apply();
                                setup();
                            }
                        }
                    });
                }
            }).start();
        }
        overlay = new FrameLayout(this);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        root.post(new Runnable() {
            @Override
            public void run() {
                W = root.getWidth();
                H = root.getHeight();
                if (W == 0 || H == 0) {
                    W = getResources().getDisplayMetrics().widthPixels;
                    H = getResources().getDisplayMetrics().heightPixels;
                }
                showRing();
            }
        });
    }

    private BitmapDrawable grainDrawable() {
        int n = 128;
        int[] px = new int[n * n];
        for (int i = 0; i < px.length; i++) {
            int a = rnd.nextInt(34);
            px[i] = (a << 24) | (rnd.nextBoolean() ? 0xFFFFFF : 0x000000);
        }
        Bitmap bm = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        BitmapDrawable d = new BitmapDrawable(getResources(), bm);
        d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return d;
    }

    private int[] regions() {
        int[] r = {0, 1, 2};
        for (int i = 2; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = r[i];
            r[i] = r[j];
            r[j] = t;
        }
        return r;
    }

    private int randGravity() {
        int g = rnd.nextInt(3);
        if (g == 0) return Gravity.START;
        if (g == 1) return Gravity.CENTER_HORIZONTAL;
        return Gravity.END;
    }

    private void place(View v, int region, int gravity, int w, int h) {
        int m = Ui.dp(this, 20);
        int ww = w > 0 ? w : ViewGroup.LayoutParams.WRAP_CONTENT;
        int hh = h > 0 ? h : ViewGroup.LayoutParams.WRAP_CONTENT;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ww, hh, gravity);
        lp.leftMargin = m;
        lp.rightMargin = m;
        int wSpec = w > 0 ? View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
            : View.MeasureSpec.makeMeasureSpec(W - 2 * m, View.MeasureSpec.AT_MOST);
        int hSpec = h > 0 ? View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            : View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.AT_MOST);
        v.measure(wSpec, hSpec);
        int mh = v.getMeasuredHeight();
        float[] starts = {0.05f, 0.37f, 0.68f};
        float regionH = H * 0.27f;
        float slack = Math.max(0f, regionH - mh);
        lp.topMargin = (int) (H * starts[region] + rnd.nextFloat() * slack);
        overlay.addView(v, lp);
    }

    private View titleBlock() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        int col = textCard ? pal[1] : Color.WHITE;
        if (!textCard) {
            box.setBackground(Ui.rr(this, 0xB3000000, 14));
            box.setPadding(p, p, p, p);
        }
        TextView a = Ui.label(this, label, col);
        a.setTextSize(15);
        TextView t = Ui.big(this, timeTxt, 64, col);
        box.addView(a);
        box.addView(t);
        return box;
    }

    private View quoteView() {
        TextView t = new TextView(this);
        SpannableString ss = new SpannableString(quote);
        int sp = ss.length() <= 22 ? 44 : (ss.length() <= 40 ? 36 : 30);
        t.setTextSize(sp);
        t.setTypeface(face);
        t.setTextColor(pal[1]);
        t.setLineSpacing(0f, 1.05f);
        int last = quote.lastIndexOf(' ');
        if (last > 0 && rnd.nextInt(10) < 7) {
            ss.setSpan(new ForegroundColorSpan(pal[2]), last + 1, ss.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(ss);
        int g = rnd.nextInt(3);
        t.setGravity(g == 0 ? Gravity.START : (g == 1 ? Gravity.CENTER_HORIZONTAL : Gravity.END));
        return t;
    }

    private void showRing() {
        overlay.removeAllViews();
        int[] r = regions();
        int bw = (int) (W * 0.62f);
        int bh = Ui.dp(this, 64);
        HoldButton stop = new HoldButton(this, "Hold to stop", 0xFF2B2B2B, Ui.RED, Color.WHITE, new HoldButton.Done() {
            @Override
            public void onDone() {
                showWarn();
            }
        });
        stop.setHoldMs(1000);
        stop.setSubtitle("Hold 1 second");
        if (textCard) {
            View q = quoteView();
            place(q, r[0], Gravity.CENTER_HORIZONTAL, (int) (W * 0.86f), 0);
            place(titleBlock(), r[1], randGravity(), 0, 0);
            place(stop, r[2], randGravity(), bw, bh);
        } else {
            place(titleBlock(), r[0], randGravity(), 0, 0);
            place(stop, r[1], randGravity(), bw, bh);
        }
    }

    private void showWarn() {
        overlay.removeAllViews();
        int[] r = regions();
        TextView q = Ui.tv(this, warn1, 28, textCard ? pal[1] : Color.WHITE, true);
        if (textCard) q.setTypeface(face);
        if (!textCard) {
            int p = Ui.dp(this, 14);
            q.setBackground(Ui.rr(this, 0xB3000000, 14));
            q.setPadding(p, p, p, p);
        }
        place(q, r[0], randGravity(), (int) (W * 0.86f), 0);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView yes = Ui.pill(this, "Yes", false);
        TextView no = Ui.pill(this, "No", true);
        yes.setTextSize(16);
        no.setTextSize(16);
        yes.setBackground(Ui.outline(this, 0xE6000000, 0xFF5A5A5A, 6));
        yes.setGravity(Gravity.CENTER);
        no.setGravity(Gravity.CENTER);
        yes.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishAlarm();
            }
        });
        no.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRing();
            }
        });
        int bw = (int) (W * 0.4f);
        int gap = Ui.dp(this, 12);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(bw, Ui.dp(this, 64));
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(bw, Ui.dp(this, 64));
        l2.leftMargin = gap;
        if (rnd.nextBoolean()) {
            row.addView(yes, l1);
            row.addView(no, l2);
        } else {
            row.addView(no, l1);
            row.addView(yes, l2);
        }
        place(row, r[1], Gravity.CENTER_HORIZONTAL, 0, 0);
    }

    private void finishAlarm() {
        Intent s = new Intent(this, RingService.class);
        s.setAction("stop");
        startService(s);
        goHome();
    }
}
