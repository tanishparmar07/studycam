package com.tanish.wakeup;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;
import java.util.List;

final class Sched {
    private Sched() {}

    static long nextTrigger(Data.Alarm a, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        for (int d = 0; d < 8; d++) {
            Calendar t = (Calendar) c.clone();
            t.add(Calendar.DAY_OF_YEAR, d);
            t.set(Calendar.HOUR_OF_DAY, a.hour);
            t.set(Calendar.MINUTE, a.min);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= now) continue;
            int dow = (t.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            if (((a.days >> dow) & 1) != 0) return t.getTimeInMillis();
        }
        return -1;
    }

    private static PendingIntent ring(Context c, int id) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra("id", id);
        return PendingIntent.getBroadcast(c, id + 1000, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent show(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context c, Data.Alarm a) {
        cancel(c, a.id);
        if (!a.on) return;
        long t = nextTrigger(a, System.currentTimeMillis());
        if (t < 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, show(c)), ring(c, a.id));
    }

    static void cancel(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(ring(c, id));
    }

    static void scheduleAll(Context c) {
        List<Data.Alarm> l = Data.alarms(c);
        for (Data.Alarm a : l) {
            if (a.on) schedule(c, a);
            else cancel(c, a.id);
        }
    }

    static long nextOverall(Context c) {
        long best = -1;
        long now = System.currentTimeMillis();
        for (Data.Alarm a : Data.alarms(c)) {
            if (!a.on) continue;
            long t = nextTrigger(a, now);
            if (t > 0 && (best < 0 || t < best)) best = t;
        }
        return best;
    }

    static void test(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra("id", -1);
        PendingIntent op = PendingIntent.getBroadcast(c, 999, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 10000, show(c)), op);
    }
}
