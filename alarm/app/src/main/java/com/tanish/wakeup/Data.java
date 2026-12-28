package com.tanish.wakeup;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class Data {
    private Data() {}

    static final class Alarm {
        int id;
        int hour = 6;
        int min = 0;
        String label = "Alarm";
        boolean on = true;
        int days = 127;
        String sound = "";

        Alarm copy() {
            Alarm a = new Alarm();
            a.id = id;
            a.hour = hour;
            a.min = min;
            a.label = label;
            a.on = on;
            a.days = days;
            a.sound = sound;
            return a;
        }
    }

    static final class Ev {
        char k;
        long t;
        int n;
    }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("wu", Context.MODE_PRIVATE);
    }

    static synchronized List<Alarm> alarms(Context c) {
        List<Alarm> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("alarms", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Alarm a = new Alarm();
                a.id = o.getInt("id");
                a.hour = o.getInt("h");
                a.min = o.getInt("m");
                a.label = o.optString("l", "Alarm");
                a.on = o.optBoolean("on", true);
                a.days = o.optInt("d", 127);
                a.sound = o.optString("s", "");
                out.add(a);
            }
        } catch (Exception e) {
            // ignore, return what we have
        }
        Collections.sort(out, new Comparator<Alarm>() {
            @Override
            public int compare(Alarm x, Alarm y) {
                int a = x.hour * 60 + x.min;
                int b = y.hour * 60 + y.min;
                if (a != b) return a < b ? -1 : 1;
                return x.id - y.id;
            }
        });
        return out;
    }

    static synchronized void saveAlarms(Context c, List<Alarm> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Alarm a : list) {
                JSONObject o = new JSONObject();
                o.put("id", a.id);
                o.put("h", a.hour);
                o.put("m", a.min);
                o.put("l", a.label);
                o.put("on", a.on);
                o.put("d", a.days);
                o.put("s", a.sound);
                arr.put(o);
            }
        } catch (Exception e) {
            return;
        }
        sp(c).edit().putString("alarms", arr.toString()).apply();
    }

    static Alarm find(Context c, int id) {
        for (Alarm a : alarms(c)) if (a.id == id) return a;
        return null;
    }

    static synchronized int newId(Context c) {
        SharedPreferences s = sp(c);
        int id = s.getInt("next_id", 1);
        s.edit().putInt("next_id", id + 1).apply();
        return id;
    }

    static void upsert(Context c, Alarm a) {
        List<Alarm> l = alarms(c);
        boolean found = false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == a.id) {
                l.set(i, a);
                found = true;
            }
        }
        if (!found) l.add(a);
        saveAlarms(c, l);
    }

    static void remove(Context c, int id) {
        List<Alarm> l = alarms(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        saveAlarms(c, l);
        Sched.cancel(c, id);
    }

    static String t12(int h, int m) {
        int hh = h % 12;
        if (hh == 0) hh = 12;
        return hh + ":" + (m < 10 ? "0" : "") + m + (h < 12 ? " AM" : " PM");
    }

    static String clock(long ms) {
        return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(ms));
    }

    static String dayClock(long ms) {
        return new SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(new Date(ms));
    }

    static String dayName(long ms) {
        return new SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(new Date(ms));
    }

    static String dur(long ms) {
        long m = Math.max(0, ms / 60000);
        long h = m / 60;
        return h > 0 ? (h + "h " + (m % 60) + "m") : (m + "m");
    }

    static synchronized void addEvent(Context c, char k, int n) {
        List<Ev> l = events(c);
        Ev e = new Ev();
        e.k = k;
        e.t = System.currentTimeMillis();
        e.n = n;
        l.add(e);
        while (l.size() > 400) l.remove(0);
        JSONArray arr = new JSONArray();
        try {
            for (Ev x : l) {
                JSONObject o = new JSONObject();
                o.put("k", String.valueOf(x.k));
                o.put("t", x.t);
                o.put("n", x.n);
                arr.put(o);
            }
        } catch (Exception ex) {
            return;
        }
        sp(c).edit().putString("events", arr.toString()).apply();
    }

    static List<Ev> events(Context c) {
        List<Ev> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("events", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Ev e = new Ev();
                e.k = o.getString("k").charAt(0);
                e.t = o.getLong("t");
                e.n = o.optInt("n", 0);
                out.add(e);
            }
        } catch (Exception ex) {
            // ignore
        }
        return out;
    }
}
