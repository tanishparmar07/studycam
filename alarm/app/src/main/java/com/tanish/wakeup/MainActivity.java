package com.tanish.wakeup;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends Activity {
    private static final int RC_TREE = 21;
    private static final int RC_RING = 22;
    private static final int RC_AUDIO = 23;
    private static final int THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;
    private static final String[] DAYS = {"M", "T", "W", "T", "F", "S", "S"};

    private FrameLayout content;
    private final TextView[] tabLabels = new TextView[4];
    private final View[] tabBars = new View[4];
    private int cur = 0;
    private static final List<String[]> chat = new ArrayList<>();
    private static Cmd.Plan pending = null;
    private Data.Alarm editing;
    private TextView soundBtn;
    private LinearLayout chatBox;
    private ScrollView chatScroll;
    private TextView clockTv;
    private TextView dateTv;
    private boolean colon = true;
    private final Handler hh = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            hh.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(Ui.hair(this), new LinearLayout.LayoutParams(-1, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.BG);
        String[] names = {"Alarms", "Assistant", "Insights", "Setup"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            TextView t = Ui.label(this, names[i], Ui.SUB);
            t.setTextSize(10);
            t.setGravity(Gravity.CENTER);
            View ind = new View(this);
            ind.setBackgroundColor(Ui.RED);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 2));
            il.topMargin = Ui.dp(this, 7);
            cell.addView(t);
            cell.addView(ind, il);
            cell.setOnClickListener(v -> show(idx));
            tabLabels[i] = t;
            tabBars[i] = ind;
            bar.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(this, 58), 1f));
        }
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        View grain = new View(this);
        grain.setBackground(Ui.grain(this, 22));
        frame.addView(grain, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
        }
        final String tree = Data.sp(this).getString("pic_tree", "");
        if (!tree.isEmpty()) {
            new Thread(() -> Deck.scan(MainActivity.this, Uri.parse(tree))).start();
        }
        Sched.scheduleAll(this);
        show(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cur != 1) show(cur);
    }

    @Override
    protected void onPause() {
        super.onPause();
        hh.removeCallbacks(tick);
        stopPreview();
    }

    private LinearLayout col() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 30));
        return c;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = Ui.dp(this, top);
        return l;
    }

    private void show(int i) {
        cur = i;
        hh.removeCallbacks(tick);
        clockTv = null;
        dateTv = null;
        content.removeAllViews();
        View v;
        if (i == 0) v = buildAlarms();
        else if (i == 1) v = buildAssistant();
        else if (i == 2) v = buildInsights();
        else v = buildSetup();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        content.setAlpha(0f);
        content.animate().alpha(1f).setDuration(200).start();
        for (int k = 0; k < 4; k++) {
            tabLabels[k].setTextColor(k == i ? Ui.TXT : Ui.SUB);
            tabBars[k].setVisibility(k == i ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private CharSequence tspan(String t12, float rel) {
        SpannableString ss = new SpannableString(t12);
        int sp = t12.lastIndexOf(' ');
        if (sp > 0) ss.setSpan(new RelativeSizeSpan(rel), sp, t12.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    private void updateClock() {
        if (clockTv == null) return;
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR);
        if (h == 0) h = 12;
        int m = c.get(Calendar.MINUTE);
        String hs = String.valueOf(h);
        String s = hs + ":" + (m < 10 ? "0" : "") + m;
        colon = !colon;
        SpannableString ss = new SpannableString(s);
        ss.setSpan(new ForegroundColorSpan(colon ? Ui.RED : 0xFF3A1210), hs.length(), hs.length() + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        clockTv.setText(ss);
        if (dateTv != null) {
            String d = new SimpleDateFormat("EEEE  d MMMM", Locale.getDefault()).format(c.getTime());
            dateTv.setText((c.get(Calendar.AM_PM) == 0 ? "AM" : "PM") + "   " + d.toUpperCase(Locale.US));
        }
    }

    // ---------------------------------------------------------------- alarms

    private String daysText(int d) {
        if (d == 127) return "Every day";
        if (d == 0) return "Never";
        if (d == 31) return "Weekdays";
        if (d == 96) return "Weekends";
        String[] n = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if (((d >> i) & 1) != 0) {
                if (b.length() > 0) b.append(" ");
                b.append(n[i]);
            }
        }
        return b.toString();
    }

    private String soundText(String s) {
        return Snd.title(this, s);
    }

    private MediaPlayer prev;
    private TextView playBtn;

    private void stopPreview() {
        hh.removeCallbacks(stopPrev);
        if (prev != null) {
            try {
                prev.stop();
            } catch (Exception e) {
                // ignore
            }
            try {
                prev.release();
            } catch (Exception e) {
                // ignore
            }
            prev = null;
        }
        if (playBtn != null) playBtn.setText("PLAY");
    }

    private final Runnable stopPrev = new Runnable() {
        @Override
        public void run() {
            stopPreview();
        }
    };

    private void togglePreview() {
        if (prev != null) {
            stopPreview();
            return;
        }
        try {
            Uri u = Snd.uri(this, editing.sound);
            MediaPlayer m = new MediaPlayer();
            m.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            m.setDataSource(this, u);
            m.prepare();
            m.start();
            prev = m;
            if (playBtn != null) playBtn.setText("STOP");
            hh.postDelayed(stopPrev, 10000);
            if (editing.sound != null && editing.sound.equals("random")) {
                Toast.makeText(this, "Random: you get a different sound each time", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            prev = null;
            Toast.makeText(this, "Couldn't play this sound", Toast.LENGTH_SHORT).show();
        }
    }

    private View buildAlarms() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        List<Data.Alarm> l = Data.alarms(this);
        int on = 0;
        for (Data.Alarm a : l) if (a.on) on++;
        long nx = Sched.nextOverall(this);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(Ui.RED);
        dot.setBackground(dg);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8));
        dl.rightMargin = Ui.dp(this, 10);
        top.addView(dot, dl);
        top.addView(Ui.label(this, "Wake up", Ui.TXT));
        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(Ui.label(this, "Armed " + on + " / " + l.size(), on > 0 ? Ui.RED : Ui.SUB));
        col.addView(top);
        boolean ovlOk = Settings.canDrawOverlays(this);
        boolean fsiOk = Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager.class).canUseFullScreenIntent();
        if (!ovlOk || !fsiOk) {
            TextView warn = Ui.tv(this, "The alarm may not open by itself. Tap here and allow \"Display over other apps\" (and lock screen) in Setup.", 13, Ui.TXT, false);
            warn.setBackground(Ui.outline(this, 0x33D7261E, Ui.RED, 6));
            warn.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            warn.setOnClickListener(v -> show(3));
            col.addView(warn, lp(-1, -2, 14));
        }

        clockTv = Ui.big(this, "12:00", 104, Ui.TXT);
        col.addView(clockTv, lp(-2, -2, 18));
        dateTv = Ui.label(this, "", Ui.SUB);
        col.addView(dateTv, lp(-2, -2, 4));
        updateClock();
        hh.postDelayed(tick, 1000);

        int doy = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        String q = Lines.QUOTES[(doy * 7) % Lines.QUOTES.length];
        col.addView(Ui.serif(this, "\u201C" + q + "\u201D", 16, Ui.SUB), lp(-1, -2, 18));

        col.addView(Ui.hair(this), lp(-1, 1, 24));
        LinearLayout nextRow = new LinearLayout(this);
        nextRow.setGravity(Gravity.BOTTOM);
        LinearLayout nl = new LinearLayout(this);
        nl.setOrientation(LinearLayout.VERTICAL);
        nl.addView(Ui.label(this, "Next alarm", Ui.SUB));
        TextView nt = Ui.big(this, "", 44, nx > 0 ? Ui.TXT : Ui.DIM);
        if (nx > 0) {
            Calendar nc = Calendar.getInstance();
            nc.setTimeInMillis(nx);
            nt.setText(tspan(Data.t12(nc.get(Calendar.HOUR_OF_DAY), nc.get(Calendar.MINUTE)), 0.4f));
        } else {
            nt.setText("--:--");
        }
        nl.addView(nt, lp(-2, -2, 6));
        nextRow.addView(nl, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView in = Ui.serif(this, nx > 0 ? Data.dayClock(nx).split(" ")[0] + ", in " + Data.dur(nx - System.currentTimeMillis()) : "Nothing armed", 15, Ui.RED);
        nextRow.addView(in);
        col.addView(nextRow, lp(-1, -2, 16));

        LinearLayout ticks = new LinearLayout(this);
        int shown = Math.min(30, Math.max(1, l.size()));
        for (int i = 0; i < shown; i++) {
            View tk = new View(this);
            boolean lit = i < l.size() && l.get(i).on;
            tk.setBackgroundColor(lit ? Ui.RED : Ui.LINE);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, Ui.dp(this, 4), 1f);
            tl.rightMargin = Ui.dp(this, 3);
            ticks.addView(tk, tl);
        }
        col.addView(ticks, lp(-1, -2, 16));

        HoldButton sleep = new HoldButton(this, "Sleeping now", 0xFF0E0E0E, 0xFF55524C, Ui.TXT, this::sleepNow);
        sleep.setSubtitle("Hold 2 seconds  -  turns all alarms on");
        HoldButton wake = new HoldButton(this, "I woke up", 0xFF160908, Ui.RED, 0xFFFFFFFF, this::wakeDialog);
        wake.setSubtitle("Hold 2 seconds  -  turns alarms off");
        col.addView(sleep, lp(-1, Ui.dp(this, 72), 26));
        col.addView(wake, lp(-1, Ui.dp(this, 72), 12));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, "The alarms", Ui.TXT));
        View sp2 = new View(this);
        head.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView allOn = Ui.label(this, "All on", Ui.RED);
        TextView allOff = Ui.label(this, "All off", Ui.SUB);
        allOn.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        allOff.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), 0, Ui.dp(this, 10));
        allOn.setOnClickListener(v -> {
            setAll(true);
            show(0);
        });
        allOff.setOnClickListener(v -> {
            setAll(false);
            show(0);
        });
        head.addView(allOn);
        head.addView(allOff);
        col.addView(head, lp(-1, -2, 30));
        col.addView(Ui.hair(this), lp(-1, 1, 4));

        for (int i = 0; i < l.size(); i++) {
            final Data.Alarm a = l.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
            TextView idx = Ui.serif(this, String.format(Locale.US, "%02d", i + 1), 13, Ui.RED);
            row.addView(idx, new LinearLayout.LayoutParams(Ui.dp(this, 34), -2));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            final TextView tm = Ui.big(this, "", 38, a.on ? Ui.TXT : Ui.DIM);
            tm.setText(tspan(Data.t12(a.hour, a.min), 0.4f));
            final TextView sb = Ui.label(this, a.label + "  \u00B7  " + daysText(a.days), a.on ? Ui.SUB : Ui.DIM);
            TextView sd = Ui.serif(this, soundText(a.sound), 12, Ui.DIM);
            mid.addView(tm);
            mid.addView(sb, lp(-2, -2, 6));
            mid.addView(sd, lp(-2, -2, 2));
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
            Toggle tg = new Toggle(this, a.on, v -> {
                a.on = v;
                Data.upsert(MainActivity.this, a);
                Sched.schedule(MainActivity.this, a);
                tm.setTextColor(v ? Ui.TXT : Ui.DIM);
                sb.setTextColor(v ? Ui.SUB : Ui.DIM);
            });
            row.addView(tg);
            row.setOnClickListener(v -> edit(a, false));
            col.addView(row);
            col.addView(Ui.hair(this), new LinearLayout.LayoutParams(-1, 1));
            row.setAlpha(0f);
            row.setTranslationY(Ui.dp(this, 18));
            row.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(i, 12) * 35L).setDuration(280).start();
        }
        if (l.isEmpty()) {
            col.addView(Ui.serif(this, "Nothing here yet. Open the Assistant tab and type: make 15 alarms from 6:00 to 7:30", 15, Ui.SUB), lp(-1, -2, 20));
        }
        TextView add = Ui.pill(this, "+ New alarm", false);
        add.setOnClickListener(v -> {
            Data.Alarm a = new Data.Alarm();
            a.id = Data.newId(this);
            a.hour = 6;
            a.min = 0;
            a.label = "Morning " + (Data.alarms(this).size() + 1);
            edit(a, true);
        });
        col.addView(add, lp(-1, -2, 22));
        return sv;
    }

    private void setAll(boolean on) {
        List<Data.Alarm> l = Data.alarms(this);
        for (Data.Alarm a : l) a.on = on;
        Data.saveAlarms(this, l);
        Sched.scheduleAll(this);
    }

    private void sleepNow() {
        setAll(true);
        Data.sp(this).edit().putInt("rings", 0).apply();
        Data.addEvent(this, 's', 0);
        long nx = Sched.nextOverall(this);
        Toast.makeText(this, nx > 0 ? "Alarms on. Next: " + Data.dayClock(nx) : "Sleep logged. You have no alarms.", Toast.LENGTH_LONG).show();
        show(0);
    }

    private String norm(String s) {
        return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
    }

    private void wakeDialog() {
        final String phrase = Lines.PHRASES[rnd.nextInt(Lines.PHRASES.length)];
        final EditText et = new EditText(this);
        et.setTextColor(Ui.TXT);
        et.setSingleLine(true);
        et.setHint(phrase);
        et.setHintTextColor(Ui.DIM);
        LinearLayout box = col();
        box.addView(Ui.label(this, "Type this to prove you are up", Ui.SUB));
        box.addView(Ui.big(this, phrase, 30, Ui.RED), lp(-2, -2, 10));
        box.addView(et, lp(-1, -2, 14));
        final AlertDialog d = new AlertDialog.Builder(this, THEME)
            .setTitle("Are you really awake?")
            .setView(box)
            .setPositiveButton("Confirm", null)
            .setNegativeButton("Cancel", null)
            .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (norm(et.getText().toString()).equals(norm(phrase))) {
                d.dismiss();
                doWake();
            } else {
                Toast.makeText(this, "Type it exactly", Toast.LENGTH_SHORT).show();
            }
        }));
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }

    private void doWake() {
        List<Data.Alarm> l = Data.alarms(this);
        for (Data.Alarm a : l) {
            a.on = false;
            Sched.cancel(this, a.id);
        }
        Data.saveAlarms(this, l);
        if (RingService.ringing) {
            Intent s = new Intent(this, RingService.class);
            s.setAction("stop");
            startService(s);
        }
        Data.addEvent(this, 'w', Data.sp(this).getInt("rings", 0));
        Toast.makeText(this, "Good morning. Remaining alarms are off. Tap Sleeping now tonight.", Toast.LENGTH_LONG).show();
        show(0);
    }

    private void paintDays(TextView[] dv) {
        for (int i = 0; i < 7; i++) {
            boolean on = ((editing.days >> i) & 1) != 0;
            dv[i].setBackground(on ? Ui.rr(this, Ui.RED, 22) : Ui.outline(this, 0x00000000, 0xFF3A3A3A, 22));
            dv[i].setTextColor(on ? 0xFFFFFFFF : Ui.SUB);
        }
    }

    private void edit(final Data.Alarm src, final boolean isNew) {
        editing = src.copy();
        final Dialog dlg = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        FrameLayout rootF = new FrameLayout(this);
        rootF.setBackgroundColor(Ui.BG);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        rootF.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        View grain = new View(this);
        grain.setBackground(Ui.grain(this, 22));
        rootF.addView(grain, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, isNew ? "New alarm" : "Edit alarm", Ui.RED));
        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView close = Ui.label(this, "Close", Ui.SUB);
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), 0, Ui.dp(this, 12));
        close.setOnClickListener(v -> dlg.dismiss());
        head.addView(close);
        col.addView(head);

        String[] hrs = new String[12];
        for (int i = 0; i < 12; i++) hrs[i] = String.valueOf(i + 1);
        String[] mns = new String[60];
        for (int i = 0; i < 60; i++) mns[i] = (i < 10 ? "0" : "") + i;
        int h12 = editing.hour % 12;
        if (h12 == 0) h12 = 12;
        final Wheel hw = new Wheel(this, hrs, true, h12 - 1);
        final Wheel mw = new Wheel(this, mns, true, editing.min);
        final Wheel aw = new Wheel(this, new String[]{"AM", "PM"}, false, editing.hour >= 12 ? 1 : 0);
        LinearLayout wl = new LinearLayout(this);
        wl.setGravity(Gravity.CENTER);
        wl.addView(hw);
        TextView colonTv = Ui.big(this, ":", 46, Ui.RED);
        wl.addView(colonTv, new LinearLayout.LayoutParams(Ui.dp(this, 22), -2));
        colonTv.setGravity(Gravity.CENTER);
        wl.addView(mw);
        View gap = new View(this);
        wl.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 14), 1));
        wl.addView(aw);
        col.addView(wl, lp(-1, -2, 20));

        col.addView(Ui.label(this, "Name", Ui.SUB), lp(-2, -2, 26));
        final EditText lab = new EditText(this);
        lab.setText(editing.label);
        lab.setTextColor(Ui.TXT);
        lab.setTypeface(Ui.cond());
        lab.setTextSize(24);
        lab.setSingleLine(true);
        lab.setBackground(null);
        lab.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        col.addView(lab, lp(-1, -2, 2));
        col.addView(Ui.hair(this), lp(-1, 1, 0));

        col.addView(Ui.label(this, "Repeat", Ui.SUB), lp(-2, -2, 24));
        LinearLayout days = new LinearLayout(this);
        final TextView[] dv = new TextView[7];
        for (int i = 0; i < 7; i++) {
            final int bit = i;
            TextView t = Ui.tv(this, DAYS[i], 15, Ui.SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> {
                editing.days ^= (1 << bit);
                paintDays(dv);
            });
            dv[i] = t;
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f);
            dl.rightMargin = Ui.dp(this, 6);
            days.addView(t, dl);
        }
        paintDays(dv);
        col.addView(days, lp(-1, -2, 10));
        LinearLayout presets = new LinearLayout(this);
        String[] pn = {"Every day", "Weekdays", "Weekends"};
        final int[] pv = {127, 31, 96};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView p = Ui.pill(this, pn[i], false);
            p.setTextSize(10);
            p.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
            p.setOnClickListener(v -> {
                editing.days = pv[k];
                paintDays(dv);
            });
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -2, 1f);
            pl.rightMargin = Ui.dp(this, 6);
            presets.addView(p, pl);
        }
        col.addView(presets, lp(-1, -2, 10));

        col.addView(Ui.label(this, "Sound", Ui.SUB), lp(-2, -2, 24));
        soundBtn = Ui.pill(this, soundText(editing.sound), false);
        soundBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        soundBtn.setOnClickListener(v -> chooseSound());
        playBtn = Ui.pill(this, "Play", true);
        playBtn.setOnClickListener(v -> togglePreview());
        LinearLayout soundRow = new LinearLayout(this);
        soundRow.setGravity(Gravity.CENTER_VERTICAL);
        soundRow.addView(soundBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(-2, -2);
        pbl.leftMargin = Ui.dp(this, 8);
        soundRow.addView(playBtn, pbl);
        col.addView(soundRow, lp(-1, -2, 8));
        col.addView(Ui.serif(this, "Tap Play to hear it. Tap the sound name to change it. Default means the alarm tone your phone uses.", 12, Ui.DIM), lp(-1, -2, 8));

        TextView save = Ui.pill(this, "Save alarm", true);
        save.setOnClickListener(v -> {
            editing.hour = (hw.value() + 1) % 12 + (aw.value() == 1 ? 12 : 0);
            editing.min = mw.value();
            String lt = lab.getText().toString().trim();
            editing.label = lt.isEmpty() ? "Alarm" : lt;
            Data.Alarm a = editing;
            if (isNew) a.on = true;
            Data.upsert(MainActivity.this, a);
            Sched.schedule(MainActivity.this, a);
            dlg.dismiss();
            show(0);
        });
        col.addView(save, lp(-1, -2, 30));
        if (!isNew) {
            TextView del = Ui.pill(this, "Delete alarm", false);
            del.setTextColor(Ui.RED);
            del.setOnClickListener(v -> {
                Data.remove(MainActivity.this, src.id);
                dlg.dismiss();
                show(0);
            });
            col.addView(del, lp(-1, -2, 10));
        }
        dlg.setContentView(rootF);
        dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Ui.BG));
        dlg.getWindow().setLayout(-1, -1);
        dlg.getWindow().setStatusBarColor(Ui.BG);
        dlg.getWindow().setNavigationBarColor(Ui.BG);
        dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        dlg.setOnDismissListener(d -> stopPreview());
        dlg.show();
    }

    private void chooseSound() {
        String[] items = {"Phone default alarm tone", "Random sound every time", "Pick a phone ringtone...", "Audio file from phone..."};
        new AlertDialog.Builder(this, THEME).setItems(items, (d, w) -> {
            if (w == 0) {
                editing.sound = "";
                soundBtn.setText(soundText(editing.sound).toUpperCase(Locale.US));
            } else if (w == 1) {
                editing.sound = "random";
                soundBtn.setText(soundText(editing.sound).toUpperCase(Locale.US));
            } else if (w == 2) {
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                startActivityForResult(i, RC_RING);
            } else {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.setType("audio/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i, RC_AUDIO);
            }
        }).show();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == RC_RING && editing != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (u != null) {
                editing.sound = u.toString();
                if (soundBtn != null) soundBtn.setText(soundText(editing.sound).toUpperCase(Locale.US));
            }
        } else if (req == RC_AUDIO && editing != null) {
            Uri u = data.getData();
            if (u != null) {
                try {
                    getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception e) {
                    // ignore
                }
                editing.sound = u.toString();
                if (soundBtn != null) soundBtn.setText(soundText(editing.sound).toUpperCase(Locale.US));
            }
        } else if (req == RC_TREE) {
            final Uri tree = data.getData();
            if (tree == null) return;
            try {
                getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                // ignore
            }
            Data.sp(this).edit().putString("pic_tree", tree.toString()).apply();
            Toast.makeText(this, "Scanning pictures...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                final int n = Deck.scan(MainActivity.this, tree);
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, n + " pictures found", Toast.LENGTH_LONG).show();
                    if (cur == 3) show(3);
                });
            }).start();
        }
    }

    // ------------------------------------------------------------- assistant

    private View buildAssistant() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 6));
        head.addView(Ui.label(this, "Assistant", Ui.RED));
        head.addView(Ui.big(this, "Tell me what to change.", 30, Ui.TXT), lp(-2, -2, 8));
        box.addView(head);

        chatScroll = new ScrollView(this);
        chatScroll.setVerticalScrollBarEnabled(false);
        chatBox = new LinearLayout(this);
        chatBox.setOrientation(LinearLayout.VERTICAL);
        chatBox.setPadding(Ui.dp(this, 22), Ui.dp(this, 6), Ui.dp(this, 22), Ui.dp(this, 10));
        chatScroll.addView(chatBox, new ViewGroup.LayoutParams(-1, -2));
        box.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        final EditText et = new EditText(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 22), 0);
        String[] sug = {"make 15 alarms from 6:00 to 7:30", "rename all to Wake", "set all sounds random", "list sounds", "turn off all", "turn on all", "move everything 10 minutes earlier", "next alarm", "list", "help"};
        for (final String s : sug) {
            TextView c = Ui.pill(this, s, false);
            c.setTextSize(10);
            c.setLetterSpacing(0.08f);
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
            c.setOnClickListener(v -> {
                et.setText(s);
                et.setSelection(s.length());
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            cl.rightMargin = Ui.dp(this, 8);
            chips.addView(c, cl);
        }
        hs.addView(chips);
        box.addView(hs, lp(-1, -2, 6));

        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), Ui.dp(this, 14));
        et.setTextColor(Ui.TXT);
        et.setHintTextColor(Ui.DIM);
        et.setHint("Type a command...");
        et.setTextSize(16);
        et.setBackground(null);
        TextView send = Ui.pill(this, "Send", true);
        in.addView(et, new LinearLayout.LayoutParams(0, -2, 1f));
        in.addView(send, new LinearLayout.LayoutParams(-2, -2));
        box.addView(Ui.hair(this), new LinearLayout.LayoutParams(-1, 1));
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        if (chat.isEmpty()) {
            chat.add(new String[]{"a", "I can edit your alarms for you, so you never do it one by one. Tap a suggestion below, or type help."});
        }
        renderChat();
        send.setOnClickListener(v -> {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            et.setText("");
            chat.add(new String[]{"u", t});
            Cmd.Plan pl = Cmd.parse(MainActivity.this, t);
            chat.add(new String[]{"a", pl.text});
            pending = pl.apply != null ? pl : null;
            renderChat();
        });
        return box;
    }

    private void renderChat() {
        chatBox.removeAllViews();
        for (String[] m : chat) {
            boolean user = m[0].equals("u");
            LinearLayout blk = new LinearLayout(this);
            blk.setOrientation(LinearLayout.VERTICAL);
            TextView who = Ui.label(this, user ? "You" : "Assistant", user ? Ui.SUB : Ui.RED);
            TextView body = user ? Ui.serif(this, m[1], 16, Ui.TXT) : Ui.tv(this, m[1], 15, Ui.TXT, false);
            body.setLineSpacing(0f, 1.15f);
            if (user) {
                who.setGravity(Gravity.END);
                body.setGravity(Gravity.END);
            }
            blk.addView(who);
            blk.addView(body, lp(-2, -2, 4));
            LinearLayout.LayoutParams l = lp(-1, -2, 18);
            chatBox.addView(blk, l);
        }
        if (pending != null) {
            LinearLayout row = new LinearLayout(this);
            TextView yes = Ui.pill(this, "Confirm", true);
            TextView no = Ui.pill(this, "Cancel", false);
            yes.setOnClickListener(v -> {
                Cmd.Plan p = pending;
                pending = null;
                if (p != null && p.apply != null) p.apply.run();
                chat.add(new String[]{"a", "Done."});
                renderChat();
            });
            no.setOnClickListener(v -> {
                pending = null;
                chat.add(new String[]{"a", "Cancelled."});
                renderChat();
            });
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
            a.rightMargin = Ui.dp(this, 8);
            row.addView(yes, a);
            row.addView(no, new LinearLayout.LayoutParams(0, -2, 1f));
            chatBox.addView(row, lp(-1, -2, 16));
        }
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // -------------------------------------------------------------- insights

    private LinearLayout stat(String label, CharSequence value) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(Ui.label(this, label, Ui.SUB));
        TextView v = Ui.big(this, "", 40, Ui.TXT);
        v.setText(value);
        c.addView(v, lp(-2, -2, 6));
        return c;
    }

    private String clockAvg(List<long[]> n) {
        long sum = 0;
        for (long[] x : n) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(x[1]);
            sum += c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        }
        int avg = (int) (sum / n.size());
        return Data.t12(avg / 60, avg % 60);
    }

    private View buildInsights() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        col.addView(Ui.label(this, "Insights", Ui.RED));
        col.addView(Ui.big(this, "Your mornings.", 30, Ui.TXT), lp(-2, -2, 8));
        List<Data.Ev> ev = Data.events(this);
        List<long[]> nights = new ArrayList<>();
        long lastSleep = 0;
        for (Data.Ev e : ev) {
            if (e.k == 's') {
                lastSleep = e.t;
            } else {
                long sl = (lastSleep > 0 && e.t > lastSleep && e.t - lastSleep < 20 * 3600000L) ? lastSleep : 0;
                nights.add(new long[]{sl, e.t, e.n});
                lastSleep = 0;
            }
        }
        if (nights.isEmpty()) {
            col.addView(Ui.serif(this, "Nothing to show yet. Hold Sleeping now when you go to bed and I woke up when you get up. Your wake-up times and the hours you sleep will appear here.", 16, Ui.SUB), lp(-1, -2, 22));
            return sv;
        }
        int from = Math.max(0, nights.size() - 7);
        List<long[]> last7 = nights.subList(from, nights.size());
        double sleepSum = 0;
        int sleepN = 0;
        double alarmSum = 0;
        int alarmN = 0;
        for (long[] x : last7) {
            if (x[0] > 0) {
                sleepSum += (x[1] - x[0]) / 3600000.0;
                sleepN++;
            }
            if (x[2] > 0) {
                alarmSum += x[2];
                alarmN++;
            }
        }
        long[] lastN = nights.get(nights.size() - 1);
        col.addView(Ui.hair(this), lp(-1, 1, 22));
        LinearLayout r1 = new LinearLayout(this);
        r1.addView(stat("Last wake-up", tspan(Data.clock(lastN[1]).toUpperCase(Locale.US), 0.4f)), new LinearLayout.LayoutParams(0, -2, 1f));
        r1.addView(stat("Average wake-up", tspan(clockAvg(last7), 0.4f)), new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(r1, lp(-1, -2, 20));
        LinearLayout r2 = new LinearLayout(this);
        String sl = sleepN > 0 ? String.format(Locale.US, "%.1f H", sleepSum / sleepN) : "-";
        r2.addView(stat("Average sleep", tspan(sl, 0.45f)), new LinearLayout.LayoutParams(0, -2, 1f));
        r2.addView(stat("Woke on alarm", alarmN > 0 ? String.format(Locale.US, "#%.1f", alarmSum / alarmN) : "-"), new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(r2, lp(-1, -2, 22));
        col.addView(Ui.hair(this), lp(-1, 1, 24));

        LinearLayout ch = new LinearLayout(this);
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.addView(Ui.label(this, "Hours slept", Ui.TXT));
        View sp = new View(this);
        ch.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        ch.addView(Ui.label(this, "Goal 8h", Ui.RED));
        col.addView(ch, lp(-1, -2, 22));
        Chart chart = new Chart(this);
        double[] vals = new double[last7.size()];
        String[] labs = new String[last7.size()];
        SimpleDateFormat f = new SimpleDateFormat("EEE", Locale.getDefault());
        for (int i = 0; i < last7.size(); i++) {
            long[] x = last7.get(i);
            vals[i] = x[0] > 0 ? (x[1] - x[0]) / 3600000.0 : 0;
            labs[i] = f.format(new Date(x[1]));
        }
        chart.set(vals, labs);
        col.addView(chart, lp(-1, -2, 8));

        col.addView(Ui.label(this, "History", Ui.TXT), lp(-2, -2, 26));
        col.addView(Ui.hair(this), lp(-1, 1, 10));
        int shown = 0;
        for (int i = nights.size() - 1; i >= 0 && shown < 14; i--, shown++) {
            long[] x = nights.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.addView(Ui.label(this, Data.dayName(x[1]), Ui.SUB));
            String w = "Woke " + Data.clock(x[1]) + (x[2] > 0 ? "  -  alarm " + x[2] : "  -  before alarms");
            left.addView(Ui.tv(this, w, 14, Ui.TXT, false), lp(-2, -2, 5));
            if (x[0] > 0) left.addView(Ui.serif(this, "Slept " + Data.clock(x[0]) + " to " + Data.clock(x[1]), 12, Ui.DIM), lp(-2, -2, 2));
            row.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(Ui.big(this, x[0] > 0 ? Data.dur(x[1] - x[0]).toUpperCase(Locale.US) : "-", 24, x[0] > 0 ? Ui.RED : Ui.DIM));
            col.addView(row);
            col.addView(Ui.hair(this), new LinearLayout.LayoutParams(-1, 1));
        }
        return sv;
    }

    // ----------------------------------------------------------------- setup

    private View item(String title, String status, boolean ok, String b1, View.OnClickListener l1, String b2, View.OnClickListener l2) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 18));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = Ui.tv(this, ok ? "\u2713" : "", 12, 0xFFFFFFFF, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(ok ? Ui.rr(this, Ui.RED, 12) : Ui.outline(this, 0x00000000, Ui.RED, 12));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        ml.rightMargin = Ui.dp(this, 12);
        top.addView(mark, ml);
        top.addView(Ui.label(this, title, Ui.TXT));
        c.addView(top);
        TextView st = Ui.serif(this, status, 13, ok ? Ui.SUB : Ui.TXT);
        LinearLayout.LayoutParams sl = lp(-2, -2, 8);
        sl.leftMargin = Ui.dp(this, 34);
        c.addView(st, sl);
        if (b1 != null) {
            LinearLayout row = new LinearLayout(this);
            TextView t1 = Ui.pill(this, b1, true);
            t1.setOnClickListener(l1);
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
            a.rightMargin = Ui.dp(this, 8);
            row.addView(t1, a);
            if (b2 != null) {
                TextView t2 = Ui.pill(this, b2, false);
                t2.setOnClickListener(l2);
                row.addView(t2, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            LinearLayout.LayoutParams rl = lp(-1, -2, 12);
            rl.leftMargin = Ui.dp(this, 34);
            c.addView(row, rl);
        }
        return c;
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open that screen", Toast.LENGTH_SHORT).show();
        }
    }

    private void addItem(LinearLayout col, View v) {
        col.addView(v);
        col.addView(Ui.hair(this), new LinearLayout.LayoutParams(-1, 1));
    }

    private View buildSetup() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        col.addView(Ui.label(this, "Setup", Ui.RED));
        col.addView(Ui.big(this, "Make it unstoppable.", 30, Ui.TXT), lp(-2, -2, 8));
        col.addView(Ui.serif(this, "Do all of these once so the alarm always rings.", 14, Ui.SUB), lp(-2, -2, 6));
        col.addView(Ui.hair(this), lp(-1, 1, 18));
        final String pkg = getPackageName();

        boolean notif = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        addItem(col, item("Notifications", notif ? "Allowed" : "Not allowed yet", notif,
            notif ? null : "Allow", v -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
            }, null, null));

        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean fsi = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent();
        addItem(col, item("Show alarm over lock screen", fsi ? "Allowed" : "Not allowed yet", fsi,
            fsi ? null : "Open setting", v -> {
                if (Build.VERSION.SDK_INT >= 34) {
                    open(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + pkg)));
                }
            }, null, null));

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean bat = pm.isIgnoringBatteryOptimizations(pkg);
        addItem(col, item("Battery: unrestricted", bat ? "Unrestricted" : "Not unrestricted yet", bat,
            "Allow", v -> open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg))),
            "App battery page", v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)))));

        boolean ovl = Settings.canDrawOverlays(this);
        addItem(col, item("Display over other apps", ovl ? "Allowed" : "Recommended, not allowed yet", ovl,
            ovl ? null : "Open setting", v -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))), null, null));

        final SharedPreferences sp = Data.sp(this);
        int mine = Deck.userPics(this).size();
        String ps = Deck.builtInCount(this) + " built-in pictures, " + mine + " from your folder, " + Lines.QUOTES.length + " text screens. Left in the deck before it reshuffles: " + Deck.remaining(this);
        addItem(col, item("Pictures", ps, true,
            "Add pictures folder", v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(i, RC_TREE);
            },
            "Rescan", v -> {
                final String tree = sp.getString("pic_tree", "");
                if (tree.isEmpty()) {
                    Toast.makeText(this, "Pick a folder first", Toast.LENGTH_SHORT).show();
                    return;
                }
                new Thread(() -> {
                    final int n = Deck.scan(MainActivity.this, Uri.parse(tree));
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, n + " pictures found", Toast.LENGTH_LONG).show();
                        if (cur == 3) show(3);
                    });
                }).start();
            }));

        addItem(col, item("Test the alarm", "Rings in 10 seconds with the full screen. Lock the phone first to test properly.", false,
            "Test in 10 seconds", v -> {
                Sched.test(this);
                Toast.makeText(this, "Test alarm in 10 seconds", Toast.LENGTH_SHORT).show();
            }, null, null));

        col.addView(Ui.serif(this, "OnePlus tip: also open Settings, Battery, Battery optimization (or App battery management), find Wake Up and choose Don't optimize or Allow background activity. Allow Auto-launch if you see it.", 13, Ui.SUB), lp(-1, -2, 18));
        return sv;
    }
}
