package com.tanish.wakeup;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

public class RingService extends Service {
    static volatile boolean ringing = false;
    private static final String CH = "wu_ring";
    private static final int NID = 77;

    private MediaPlayer mp;
    private Vibrator vib;
    private PowerManager.WakeLock wl;
    private final Handler h = new Handler(Looper.getMainLooper());
    private float vol = 0.05f;

    private final Runnable ramp = new Runnable() {
        @Override
        public void run() {
            if (mp == null) return;
            vol = Math.min(1f, vol + 0.0158f);
            try {
                mp.setVolume(vol, vol);
            } catch (Exception e) {
                // ignore
            }
            if (vol < 1f) h.postDelayed(this, 500);
        }
    };

    private final Runnable giveUp = new Runnable() {
        @Override
        public void run() {
            stopAll();
            stopSelf();
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        if (in == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if ("stop".equals(in.getAction())) {
            stopAll();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        int id = in.getIntExtra("id", -1);
        Data.Alarm a = id >= 0 ? Data.find(this, id) : null;
        String label = a != null ? a.label : "Test alarm";
        String when;
        if (a != null) {
            when = Data.t12(a.hour, a.min);
        } else {
            Calendar c = Calendar.getInstance();
            when = Data.t12(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        }
        SharedPreferences sp = Data.sp(this);
        String card = a != null ? Deck.next(this) : Deck.random(this);
        SharedPreferences.Editor ed = sp.edit();
        if (a != null) ed.putInt("rings", sp.getInt("rings", 0) + 1);
        ed.putString("ring_card", card).putString("ring_label", label).putString("ring_time", when);
        ed.apply();

        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "Alarm ringing", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);

        Intent ri = new Intent(this, RingActivity.class);
        ri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 1, ri, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label + "  " + when)
            .setContentText("Wake up. Tap to open.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NID, n);
        }
        ringing = true;

        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wakeup:ring");
        }
        if (!wl.isHeld()) wl.acquire(30 * 60 * 1000L);

        stopSound();
        startSound(a);
        h.removeCallbacks(giveUp);
        h.postDelayed(giveUp, 20 * 60 * 1000L);
        try {
            startActivity(ri);
        } catch (Exception e) {
            // the full-screen notification will still show it
        }
        return START_NOT_STICKY;
    }

    private void startSound(Data.Alarm a) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (Exception e) {
            // ignore
        }
        mp = play(pick(a));
        if (mp == null) mp = play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
        if (mp == null) mp = play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
        vol = 0.05f;
        if (mp != null) h.postDelayed(ramp, 500);
        try {
            vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 600}, 0));
        } catch (Exception e) {
            // ignore
        }
    }

    private MediaPlayer play(Uri u) {
        if (u == null) return null;
        try {
            MediaPlayer m = new MediaPlayer();
            m.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
            m.setDataSource(this, u);
            m.setLooping(true);
            m.setVolume(0.05f, 0.05f);
            m.prepare();
            m.start();
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private Uri pick(Data.Alarm a) {
        String s = a == null ? "" : a.sound;
        if ("random".equals(s)) {
            List<Uri> list = new ArrayList<>();
            int[] types = {RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE};
            for (int t : types) {
                try {
                    RingtoneManager rm = new RingtoneManager(this);
                    rm.setType(t);
                    Cursor cur = rm.getCursor();
                    int cnt = cur.getCount();
                    for (int i = 0; i < cnt; i++) list.add(rm.getRingtoneUri(i));
                } catch (Exception e) {
                    // ignore
                }
            }
            if (!list.isEmpty()) return list.get(new Random().nextInt(list.size()));
        } else if (s != null && !s.isEmpty()) {
            return Uri.parse(s);
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    }

    private void stopSound() {
        h.removeCallbacks(ramp);
        if (mp != null) {
            try {
                mp.stop();
            } catch (Exception e) {
                // ignore
            }
            try {
                mp.release();
            } catch (Exception e) {
                // ignore
            }
            mp = null;
        }
        if (vib != null) {
            try {
                vib.cancel();
            } catch (Exception e) {
                // ignore
            }
        }
    }

    private void stopAll() {
        ringing = false;
        h.removeCallbacks(giveUp);
        stopSound();
        if (wl != null && wl.isHeld()) wl.release();
    }

    @Override
    public void onDestroy() {
        stopAll();
        super.onDestroy();
    }
}
