package com.tanish.wakeup;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Cmd {
    private Cmd() {}

    static final class Plan {
        String text;
        Runnable apply;
    }

    interface Mod {
        void on(Data.Alarm a, int index);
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
    private static final String DAY = "(?:mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)";
    private static final String DAYS = "(every\\s?day|daily|weekdays?|weekends?|(?:" + DAY + "\\b[\\s,]*(?:and\\s+)?)+)";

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
        s = s.trim();
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String clean(String s) {
        s = s.trim();
        if (s.length() >= 2 && (s.startsWith("\"") || s.startsWith("'")) && (s.endsWith("\"") || s.endsWith("'"))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static String nameOf(String s, String def) {
        Matcher m = Pattern.compile("(?:named|called|name)\\s+([a-z][a-z0-9 ]*?)(?=\\s+(?:every|daily|weekdays?|weekends?|with|random|from|between|and|starting|at)\\b|$)").matcher(s);
        if (m.find()) return cap(m.group(1));
        return def;
    }

    /** Days bit mask found in the text, or -1 when none are mentioned. */
    private static int daysIn(String s) {
        Matcher m = Pattern.compile("\\b" + DAYS).matcher(s);
        if (!m.find()) return -1;
        String g = m.group(1);
        if (g.startsWith("every") || g.startsWith("daily")) return 127;
        if (g.startsWith("weekday")) return 31;
        if (g.startsWith("weekend")) return 96;
        String[] idx = {"mon", "tue", "wed", "thu", "fri", "sat", "sun"};
        int mask = 0;
        Matcher d = Pattern.compile(DAY).matcher(g);
        while (d.find()) {
            String t = d.group().substring(0, 3);
            for (int i = 0; i < 7; i++) if (idx[i].equals(t)) mask |= 1 << i;
        }
        return mask == 0 ? -1 : mask;
    }

    private static String daysName(int d) {
        if (d == 127) return "every day";
        if (d == 31) return "weekdays";
        if (d == 96) return "weekends";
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

    private static int trailingNumber(String label) {
        Matcher m = Pattern.compile("(\\d+)\\s*$").matcher(label);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static List<Data.Alarm> matching(Context c, String q) {
        List<Data.Alarm> all = Data.alarms(c);
        List<Data.Alarm> out = new ArrayList<>();
        String s = q.trim().toLowerCase(Locale.US);
        if (s.isEmpty()) return out;
        for (Data.Alarm a : all) if (a.label.toLowerCase(Locale.US).equals(s)) out.add(a);
        if (out.isEmpty()) {
            for (Data.Alarm a : all) if (a.label.toLowerCase(Locale.US).contains(s)) out.add(a);
        }
        return out;
    }

    /** Works out which alarms a phrase points at. */
    private static List<Data.Alarm> sel(Context c, String q) {
        String s = q.toLowerCase(Locale.US).replaceAll("\\b(the|my|please|of|for)\\b", " ").replaceAll("\\s+", " ").trim();
        List<Data.Alarm> all = Data.alarms(c);
        if (s.matches("(all|everything|every|everyone|all alarms|every alarm|all of them|them|alarms|all the alarms)")) return all;
        List<Data.Alarm> out = new ArrayList<>();
        Matcher m = Pattern.compile("^(?:alarms?\\s+)?(after|later than|before|earlier than)\\s+" + T + "$").matcher(s);
        if (m.find()) {
            int t = mins(m.group(2), m.group(3), m.group(4));
            if (t < 0) return out;
            boolean after = m.group(1).startsWith("after") || m.group(1).startsWith("later");
            for (Data.Alarm a : all) {
                int x = a.hour * 60 + a.min;
                if (after ? x > t : x < t) out.add(a);
            }
            return out;
        }
        m = Pattern.compile("^(?:alarms?\\s+)?between\\s+" + T + "\\s+(?:and|to)\\s+" + T + "$").matcher(s);
        if (m.find()) {
            int t1 = mins(m.group(1), m.group(2), m.group(3));
            int t2 = mins(m.group(4), m.group(5), m.group(6));
            if (t1 < 0 || t2 < 0) return out;
            for (Data.Alarm a : all) {
                int x = a.hour * 60 + a.min;
                if (x >= t1 && x <= t2) out.add(a);
            }
            return out;
        }
        Set<Integer> seen = new HashSet<>();
        for (String part : s.split(",|\\band\\b")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            List<Data.Alarm> hit = new ArrayList<>();
            Matcher r = Pattern.compile("^(.*?)\\s*(\\d+)\\s*(?:-|to|through|till)\\s*(\\d+)$").matcher(p);
            if (r.find()) {
                String base = r.group(1).replaceAll("\\balarms?\\b", "").trim();
                int lo = Integer.parseInt(r.group(2));
                int hi = Integer.parseInt(r.group(3));
                for (Data.Alarm a : all) {
                    int n = trailingNumber(a.label);
                    if (n < lo || n > hi) continue;
                    String l = a.label.toLowerCase(Locale.US);
                    if (base.isEmpty() || l.startsWith(base)) hit.add(a);
                }
            }
            if (hit.isEmpty()) hit = matching(c, p);
            if (hit.isEmpty()) {
                String p2 = p.replaceAll("\\balarms?\\b", "").trim();
                if (!p2.equals(p)) hit = matching(c, p2);
            }
            for (Data.Alarm a : hit) if (seen.add(a.id)) out.add(a);
        }
        return out;
    }

    private static boolean isAll(Context c, List<Data.Alarm> hit) {
        return hit.size() == Data.alarms(c).size() && hit.size() > 1;
    }

    private static String names(List<Data.Alarm> l) {
        List<String> n = new ArrayList<>();
        for (Data.Alarm a : l) n.add(a.label);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.size() && i < 6; i++) {
            if (i > 0) b.append(", ");
            b.append(n.get(i));
        }
        if (n.size() > 6) b.append(" and " + (n.size() - 6) + " more");
        return b.toString();
    }

    private static String who(Context c, List<Data.Alarm> hit) {
        if (isAll(c, hit)) return "all " + hit.size() + " alarms";
        if (hit.size() == 1) return hit.get(0).label;
        return hit.size() + " alarms (" + names(hit) + ")";
    }

    private static Set<Integer> ids(List<Data.Alarm> hit) {
        Set<Integer> s = new HashSet<>();
        for (Data.Alarm a : hit) s.add(a.id);
        return s;
    }

    /** Applies a change to the chosen alarms, saves and reschedules. */
    private static void edit(Context c, Set<Integer> ids, Mod mod) {
        List<Data.Alarm> l = Data.alarms(c);
        int k = 0;
        for (Data.Alarm a : l) {
            if (ids.contains(a.id)) {
                mod.on(a, k);
                k++;
            }
        }
        Data.saveAlarms(c, l);
        Sched.scheduleAll(c);
    }

    private static Plan noAlarm(String q) {
        return info("I couldn't find an alarm matching \"" + q.trim() + "\". Type list to see your alarms.");
    }

    /** Result of reading a sound request: value stored on the alarm, plus how to say it. */
    private static String[] sound(Context c, String v) {
        String s = clean(v.toLowerCase(Locale.US)).replaceAll("\\b(sound|ringtone|tone|song|music|the|a)\\b", " ").replaceAll("\\s+", " ").trim();
        if (s.isEmpty() || s.contains("random") || s.contains("shuffle") || s.contains("surprise")) return new String[]{"random", "a random sound each time"};
        if (s.contains("default") || s.contains("normal") || s.contains("original") || s.contains("standard")) return new String[]{"", "the phone's default alarm sound"};
        if (s.contains("different") || s.contains("each") || s.contains("unique") || s.contains("variety") || s.contains("every")) return new String[]{"@distinct", "a different sound for each"};
        List<String[]> all = Snd.all(c);
        for (String[] t : all) if (t[0].toLowerCase(Locale.US).equals(s)) return new String[]{t[1], t[0]};
        for (String[] t : all) if (t[0].toLowerCase(Locale.US).contains(s)) return new String[]{t[1], t[0]};
        return null;
    }

    private static Plan soundPlan(final Context c, String target, String value) {
        final List<Data.Alarm> hit = sel(c, target);
        if (hit.isEmpty()) return noAlarm(target);
        final String[] sv = sound(c, value);
        if (sv == null) return info("I couldn't find a sound called \"" + clean(value) + "\" on your phone. Type list sounds to see them, or use random or default.");
        final List<String[]> pool = new ArrayList<>(Snd.all(c));
        Collections.shuffle(pool);
        if (sv[0].equals("@distinct") && pool.isEmpty()) return info("I couldn't read the sounds on your phone.");
        return act("Set the sound of " + who(c, hit) + " to " + sv[1] + ".", new Runnable() {
            @Override
            public void run() {
                edit(c, ids(hit), new Mod() {
                    @Override
                    public void on(Data.Alarm a, int i) {
                        a.sound = sv[0].equals("@distinct") ? pool.get(i % pool.size())[1] : sv[0];
                    }
                });
            }
        });
    }

    private static Plan renamePlan(final Context c, String target, String newName) {
        final List<Data.Alarm> hit = sel(c, target);
        if (hit.isEmpty()) return noAlarm(target);
        final String nm = cap(clean(newName));
        if (nm.isEmpty()) return info("What should the new name be?");
        final boolean many = hit.size() > 1;
        String txt = many
            ? "Rename " + who(c, hit) + " to " + nm + " 1, " + nm + " 2 and so on, in time order."
            : "Rename " + hit.get(0).label + " to " + nm + ".";
        return act(txt, new Runnable() {
            @Override
            public void run() {
                edit(c, ids(hit), new Mod() {
                    @Override
                    public void on(Data.Alarm a, int i) {
                        a.label = many ? nm + " " + (i + 1) : nm;
                    }
                });
            }
        });
    }

    private static Plan onOff(final Context c, String target, final boolean on) {
        final List<Data.Alarm> hit = sel(c, target);
        if (hit.isEmpty()) return noAlarm(target);
        return act("Turn " + (on ? "on " : "off ") + who(c, hit) + ".", new Runnable() {
            @Override
            public void run() {
                edit(c, ids(hit), new Mod() {
                    @Override
                    public void on(Data.Alarm a, int i) {
                        a.on = on;
                    }
                });
            }
        });
    }

    private static String sleepSummary(Context c) {
        List<Data.Ev> ev = Data.events(c);
        if (ev.isEmpty()) return "No sleep logged yet. Use Sleeping now at night and I woke up in the morning.";
        long sumSleep = 0;
        int pairs = 0;
        long lastSleep = -1;
        long lastWake = -1;
        for (Data.Ev e : ev) {
            if (e.k == 's') {
                lastSleep = e.t;
            } else if (e.k == 'w') {
                lastWake = e.t;
                if (lastSleep > 0 && e.t > lastSleep && e.t - lastSleep < 20L * 3600000L) {
                    sumSleep += e.t - lastSleep;
                    pairs++;
                    lastSleep = -1;
                }
            }
        }
        StringBuilder b = new StringBuilder();
        if (lastWake > 0) b.append("Last wake: ").append(Data.dayClock(lastWake)).append("\n");
        if (pairs > 0) b.append("Average sleep: ").append(Data.dur(sumSleep / pairs)).append(" over ").append(pairs).append(" night(s)\n");
        b.append("Open the Insights tab for charts.");
        return b.toString();
    }

    static Plan parse(final Context c, String raw) {
        final String r0 = raw.trim();
        final String s = r0.toLowerCase(Locale.US).replaceAll("\\s+", " ");
        Matcher m;
        if (s.isEmpty()) return info("Type a command.");
        if (s.equals("help") || s.equals("?")) {
            return info("I can do everything in the app. Try:\n"
                + "- make 15 alarms from 6:00 to 7:30 named Morning\n"
                + "- add alarm at 6:30 named Gym weekdays\n"
                + "- rename Morning 3 to Gym\n"
                + "- rename all to Wake (gives Wake 1, Wake 2...)\n"
                + "- change Morning 2 to 6:45\n"
                + "- move Morning 4 by 10 minutes later\n"
                + "- move everything 15 minutes earlier\n"
                + "- set Morning 1 sound to random\n"
                + "- set all sounds to Argon (any phone sound name)\n"
                + "- set all sounds to different\n"
                + "- list sounds\n"
                + "- set Morning 1 to weekdays / mon wed fri\n"
                + "- turn off Morning 3 to 6\n"
                + "- turn off alarms after 7:00\n"
                + "- turn on all\n"
                + "- delete Morning 3 / delete all\n"
                + "- sleeping now / I woke up\n"
                + "- next alarm / sleep stats / test alarm / list");
        }
        if (s.equals("list") || s.equals("alarms") || s.startsWith("show alarms") || s.startsWith("list alarms") || s.startsWith("show my alarms")) {
            List<Data.Alarm> l = Data.alarms(c);
            if (l.isEmpty()) return info("You have no alarms yet.");
            StringBuilder b = new StringBuilder(l.size() + " alarms:\n");
            for (Data.Alarm a : l) {
                b.append(a.on ? "on  " : "off ").append(Data.t12(a.hour, a.min)).append("  ").append(a.label)
                    .append("  (").append(daysName(a.days)).append(", ").append(Snd.title(c, a.sound)).append(")\n");
            }
            return info(b.toString().trim());
        }
        if (s.matches("(list|show|what|which)( all| the| my)* (sounds|ringtones|tones)( are there| do i have)?")) {
            List<String[]> all = Snd.all(c);
            if (all.isEmpty()) return info("I couldn't read the sounds on your phone.");
            StringBuilder b = new StringBuilder(all.size() + " sounds on your phone (use any name):\n");
            for (int i = 0; i < all.size() && i < 60; i++) b.append(all.get(i)[0]).append("\n");
            b.append("Default alarm sound: ").append(Snd.defaultTitle(c));
            return info(b.toString().trim());
        }
        if (s.matches(".*\\b(next alarm|when.*(alarm|ring)|what'?s next)\\b.*")) {
            long best = -1;
            String lab = "";
            long now = System.currentTimeMillis();
            for (Data.Alarm a : Data.alarms(c)) {
                if (!a.on) continue;
                long t = Sched.nextTrigger(a, now);
                if (t > 0 && (best < 0 || t < best)) {
                    best = t;
                    lab = a.label;
                }
            }
            if (best < 0) return info("No alarm is on right now.");
            return info("Next alarm: " + lab + " at " + Data.dayClock(best) + ".");
        }
        if (s.matches(".*\\b(sleep stats|sleep report|how did i sleep|insights|my sleep|sleep summary|stats)\\b.*")) {
            return info(sleepSummary(c));
        }
        if (s.matches("(test|test alarm|test the alarm|ring a test alarm|try the alarm)")) {
            return act("Ring a test alarm in 10 seconds.", new Runnable() {
                @Override
                public void run() {
                    Sched.test(c);
                }
            });
        }
        if (s.matches(".*\\b(sleeping now|going to sleep|going to bed|good night|goodnight|i'?m sleeping|time to sleep)\\b.*")) {
            return act("Turn on all alarms and log that you are going to sleep.", new Runnable() {
                @Override
                public void run() {
                    List<Data.Alarm> l = Data.alarms(c);
                    for (Data.Alarm a : l) a.on = true;
                    Data.saveAlarms(c, l);
                    Sched.scheduleAll(c);
                    Data.sp(c).edit().putInt("rings", 0).apply();
                    Data.addEvent(c, 's', 0);
                }
            });
        }
        if (s.matches(".*\\b(i woke up|i'?m awake|i am awake|woke up|good morning|i'?m up)\\b.*")) {
            return act("Turn off all remaining alarms and log your wake time.", new Runnable() {
                @Override
                public void run() {
                    List<Data.Alarm> l = Data.alarms(c);
                    for (Data.Alarm a : l) a.on = false;
                    Data.saveAlarms(c, l);
                    Sched.scheduleAll(c);
                    Data.addEvent(c, 'w', Data.sp(c).getInt("rings", 0));
                }
            });
        }

        // make N alarms from X to Y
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
            final int dd = daysIn(s);
            final int days = dd < 0 ? 127 : dd;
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
                + ", " + daysName(days) + ", between " + fmt(st) + " and " + fmt(en) + ".\n" + tl;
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
                        a.days = days;
                        a.sound = snd;
                        l.add(a);
                    }
                    Data.saveAlarms(c, l);
                    Sched.scheduleAll(c);
                }
            });
        }

        // add one alarm
        m = Pattern.compile("(?:add|set|create|new|make)\\s+(?:an?\\s+)?(?:new\\s+)?alarm\\s+(?:at|for)\\s+" + T).matcher(s);
        if (m.find()) {
            final int t = mins(m.group(1), m.group(2), m.group(3));
            if (t < 0) return info("I couldn't read that time.");
            final String name = nameOf(s, "Alarm");
            final int dd = daysIn(s);
            final int days = dd < 0 ? 127 : dd;
            final String snd = s.contains("random sound") ? "random" : "";
            return act("Add one alarm at " + fmt(t) + " named " + name + ", " + daysName(days) + ".", new Runnable() {
                @Override
                public void run() {
                    Data.Alarm a = new Data.Alarm();
                    a.id = Data.newId(c);
                    a.hour = t / 60;
                    a.min = t % 60;
                    a.label = name;
                    a.days = days;
                    a.sound = snd;
                    Data.upsert(c, a);
                    Sched.schedule(c, a);
                }
            });
        }

        // rename
        m = Pattern.compile("^(?:rename|re-name)\\s+(.+?)\\s+(?:to|as)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(r0);
        if (m.find()) return renamePlan(c, m.group(1), m.group(2));
        m = Pattern.compile("^(?:change|set|update|edit)\\s+(?:the\\s+)?names?\\s+(?:of|for)\\s+(.+?)\\s+(?:to|as)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(r0);
        if (m.find()) return renamePlan(c, m.group(1), m.group(2));
        m = Pattern.compile("^(?:change|set|update|edit)\\s+(.+?)\\s+names?\\s+(?:to|as)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(r0);
        if (m.find()) return renamePlan(c, m.group(1), m.group(2));

        // sounds
        m = Pattern.compile("(?:set|change|make|update|put|use)\\s+(?:the\\s+)?(?:alarm\\s+)?(?:sound|ringtone|tone|song|music)s?\\s+(?:of|for|on)\\s+(.+?)\\s+(?:to|as|=)\\s+(.+)$").matcher(s);
        if (m.find()) return soundPlan(c, m.group(1), m.group(2));
        m = Pattern.compile("(?:set|change|make|update|put)\\s+(.+?)\\s+(?:alarm\\s+)?(?:sound|ringtone|tone|song|music)s?\\s+(?:to|as|=)\\s+(.+)$").matcher(s);
        if (m.find()) return soundPlan(c, m.group(1), m.group(2));
        m = Pattern.compile("(?:set|change|make|update|put)\\s+(?:all\\s+)?(?:alarm\\s+)?(?:sound|ringtone|tone|song|music)s?\\s+(?:to\\s+|as\\s+)?(.+)$").matcher(s);
        if (m.find()) return soundPlan(c, "all", m.group(1));

        // days
        m = Pattern.compile("^(?:set|change|make|repeat|update)\\s+(.+?)\\s+(?:to\\s+|on\\s+|for\\s+|only\\s+on\\s+|repeat\\s+)?" + DAYS + "$").matcher(s);
        if (m.find()) {
            final List<Data.Alarm> hit = sel(c, m.group(1));
            final int days = daysIn(m.group(2));
            if (days < 0) return info("I couldn't read the days.");
            if (hit.isEmpty()) return noAlarm(m.group(1));
            return act("Set " + who(c, hit) + " to ring " + daysName(days) + ".", new Runnable() {
                @Override
                public void run() {
                    edit(c, ids(hit), new Mod() {
                        @Override
                        public void on(Data.Alarm a, int i) {
                            a.days = days;
                        }
                    });
                }
            });
        }

        // turn on / off
        m = Pattern.compile("^(?:turn|switch|set)\\s+(on|off)\\s+(.+)$").matcher(s);
        if (m.find()) return onOff(c, m.group(2), m.group(1).equals("on"));
        m = Pattern.compile("^(?:turn|switch|set)\\s+(.+?)\\s+(on|off)$").matcher(s);
        if (m.find()) return onOff(c, m.group(1), m.group(2).equals("on"));
        m = Pattern.compile("^(enable|activate|disable|deactivate|mute|unmute)\\s+(.+)$").matcher(s);
        if (m.find()) {
            String v = m.group(1);
            return onOff(c, m.group(2), v.equals("enable") || v.equals("activate") || v.equals("unmute"));
        }
        if (s.equals("all on")) return onOff(c, "all", true);
        if (s.equals("all off")) return onOff(c, "all", false);

        // delete
        m = Pattern.compile("^(?:delete|remove|clear|erase|cancel)\\s+(.+)$").matcher(s);
        if (m.find()) {
            final List<Data.Alarm> hit = sel(c, m.group(1));
            if (hit.isEmpty()) return noAlarm(m.group(1));
            return act("Delete " + who(c, hit) + ".", new Runnable() {
                @Override
                public void run() {
                    for (Data.Alarm a : hit) Data.remove(c, a.id);
                }
            });
        }

        // move by minutes
        m = Pattern.compile("^(?:move|shift|push|delay|advance|bring)\\s+(.*?)\\s*(?:by\\s+)?(\\d+)\\s*(min|mins|minute|minutes|hr|hrs|hour|hours)\\s+(earlier|later|forward|back|before|after|ahead|up)").matcher(s);
        if (m.find()) {
            String tg = m.group(1).trim();
            if (tg.isEmpty()) tg = "all";
            final List<Data.Alarm> hit = sel(c, tg);
            if (hit.isEmpty()) return noAlarm(tg);
            int v = Integer.parseInt(m.group(2));
            if (m.group(3).startsWith("h")) v *= 60;
            String d = m.group(4);
            final int delta = (d.equals("earlier") || d.equals("back") || d.equals("before") || d.equals("up")) ? -v : v;
            final int vv = v;
            return act("Move " + who(c, hit) + " " + vv + " minutes " + (delta < 0 ? "earlier." : "later."), new Runnable() {
                @Override
                public void run() {
                    edit(c, ids(hit), new Mod() {
                        @Override
                        public void on(Data.Alarm a, int i) {
                            int t = ((a.hour * 60 + a.min + delta) % 1440 + 1440) % 1440;
                            a.hour = t / 60;
                            a.min = t % 60;
                        }
                    });
                }
            });
        }

        // change time
        m = Pattern.compile("^(?:change|set|move|shift|update|edit)\\s+(.+?)\\s+(?:to|at|for)\\s+" + T + "\\s*$").matcher(s);
        if (m.find()) {
            final int t = mins(m.group(2), m.group(3), m.group(4));
            if (t < 0) return info("I couldn't read that time.");
            final List<Data.Alarm> hit = sel(c, m.group(1));
            if (hit.isEmpty()) return noAlarm(m.group(1));
            String extra = hit.size() > 1 ? " (they will all ring at the same time)" : "";
            return act("Change " + who(c, hit) + " to " + fmt(t) + "." + extra, new Runnable() {
                @Override
                public void run() {
                    edit(c, ids(hit), new Mod() {
                        @Override
                        public void on(Data.Alarm a, int i) {
                            a.hour = t / 60;
                            a.min = t % 60;
                        }
                    });
                }
            });
        }

        // last chance: "change Morning 1 to Gym" means rename
        m = Pattern.compile("^(?:change|set|update)\\s+(.+?)\\s+to\\s+([a-z][a-z0-9 ]*)$", Pattern.CASE_INSENSITIVE).matcher(r0);
        if (m.find() && !sel(c, m.group(1)).isEmpty()) return renamePlan(c, m.group(1), m.group(2));

        return info("I didn't understand that. Type help to see everything I can do.");
    }
}
