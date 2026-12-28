package com.tanish.wakeup;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.Switch;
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
    private final TextView[] tabs = new TextView[4];
    private int cur = 0;
    private static final List<String[]> chat = new ArrayList<>();
    private static Cmd.Plan pending = null;
    private Data.Alarm editing;
    private TextView soundBtn;
    private LinearLayout chatBox;
    private ScrollView chatScroll;
    private final Random rnd = new Random();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.CARD);
        String[] names = {"Alarms", "Assistant", "Insights", "Setup"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView t = Ui.tv(this, names[i], 13, Ui.SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> show(idx));
            tabs[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f));
        }
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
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

    private LinearLayout col() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        c.setPadding(p, p, p, p);
        return c;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = Ui.dp(this, top);
        return l;
    }

    private void show(int i) {
        cur = i;
        content.removeAllViews();
        View v;
        if (i == 0) v = buildAlarms();
        else if (i == 1) v = buildAssistant();
        else if (i == 2) v = buildInsights();
        else v = buildSetup();
        content.addView(v, new FrameLayout.LayoutParams(-1, -1));
        for (int k = 0; k < 4; k++) tabs[k].setTextColor(k == i ? Ui.RED : Ui.SUB);
    }

    // ---------------------------------------------------------------- alarms

    private String daysText(int d) {
        if (d == 127) return "Every day";
        if (d == 0) return "Never";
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
        if (s == null || s.isEmpty()) return "Default sound";
        if (s.equals("random")) return "Random sound";
        try {
            String t = RingtoneManager.getRingtone(this, Uri.parse(s)).getTitle(this);
            if (t != null && !t.isEmpty()) return t;
        } catch (Exception e) {
            // ignore
        }
        return "Custom sound";
    }

    private View buildAlarms() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        List<Data.Alarm> l = Data.alarms(this);
        int on = 0;
        for (Data.Alarm a : l) if (a.on) on++;
        long nx = Sched.nextOverall(this);
        String st = on + " of " + l.size() + " alarms on";
        if (nx > 0) st += "\nNext: " + Data.dayClock(nx) + "  (in " + Data.dur(nx - System.currentTimeMillis()) + ")";
        col.addView(Ui.tv(this, st, 15, Ui.TXT, false));

        HoldButton sleep = new HoldButton(this, "Hold: sleeping now", 0xFF1F3158, 0xFF4A74C9, 0xFFFFFFFF, this::sleepNow);
        HoldButton wake = new HoldButton(this, "Hold: I woke up", 0xFF4A1A1A, Ui.RED, 0xFFFFFFFF, this::wakeDialog);
        col.addView(sleep, lp(-1, Ui.dp(this, 64), 12));
        col.addView(wake, lp(-1, Ui.dp(this, 64), 10));

        LinearLayout row = new LinearLayout(this);
        TextView allOn = Ui.btn(this, "All on", Ui.CARD, Ui.TXT);
        TextView allOff = Ui.btn(this, "All off", Ui.CARD, Ui.TXT);
        TextView add = Ui.btn(this, "+ Add alarm", Ui.RED, 0xFFFFFFFF);
        allOn.setOnClickListener(v -> {
            setAll(true);
            show(0);
        });
        allOff.setOnClickListener(v -> {
            setAll(false);
            show(0);
        });
        add.setOnClickListener(v -> {
            Data.Alarm a = new Data.Alarm();
            a.id = Data.newId(this);
            a.hour = 6;
            a.min = 0;
            a.label = "Morning " + (Data.alarms(this).size() + 1);
            edit(a, true);
        });
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, -2, 1f);
        r1.rightMargin = Ui.dp(this, 8);
        row.addView(allOn, r1);
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(0, -2, 1f);
        r2.rightMargin = Ui.dp(this, 8);
        row.addView(allOff, r2);
        row.addView(add, new LinearLayout.LayoutParams(0, -2, 1.4f));
        col.addView(row, lp(-1, -2, 12));

        for (final Data.Alarm a : l) {
            LinearLayout item = new LinearLayout(this);
            item.setBackground(Ui.rr(this, Ui.CARD, 12));
            item.setGravity(Gravity.CENTER_VERTICAL);
            int p = Ui.dp(this, 14);
            item.setPadding(p, p, p, p);
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            TextView t = Ui.tv(this, Data.t12(a.hour, a.min), 26, a.on ? Ui.TXT : Ui.SUB, true);
            TextView s = Ui.tv(this, a.label + "  -  " + daysText(a.days) + "  -  " + soundText(a.sound), 12, Ui.SUB, false);
            left.addView(t);
            left.addView(s);
            item.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
            Switch sw = new Switch(this);
            sw.setChecked(a.on);
            sw.setOnCheckedChangeListener((cb, checked) -> {
                a.on = checked;
                Data.upsert(MainActivity.this, a);
                Sched.schedule(MainActivity.this, a);
                t.setTextColor(checked ? Ui.TXT : Ui.SUB);
            });
            item.addView(sw);
            item.setOnClickListener(v -> edit(a, false));
            col.addView(item, lp(-1, -2, 10));
        }
        if (l.isEmpty()) {
            col.addView(Ui.tv(this, "No alarms yet. Tap Add alarm, or open the Assistant tab and type: make 15 alarms from 6:00 to 7:30", 14, Ui.SUB, false), lp(-1, -2, 16));
        }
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
        LinearLayout box = col();
        box.addView(Ui.tv(this, "Type this to prove you are up:", 14, Ui.SUB, false));
        box.addView(Ui.tv(this, phrase, 22, Ui.RED, true), lp(-2, -2, 6));
        box.addView(et, lp(-1, -2, 10));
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

    private void edit(final Data.Alarm src, final boolean isNew) {
        editing = src.copy();
        ScrollView sv = new ScrollView(this);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        LinearLayout pick = new LinearLayout(this);
        pick.setGravity(Gravity.CENTER);
        final NumberPicker hp = new NumberPicker(this);
        hp.setMinValue(1);
        hp.setMaxValue(12);
        int h12 = editing.hour % 12;
        if (h12 == 0) h12 = 12;
        hp.setValue(h12);
        final NumberPicker mp = new NumberPicker(this);
        mp.setMinValue(0);
        mp.setMaxValue(59);
        mp.setFormatter(v -> String.format(Locale.US, "%02d", v));
        mp.setValue(editing.min);
        final NumberPicker ap = new NumberPicker(this);
        ap.setMinValue(0);
        ap.setMaxValue(1);
        ap.setDisplayedValues(new String[]{"AM", "PM"});
        ap.setValue(editing.hour >= 12 ? 1 : 0);
        pick.addView(hp);
        pick.addView(mp);
        pick.addView(ap);
        col.addView(pick);
        final EditText lab = new EditText(this);
        lab.setText(editing.label);
        lab.setTextColor(Ui.TXT);
        lab.setSingleLine(true);
        col.addView(lab, lp(-1, -2, 8));

        LinearLayout days = new LinearLayout(this);
        final TextView[] dv = new TextView[7];
        for (int i = 0; i < 7; i++) {
            final int bit = i;
            TextView t = Ui.tv(this, DAYS[i], 15, Ui.TXT, true);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.rr(this, ((editing.days >> i) & 1) != 0 ? Ui.RED : Ui.CARD, 20));
            t.setOnClickListener(v -> {
                editing.days ^= (1 << bit);
                v.setBackground(Ui.rr(MainActivity.this, ((editing.days >> bit) & 1) != 0 ? Ui.RED : Ui.CARD, 20));
            });
            dv[i] = t;
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f);
            dl.rightMargin = Ui.dp(this, 4);
            days.addView(t, dl);
        }
        col.addView(days, lp(-1, -2, 12));

        soundBtn = Ui.btn(this, "Sound: " + soundText(editing.sound), Ui.CARD, Ui.TXT);
        soundBtn.setOnClickListener(v -> chooseSound());
        col.addView(soundBtn, lp(-1, -2, 12));

        AlertDialog.Builder b = new AlertDialog.Builder(this, THEME)
            .setTitle(isNew ? "New alarm" : "Edit alarm")
            .setView(sv)
            .setPositiveButton("Save", (d, w) -> {
                editing.hour = (hp.getValue() % 12) + (ap.getValue() == 1 ? 12 : 0);
                editing.min = mp.getValue();
                String lt = lab.getText().toString().trim();
                editing.label = lt.isEmpty() ? "Alarm" : lt;
                Data.Alarm a = editing;
                if (isNew) a.on = true;
                Data.upsert(MainActivity.this, a);
                Sched.schedule(MainActivity.this, a);
                show(0);
            })
            .setNegativeButton("Cancel", null);
        if (!isNew) {
            b.setNeutralButton("Delete", (d, w) -> {
                Data.remove(MainActivity.this, src.id);
                show(0);
            });
        }
        b.show();
    }

    private void chooseSound() {
        String[] items = {"Default alarm sound", "Random sound every time", "Phone ringtones...", "Audio file from phone..."};
        new AlertDialog.Builder(this, THEME).setItems(items, (d, w) -> {
            if (w == 0) {
                editing.sound = "";
                soundBtn.setText("Sound: " + soundText(editing.sound));
            } else if (w == 1) {
                editing.sound = "random";
                soundBtn.setText("Sound: " + soundText(editing.sound));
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
                if (soundBtn != null) soundBtn.setText("Sound: " + soundText(editing.sound));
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
                if (soundBtn != null) soundBtn.setText("Sound: " + soundText(editing.sound));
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
        chatScroll = new ScrollView(this);
        chatBox = col();
        chatScroll.addView(chatBox, new ViewGroup.LayoutParams(-1, -2));
        box.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 8);
        in.setPadding(p, p, p, p);
        final EditText et = new EditText(this);
        et.setTextColor(Ui.TXT);
        et.setHintTextColor(Ui.SUB);
        et.setHint("make 15 alarms from 6:00 to 7:30");
        TextView send = Ui.btn(this, "Send", Ui.RED, 0xFFFFFFFF);
        in.addView(et, new LinearLayout.LayoutParams(0, -2, 1f));
        in.addView(send, new LinearLayout.LayoutParams(-2, -2));
        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        if (chat.isEmpty()) {
            chat.add(new String[]{"a", "I can edit your alarms for you. Type help to see examples."});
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
            TextView t = Ui.tv(this, m[1], 14, Ui.TXT, false);
            t.setBackground(Ui.rr(this, user ? 0xFF2B2B2B : Ui.CARD, 12));
            int p = Ui.dp(this, 12);
            t.setPadding(p, p, p, p);
            LinearLayout.LayoutParams l = lp(-2, -2, 8);
            l.gravity = user ? Gravity.END : Gravity.START;
            chatBox.addView(t, l);
        }
        if (pending != null) {
            LinearLayout row = new LinearLayout(this);
            TextView yes = Ui.btn(this, "Confirm", Ui.RED, 0xFFFFFFFF);
            TextView no = Ui.btn(this, "Cancel", Ui.CARD, Ui.TXT);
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
            chatBox.addView(row, lp(-1, -2, 10));
        }
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // -------------------------------------------------------------- insights

    private TextView metric(String label, String value) {
        TextView t = Ui.tv(this, label + "\n" + value, 13, Ui.SUB, false);
        t.setBackground(Ui.rr(this, Ui.CARD, 12));
        int p = Ui.dp(this, 12);
        t.setPadding(p, p, p, p);
        android.text.SpannableString ss = new android.text.SpannableString(label + "\n" + value);
        ss.setSpan(new android.text.style.ForegroundColorSpan(Ui.TXT), label.length() + 1, ss.length(), 0);
        ss.setSpan(new android.text.style.RelativeSizeSpan(1.5f), label.length() + 1, ss.length(), 0);
        t.setText(ss);
        return t;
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
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        col.addView(Ui.tv(this, "Insights", 20, Ui.TXT, true));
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
            col.addView(Ui.tv(this, "No data yet. Hold Sleeping now when you go to bed and Wake up when you get up. Your wake-up times and sleep hours will show here.", 14, Ui.SUB, false), lp(-1, -2, 12));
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
        LinearLayout r1 = new LinearLayout(this);
        TextView m1 = metric("Last wake-up", Data.clock(lastN[1]));
        TextView m2 = metric("Avg wake-up (7 days)", clockAvg(last7));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
        a.rightMargin = Ui.dp(this, 8);
        r1.addView(m1, a);
        r1.addView(m2, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(r1, lp(-1, -2, 12));
        LinearLayout r2 = new LinearLayout(this);
        TextView m3 = metric("Avg sleep (7 days)", sleepN > 0 ? String.format(Locale.US, "%.1f h", sleepSum / sleepN) : "-");
        TextView m4 = metric("Avg alarm you woke on", alarmN > 0 ? String.format(Locale.US, "%.1f", alarmSum / alarmN) : "-");
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -2, 1f);
        b.rightMargin = Ui.dp(this, 8);
        r2.addView(m3, b);
        r2.addView(m4, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(r2, lp(-1, -2, 8));

        col.addView(Ui.tv(this, "Hours slept, last nights", 14, Ui.SUB, false), lp(-1, -2, 16));
        Chart ch = new Chart(this);
        double[] vals = new double[last7.size()];
        String[] labs = new String[last7.size()];
        SimpleDateFormat f = new SimpleDateFormat("EEE", Locale.getDefault());
        for (int i = 0; i < last7.size(); i++) {
            long[] x = last7.get(i);
            vals[i] = x[0] > 0 ? (x[1] - x[0]) / 3600000.0 : 0;
            labs[i] = f.format(new Date(x[1]));
        }
        ch.set(vals, labs);
        col.addView(ch, lp(-1, -2, 6));

        col.addView(Ui.tv(this, "History", 14, Ui.SUB, false), lp(-1, -2, 16));
        int shown = 0;
        for (int i = nights.size() - 1; i >= 0 && shown < 14; i--, shown++) {
            long[] x = nights.get(i);
            String s = Data.dayName(x[1]) + "\nWoke " + Data.clock(x[1]);
            s += x[2] > 0 ? "  (alarm " + x[2] + ")" : "  (before alarms)";
            if (x[0] > 0) s += "\nSlept " + Data.clock(x[0]) + " to " + Data.clock(x[1]) + "  =  " + Data.dur(x[1] - x[0]);
            else s += "\nNo sleep time logged";
            TextView t = Ui.tv(this, s, 13, Ui.TXT, false);
            t.setBackground(Ui.rr(this, Ui.CARD, 12));
            int p = Ui.dp(this, 12);
            t.setPadding(p, p, p, p);
            col.addView(t, lp(-1, -2, 8));
        }
        return sv;
    }

    // ----------------------------------------------------------------- setup

    private View item(String title, String status, boolean ok, String b1, View.OnClickListener l1, String b2, View.OnClickListener l2) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.rr(this, Ui.CARD, 12));
        int p = Ui.dp(this, 14);
        c.setPadding(p, p, p, p);
        c.addView(Ui.tv(this, title, 15, Ui.TXT, true));
        c.addView(Ui.tv(this, status, 13, ok ? 0xFF6CC070 : 0xFFE0A030, false));
        if (b1 != null) {
            LinearLayout row = new LinearLayout(this);
            TextView t1 = Ui.btn(this, b1, Ui.RED, 0xFFFFFFFF);
            t1.setOnClickListener(l1);
            LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
            a.rightMargin = Ui.dp(this, 8);
            row.addView(t1, a);
            if (b2 != null) {
                TextView t2 = Ui.btn(this, b2, 0xFF2B2B2B, Ui.TXT);
                t2.setOnClickListener(l2);
                row.addView(t2, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            c.addView(row, lp(-1, -2, 10));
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

    private View buildSetup() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = col();
        sv.addView(col, new ViewGroup.LayoutParams(-1, -2));
        col.addView(Ui.tv(this, "Setup", 20, Ui.TXT, true));
        col.addView(Ui.tv(this, "Do all of these once so the alarm always rings.", 13, Ui.SUB, false), lp(-1, -2, 4));
        final String pkg = getPackageName();

        boolean notif = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        col.addView(item("1. Notifications", notif ? "Allowed" : "Not allowed yet", notif,
            notif ? null : "Allow", v -> {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
            }, null, null), lp(-1, -2, 12));

        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean fsi = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent();
        col.addView(item("2. Show alarm over lock screen", fsi ? "Allowed" : "Not allowed yet", fsi,
            fsi ? null : "Open setting", v -> {
                if (Build.VERSION.SDK_INT >= 34) {
                    open(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + pkg)));
                }
            }, null, null), lp(-1, -2, 10));

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean bat = pm.isIgnoringBatteryOptimizations(pkg);
        col.addView(item("3. Battery: Unrestricted", bat ? "Unrestricted" : "Not unrestricted yet", bat,
            "Allow", v -> open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg))),
            "App battery page", v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)))), lp(-1, -2, 10));

        boolean ovl = Settings.canDrawOverlays(this);
        col.addView(item("4. Display over other apps", ovl ? "Allowed" : "Recommended, not allowed yet", ovl,
            ovl ? null : "Open setting", v -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))), null, null), lp(-1, -2, 10));

        SharedPreferences sp = Data.sp(this);
        int mine = Deck.userPics(this).size();
        String ps = Deck.builtInCount(this) + " built-in pictures, " + mine + " from your folder, " + Lines.QUOTES.length + " text screens.\nLeft in the deck before it reshuffles: " + Deck.remaining(this);
        col.addView(item("5. Pictures", ps, true,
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
            }), lp(-1, -2, 10));

        col.addView(item("6. Test the alarm", "Rings in 10 seconds with the full screen. Lock the phone first to test properly.", true,
            "Test in 10 seconds", v -> {
                Sched.test(this);
                Toast.makeText(this, "Test alarm in 10 seconds", Toast.LENGTH_SHORT).show();
            }, null, null), lp(-1, -2, 10));

        col.addView(Ui.tv(this, "OnePlus tip: also open Settings > Battery > Battery optimization (or App battery management) > Wake Up > Don't optimize / Allow background activity, and allow Auto-launch if you see that option.", 12, Ui.SUB, false), lp(-1, -2, 14));
        return sv;
    }
}
