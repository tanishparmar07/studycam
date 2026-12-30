package com.tanish.studycam2;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private SharedPreferences sp;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Util.sp(this);
        getWindow().setStatusBarColor(Util.BG);
        getWindow().setNavigationBarColor(Util.BG);
        if (getIntent().getBooleanExtra("reset", false)) {
            CamService.cmd(this, "x");
            Intent d = new Intent(this, CamService.class).setAction("disarm");
            try {
                startService(d);
            } catch (Exception ignored) {
            }
            sp.edit().remove("role").remove("secret").putBoolean("armed", false).apply();
        }
        String role = sp.getString("role", "");
        if (role.equals("cam")) {
            go(CamActivity.class);
        } else if (role.equals("view") && !sp.getString("secret", "").isEmpty()) {
            go(ViewerActivity.class);
        } else {
            pickRole();
        }
    }

    private void go(Class<?> c) {
        startActivity(new Intent(this, c));
        finish();
    }

    private LinearLayout page() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Util.BG);
        int p = Util.dp(this, 28);
        l.setPadding(p, p, p, p);
        return l;
    }

    private LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = Util.dp(this, top);
        return l;
    }

    private void pickRole() {
        LinearLayout l = page();
        TextView t = Util.tv(this, "Study Cam", 30, Util.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView s = Util.tv(this, "Which phone is this?", 16, Util.SUB, false);
        s.setGravity(Gravity.CENTER);
        l.addView(s, lp(8));
        TextView cam = Util.btn(this, "This is MY phone (camera)", Util.BLUE);
        cam.setTextSize(17);
        cam.setOnClickListener(v -> {
            if (sp.getString("secret", "").isEmpty()) sp.edit().putString("secret", Util.newSecret()).apply();
            sp.edit().putString("role", "cam").apply();
            go(CamActivity.class);
        });
        l.addView(cam, lp(36));
        TextView mom = Util.btn(this, "This is MOM's phone (viewer)", 0xFF1C2130);
        mom.setTextSize(17);
        mom.setOnClickListener(v -> pairScreen());
        l.addView(mom, lp(14));
        setContentView(l);
    }

    private void pairScreen() {
        LinearLayout l = page();
        TextView t = Util.tv(this, "Pair with the camera", 24, Util.TXT, true);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView s = Util.tv(this, "On the camera phone, open Study Cam and copy or share the pairing code. Paste it here. You only do this once.", 14, Util.SUB, false);
        s.setGravity(Gravity.CENTER);
        l.addView(s, lp(10));
        final EditText et = new EditText(this);
        et.setHint("xxxx-xxxx-xxxx-xxxx");
        et.setHintTextColor(Util.SUB);
        et.setTextColor(Util.TXT);
        et.setTextSize(18);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setBackground(Util.rr(Util.CARD, Util.dp(this, 12)));
        et.setPadding(Util.dp(this, 16), Util.dp(this, 14), Util.dp(this, 16), Util.dp(this, 14));
        l.addView(et, lp(24));
        TextView paste = Util.btn(this, "Paste from clipboard", 0xFF1C2130);
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence c = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (c != null) et.setText(c);
            }
        });
        l.addView(paste, lp(10));
        TextView ok = Util.btn(this, "Pair", Util.BLUE);
        ok.setOnClickListener(v -> {
            String code = extract(et.getText().toString());
            if (code == null) {
                Toast.makeText(this, "That is not a valid code. It has 16 letters and numbers.", Toast.LENGTH_LONG).show();
                return;
            }
            sp.edit().putString("secret", code).putString("role", "view").apply();
            go(ViewerActivity.class);
        });
        l.addView(ok, lp(14));
        TextView back = Util.tv(this, "Back", 14, Util.SUB, false);
        back.setGravity(Gravity.CENTER);
        back.setPadding(0, Util.dp(this, 18), 0, 0);
        back.setOnClickListener(v -> pickRole());
        l.addView(back);
        setContentView(l);
    }

    static String extract(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("([a-zA-Z0-9]{4})-([a-zA-Z0-9]{4})-([a-zA-Z0-9]{4})-([a-zA-Z0-9]{4})").matcher(text);
        if (m.find()) return Util.normCode(m.group());
        return Util.normCode(text);
    }
}
