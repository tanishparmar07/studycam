package com.tanish.wakeup;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Cmd {
    private Cmd() {}

    static final class Plan {
        String text;
        Runnable apply;
    }

    private static Plan info(String t) {
        Plan p = new Plan();
        p.text = t;
        return p;
    }

    private static Plan act(String t, Runnable r) {
        Plan p = new Plan();
        p.text = t;
        p.apply = r;
        return p;
    }

    private static final String T = "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?";

    private static int mins(String h, String m, String ap) {
        int hh = Integer.parseInt(h);
        int mm = m == null ? 0 : Integer.parseInt(m);
        if (hh > 24 || mm > 59) return -1;
        if (ap != null) {
            boolean pm = ap.startsWith("p");
            if (pm && hh < 12) hh += 12;
            if (!pm && hh == 12) hh = 0;
        }
        if (hh == 24) hh = 0;
        return hh * 60 + mm;
    }

    private static String fmt(int total) {
        return Data.t12(total / 60 % 24, total % 60);
    }

    private static String cap(String s) {
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String nameOf(String s, String def) {
        Matcher m = Pattern.compile("(?:named|called|name)\\s+([a-z][a-z0-9 ]*?)(?=\\s+(?:every|daily|with|random|from|between|and|starting|at)\\b|$)").matcher(s);
        if (m.find()) return cap(m.group(1).trim());
        return def;
    }

    private static List<Data.Alarm> matching(Context c, String q) {
        List<Data.Alarm> all = Data.alarms(c);
        List<Data.Alarm> out = new ArrayList<>();
        String s = q.trim().toLowerCase(Locale.US);
        for (Data.Alarm a : all) if (a.label.toLowerCase(Locale.US).equals(s)) out.add(a);
        if (out.isEmpty()) {
            for (Data.Alarm a : all) if (a.label.toLowerCase(Locale.US).contains(s)) out.add(a);
        }
        return out;
    }

    static Plan parse(final Context c, String raw) {
        final String s = raw.toLowerCase(Locale.US).trim();
        Matcher m;
        if (s.isEmpty()) return info("Type a command.");
        if (s.equals("help") || s.equals("?")) {
            return info("Try:\n- make 15 alarms from 6:00 to 7:30 named Morning\n- turn on all / turn off all\n- turn off Morning 3\n- delete all / delete Morning 3\n- move everything 10 minutes earlier\n- set all sounds random\n- add alarm at 6:30 named Gym\n- change Morning 2 to 6:45\n- list");
        }
        if (s.equals("list") || s.startsWith("show alarms") || s.equals("alarms")) {
            List<Data.Alarm> l = Data.alarms(c);
            if (l.isEmpty()) return info("You have no alarms yet.");
            StringBuilder b = new StringBuilder(l.size() + " alarms:\n");
            for (Data.Alarm a : l) b.append(a.on ? "on  " : "off ").append(Data.t12(a.hour, a.min)).append("  ").append(a.label).append("\n");
            return info(b.toString().trim());
        }

        m = Pattern.compile("(?:make|create|add|set|generate)\\s+(\\d+)\\s+alarms?").matcher(s);
        if (m.find()) {
            final int n = Math.min(40, Math.max(1, Integer.parseInt(m.group(1))));
            Matcher w = Pattern.compile("(?:from|between)\\s+" + T + "\\s+(?:to|and|till|until)\\s+" + T).matcher(s);
            if (!w.find()) return info("Tell me the time window, like: make " + n + " alarms from 6:00 to 7:30");
            int st = mins(w.group(1), w.group(2), w.group(3));
            int en = mins(w.group(4), w.group(5), w.group(6));
            if (st < 0 || en < 0 || en <= st) return info("I couldn't read that time window. Example: from 6:00 to 7:30");
            if (w.group(3) == null && w.group(6) != null && st >= 12 * 60 && w.group(6).startsWith("a")) st -= 12 * 60;
            final String base = nameOf(s, "Morning");
            final boolean replace = s.contains("replace");
            final String snd = s.contains("random sound") ? "random" : "";
            int span = en - st;
            int gap = 2;
            if (n > 1 && (n - 1) * gap > span) gap = Math.max(1, span / (n - 1));
            int slack = Math.max(0, span - (n - 1) * gap);
            Random r = new Random();
            int[] pts = new int[n];
            for (int i = 0; i < n; i++) pts[i] = r.nextInt(slack + 1);
            java.util.Arrays.sort(pts);
            final int[] times = new int[n];
            StringBuilder tl = new StringBuilder();
            for (int i = 0; i < n; i++) {
                times[i] = st + pts[i] + i * gap;
                tl.append(fmt(times[i]));
                if (i < n - 1) tl.append(", ");
            }
            int existing = Data.alarms(c).size();
            String txt = "I'll " + (replace ? "replace all " + existing + " alarms with " : "add ") + n + " alarms named " + base + " 1 to " + base + " " + n
                + ", every day, between " + fmt(st) + " and " + fmt(en) + ".\n" + tl;
            if (!replace && existing > 0) txt += "\n(You already have " + existing + ". Add the word replace to swap them.)";
            return act(txt, new Runnable() {
                @Override
                public void run() {
                    if (replace) {
                        for (Data.Alarm a : Data.alarms(c)) Data.remove(c, a.id);
                    }
                    List<Data.Alarm> l = Data.alarms(c);
                    for (int i = 0; i < times.length; i++) {
                        Data.Alarm a = new Data.Alarm();
                        a.id = Data.newId(c);
                        a.hour = times[i] / 60 % 24;
                        a.min = times[i] % 60;
                        a.label = base + " " + (i + 1);
                        a.on = true;
                        a.days = 127;
                        a.sound = snd;
                        l.add(a);
                    }
                    Data.saveAlarms(c, l);
                    Sched.scheduleAll(c);
                }
            });
        }

        if (s.matches(".*\\b(turn on|switch on|enable)\\s+(all|everything|every alarm)\\b.*") || s.equals("all on")) {
            return act("Turn on all alarms.", new Runnable() {
                @Override
                public void run() {
                    setAll(c, true);
                }
            });
        }
        if (s.matches(".*\\b(turn off|switch off|disable)\\s+(all|everything|every alarm)\\b.*") || s.equals("all off")) {
            return act("Turn off all alarms.", new Runnable() {
                @Override
                public void run() {
                    setAll(c, false);
                }
            });
        }
        m = Pattern.compile("(turn|switch)\\s+(on|off)\\s+(.+)").matcher(s);
        if (m.find()) {
            final boolean on = m.group(2).equals("on");
            final List<Data.Alarm> hit = matching(c, m.group(3));
            if (hit.isEmpty()) return info("No alarm called \"" + m.group(3).trim() + "\".");
            return act("Turn " + (on ? "on " : "off ") + hit.size() + " alarm(s): " + names(hit), new Runnable() {
                @Override
                public void run() {
                    for (Data.Alarm a : hit) {
                        a.on = on;
                        Data.upsert(c, a);
                        Sched.schedule(c, a);
                    }
                }
            });
        }
        if (s.matches("(delete|remove)\\s+(all|everything)( alarms)?")) {
            final int n = Data.alarms(c).size();
            return act("Delete all " + n + " alarms.", new Runnable() {
                @Override
                public void run() {
                    for (Data.Alarm a : Data.alarms(c)) Data.remove(c, a.id);
                }
            });
        }
        m = Pattern.compile("(delete|remove)\\s+(.+)").matcher(s);
        if (m.find()) {
            final List<Data.Alarm> hit = matching(c, m.group(2));
            if (hit.isEmpty()) return info("No alarm called \"" + m.group(2).trim() + "\".");
            return act("Delete " + hit.size() + " alarm(s): " + names(hit), new Runnable() {
                @Override
                public void run() {
                    for (Data.Alarm a : hit) Data.remove(c, a.id);
                }
            });
        }
        m = Pattern.compile("(?:move|shift|push)\\s+(?:all\\s+|everything\\s+|all alarms\\s+)?(?:by\\s+)?(\\d+)\\s*(?:min|mins|minute|minutes)\\s+(earlier|later|forward|back|before|after|ahead)").matcher(s);
        if (m.find()) {
            int v = Integer.parseInt(m.group(1));
            String d = m.group(2);
            final int delta = (d.equals("earlier") || d.equals("back") || d.equals("before")) ? -v : v;
            return act("Move all alarms " + v + " minutes " + (delta < 0 ? "earlier." : "later."), new Runnable() {
                @Override
                public void run() {
                    List<Data.Alarm> l = Data.alarms(c);
                    for (Data.Alarm a : l) {
                        int t = ((a.hour * 60 + a.min + delta) % 1440 + 1440) % 1440;
                        a.hour = t / 60;
                        a.min = t % 60;
                    }
                    Data.saveAlarms(c, l);
                    Sched.scheduleAll(c);
                }
            });
        }
        m = Pattern.compile("(?:set|make)?\\s*(?:all\\s+)?sounds?\\s+(?:to\\s+)?(random|default)").matcher(s);
        if (m.find()) {
            final String snd = m.group(1).equals("random") ? "random" : "";
            return act("Set the sound of all alarms to " + m.group(1) + ".", new Runnable() {
                @Override
                public void run() {
                    List<Data.Alarm> l = Data.alarms(c);
                    for (Data.Alarm a : l) a.sound = snd;
                    Data.saveAlarms(c, l);
                }
            });
        }
        m = Pattern.compile("(?:add|set|create)\\s+(?:an?\\s+)?alarm\\s+(?:at|for)\\s+" + T).matcher(s);
        if (m.find()) {
            final int t = mins(m.group(1), m.group(2), m.group(3));
            if (t < 0) return info("I couldn't read that time.");
            final String name = nameOf(s, "Alarm");
            return act("Add one alarm at " + fmt(t) + " named " + name + ", every day.", new Runnable() {
                @Override
                public void run() {
                    Data.Alarm a = new Data.Alarm();
                    a.id = Data.newId(c);
                    a.hour = t / 60;
                    a.min = t % 60;
                    a.label = name;
                    Data.upsert(c, a);
                    Sched.schedule(c, a);
                }
            });
        }
        m = Pattern.compile("(?:change|set|move)\\s+(.+?)\\s+to\\s+" + T).matcher(s);
        if (m.find()) {
            final int t = mins(m.group(2), m.group(3), m.group(4));
            final List<Data.Alarm> hit = matching(c, m.group(1));
            if (t < 0) return info("I couldn't read that time.");
            if (hit.isEmpty()) return info("No alarm called \"" + m.group(1).trim() + "\".");
            return act("Change " + names(hit) + " to " + fmt(t) + ".", new Runnable() {
                @Override
                public void run() {
                    for (Data.Alarm a : hit) {
                        a.hour = t / 60;
                        a.min = t % 60;
                        Data.upsert(c, a);
                        Sched.schedule(c, a);
                    }
                }
            });
        }
        return info("I didn't understand that. Type help to see what I can do.");
    }

    private static String names(List<Data.Alarm> l) {
        List<String> n = new ArrayList<>();
        for (Data.Alarm a : l) n.add(a.label);
        Collections.sort(n);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.size() && i < 6; i++) {
            if (i > 0) b.append(", ");
            b.append(n.get(i));
        }
        if (n.size() > 6) b.append(" and " + (n.size() - 6) + " more");
        return b.toString();
    }

    private static void setAll(Context c, boolean on) {
        List<Data.Alarm> l = Data.alarms(c);
        for (Data.Alarm a : l) a.on = on;
        Data.saveAlarms(c, l);
        Sched.scheduleAll(c);
    }
}
