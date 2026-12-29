package com.tanish.wakeup;

import android.content.Context;
import android.database.Cursor;
import android.media.RingtoneManager;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

final class Snd {
    private Snd() {}

    /** All phone sounds as {title, uri}. */
    static List<String[]> all(Context c) {
        List<String[]> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        int[] types = {RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE};
        for (int t : types) {
            try {
                RingtoneManager rm = new RingtoneManager(c);
                rm.setType(t);
                Cursor cur = rm.getCursor();
                int n = cur.getCount();
                for (int i = 0; i < n; i++) {
                    String title = cur.moveToPosition(i) ? cur.getString(RingtoneManager.TITLE_COLUMN_INDEX) : null;
                    Uri u = rm.getRingtoneUri(i);
                    if (title == null || u == null) continue;
                    if (seen.add(title.toLowerCase(Locale.US))) out.add(new String[]{title, u.toString()});
                }
            } catch (Exception e) {
                // ignore
            }
        }
        return out;
    }

    static Uri defaultUri() {
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    }

    static String defaultTitle(Context c) {
        try {
            String t = RingtoneManager.getRingtone(c, defaultUri()).getTitle(c);
            if (t != null && !t.isEmpty()) return t;
        } catch (Exception e) {
            // ignore
        }
        return "phone alarm tone";
    }

    /** The sound to actually play for a stored value: "", "random", or a uri. */
    static Uri uri(Context c, String s) {
        if ("random".equals(s)) {
            List<String[]> l = all(c);
            if (!l.isEmpty()) return Uri.parse(l.get(new Random().nextInt(l.size()))[1]);
        } else if (s != null && !s.isEmpty()) {
            return Uri.parse(s);
        }
        return defaultUri();
    }

    static String title(Context c, String s) {
        if (s == null || s.isEmpty()) return "Default (" + defaultTitle(c) + ")";
        if (s.equals("random")) return "Random sound";
        try {
            String t = RingtoneManager.getRingtone(c, Uri.parse(s)).getTitle(c);
            if (t != null && !t.isEmpty()) return t;
        } catch (Exception e) {
            // ignore
        }
        return "Custom sound";
    }
}
