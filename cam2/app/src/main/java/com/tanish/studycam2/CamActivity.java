package com.tanish.studycam2;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class CamActivity extends Activity {
    private SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView status, startBtn, breakA, breakB, modeBtn, saverBtn, locBtn, replyBtn, logTv;
    private View dim;
    private long lastTouch = System.currentTimeMillis();
    private boolean dimmed = false;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            update();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Util.sp(this);
        getWindow().setStatusBarColor(Util.BG);
        getWindow().setNavigationBarColor(Util.BG);
        build();
        if (sp.getBoolean("armed", false) && !CamService.armed) startFlow();
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        lastTouch = System.currentTimeMillis();
        return super.dispatchTouchEvent(e);
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = Util.dp(this, top);
        return l;
    }

    private LinearLayout row(TextView... v) {
        LinearLayout r = new LinearLayout(this);
        for (int i = 0; i < v.length; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) l.leftMargin = Util.dp(this, 8);
            r.addView(v[i], l);
        }
        return r;
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Util.BG);
        ScrollView sv = new ScrollView(this);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(this, 18);
        c.setPadding(p, p + Util.dp(this, 10), p, p + Util.dp(this, 20));
        sv.addView(c);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        c.addView(Util.tv(this, "Study Cam", 26, Util.TXT, true));
        c.addView(Util.tv(this, "Camera phone", 13, Util.SUB, false));

        status = Util.tv(this, "", 15, Util.TXT, false);
        status.setLineSpacing(0f, 1.25f);
        status.setBackground(Util.rr(Util.CARD, Util.dp(this, 14)));
        status.setPadding(p, p, p, p);
        c.addView(status, lp(16));

        startBtn = Util.btn(this, "Start", Util.BLUE);
        startBtn.setTextSize(18);
        startBtn.setOnClickListener(v -> {
            if (CamService.armed) stopAll();
            else startFlow();
        });
        c.addView(startBtn, lp(14));

        breakA = Util.btn(this, "Break 10m", 0xFF1C2130);
        breakB = Util.btn(this, "Break 20m", 0xFF1C2130);
        breakA.setOnClickListener(v -> {
            CamService.cmd(this, CamService.breakUntil > System.currentTimeMillis() ? "breakend" : "break10");
        });
        breakB.setOnClickListener(v -> CamService.cmd(this, "break20"));
        c.addView(row(breakA, breakB), lp(10));

        modeBtn = Util.btn(this, "Camera: Auto", 0xFF1C2130);
        modeBtn.setOnClickListener(v -> CamService.cmd(this, "mode"));
        TextView lens = Util.btn(this, "Next lens", 0xFF1C2130);
        lens.setOnClickListener(v -> CamService.cmd(this, "lens"));
        TextView recal = Util.btn(this, "Recalibrate", 0xFF1C2130);
        recal.setOnClickListener(v -> {
            CamService.cmd(this, "recal");
            Toast.makeText(this, "Spot saved. Leave the phone on the stand.", Toast.LENGTH_SHORT).show();
        });
        c.addView(row(modeBtn, lens, recal), lp(10));

        saverBtn = Util.btn(this, "", 0xFF1C2130);
        saverBtn.setOnClickListener(v -> {
            sp.edit().putBoolean("saver", !sp.getBoolean("saver", true)).apply();
            update();
        });
        locBtn = Util.btn(this, "", 0xFF1C2130);
        locBtn.setOnClickListener(v -> toggleLocation());
        c.addView(row(saverBtn, locBtn), lp(10));

        replyBtn = Util.btn(this, "Hold to reply to mom", 0xFF1C2130);
        replyBtn.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                CamService.cmd(this, "reply_on");
                replyBtn.setBackground(Util.rr(Util.GREEN, Util.dp(this, 12)));
                replyBtn.setText("Speaking... release to stop");
                return true;
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                CamService.cmd(this, "reply_off");
                replyBtn.setBackground(Util.rr(0xFF1C2130, Util.dp(this, 12)));
                replyBtn.setText("Hold to reply to mom");
                return true;
            }
            return true;
        });
        c.addView(replyBtn, lp(10));

        TextView off = Util.btn(this, "Screen off (black)", 0xFF1C2130);
        off.setOnClickListener(v -> dim(true));
        c.addView(off, lp(10));

        // pairing code
        String code = sp.getString("secret", "");
        TextView ct = Util.tv(this, "Pairing code for mom's phone", 13, Util.SUB, false);
        c.addView(ct, lp(26));
        TextView cv = Util.tv(this, code.length() == 16 ? Util.pretty(code) : "-", 22, Util.TXT, true);
        cv.setLetterSpacing(0.06f);
        cv.setBackground(Util.rr(Util.CARD, Util.dp(this, 12)));
        cv.setPadding(p, p, p, p);
        cv.setGravity(Gravity.CENTER);
        c.addView(cv, lp(6));
        final String pretty = code.length() == 16 ? Util.pretty(code) : "";
        TextView copy = Util.btn(this, "Copy code", 0xFF1C2130);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("code", pretty));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        });
        TextView share = Util.btn(this, "Share code", Util.BLUE);
        share.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, "Study Cam code: " + pretty + "\nOpen Study Cam on your phone, choose \"This is MOM's phone\", and paste this code.");
            startActivity(Intent.createChooser(i, "Send code"));
        });
        c.addView(row(copy, share), lp(8));

        TextView bat = Util.btn(this, "Allow unrestricted battery (important)", 0xFF1C2130);
        bat.setOnClickListener(v -> askBattery());
        c.addView(bat, lp(22));
        c.addView(Util.tv(this, "On OnePlus also open Settings > Battery > App battery management > Study Cam and choose Allow background activity. Without this the phone may stop the app when the screen is off.", 12, Util.SUB, false), lp(8));

        c.addView(Util.tv(this, "What is happening", 13, Util.SUB, false), lp(22));
        logTv = Util.tv(this, "", 12, 0xFF9FB3FF, false);
        logTv.setBackground(Util.rr(Util.CARD, Util.dp(this, 12)));
        logTv.setPadding(p, p, p, p);
        c.addView(logTv, lp(6));

        TextView role = Util.tv(this, "Change phone role / reset pairing", 13, Util.SUB, false);
        role.setPadding(0, Util.dp(this, 22), 0, 0);
        role.setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class).putExtra("reset", true));
            finish();
        });
        c.addView(role);

        dim = new View(this);
        dim.setBackgroundColor(0xFF000000);
        dim.setVisibility(View.GONE);
        dim.setOnClickListener(v -> dim(false));
        root.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    private void dim(boolean on) {
        dimmed = on;
        dim.setVisibility(on ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams l = getWindow().getAttributes();
        l.screenBrightness = on ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(l);
        lastTouch = System.currentTimeMillis();
    }

    private void update() {
        boolean armed = CamService.armed;
        if (armed) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean saver = sp.getBoolean("saver", true);
        long now = System.currentTimeMillis();
        boolean onBreak = CamService.breakUntil > now;
        StringBuilder s = new StringBuilder();
        if (!armed) s.append("Not started. Tap Start.");
        else if (onBreak) s.append("On a break until ").append(Util.clock(CamService.breakUntil));
        else if (CamService.picked) s.append("Phone picked up");
        else s.append("Studying");
        s.append("\nMom: ").append(!armed ? "-" : CamService.connected ? "watching live" : CamService.viewing ? "connecting..." : "not watching (camera is off)");
        s.append("\nLink to mom: ").append(!armed ? "-" : CamService.link ? "online" : "offline, retrying");
        s.append("\nStudied today: ").append(Util.dur(CamService.studied)).append("   Pick-ups: ").append(CamService.pickups);
        if (CamService.momTalking) s.append("\nMom is speaking");
        status.setText(s.toString());
        startBtn.setText(armed ? "Stop" : "Start");
        startBtn.setBackground(Util.rr(armed ? Util.RED : Util.BLUE, Util.dp(this, 12)));
        breakA.setText(onBreak ? "End break" : "Break 10m");
        String m = sp.getString("mode", "auto");
        modeBtn.setText("Camera: " + (m.equals("auto") ? "Auto" : m.equals("rear") ? "Back" : "Front"));
        saverBtn.setText("Saver: " + (saver ? "ON" : "OFF"));
        locBtn.setText("Location: " + (sp.getBoolean("shareLoc", false) ? "ON" : "OFF"));
        logTv.setText(CamService.logText());
        if (armed && saver && !dimmed && now - lastTouch > 25000) dim(true);
    }

    // ------------------------------------------------------------ actions

    private boolean has(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private void startFlow() {
        List<String> need = new ArrayList<>();
        if (!has(Manifest.permission.CAMERA)) need.add(Manifest.permission.CAMERA);
        if (!has(Manifest.permission.RECORD_AUDIO)) need.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 5);
            return;
        }
        CamService.cmd(this, "arm");
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName()) && !sp.getBoolean("askedBat", false)) {
            sp.edit().putBoolean("askedBat", true).apply();
            askBattery();
        }
    }

    private void stopAll() {
        sp.edit().putBoolean("armed", false).apply();
        startService(new Intent(this, CamService.class).setAction("disarm"));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 5) {
            if (has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO)) startFlow();
            else Toast.makeText(this, "Camera and microphone permission are needed.", Toast.LENGTH_LONG).show();
        } else if (code == 6) {
            if (has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                sp.edit().putBoolean("shareLoc", true).apply();
                restartService();
            } else {
                Toast.makeText(this, "Location permission was not given.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void toggleLocation() {
        if (sp.getBoolean("shareLoc", false)) {
            sp.edit().putBoolean("shareLoc", false).apply();
            CamService.cmd(this, "prefs");
            return;
        }
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION) && !has(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 6);
            return;
        }
        sp.edit().putBoolean("shareLoc", true).apply();
        restartService();
    }

    /** The service must restart once so Android lets it read the location in the background. */
    private void restartService() {
        if (!CamService.armed) {
            CamService.cmd(this, "prefs");
            return;
        }
        startService(new Intent(this, CamService.class).setAction("disarm"));
        h.postDelayed(() -> CamService.cmd(this, "arm"), 1200);
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }
}
