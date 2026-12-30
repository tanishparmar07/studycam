package com.tanish.studycam2;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.MediaConstraints;
import org.webrtc.RtpSender;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

/** Runs the camera phone side: waits quietly, and only turns the camera on while mom is watching. */
public class CamService extends Service {
    static volatile CamService inst;
    static volatile boolean armed;
    static volatile boolean link;
    static volatile boolean viewing;
    static volatile boolean connected;
    static volatile boolean replying;
    static volatile boolean momTalking;
    static volatile boolean picked;
    static volatile long breakUntil;
    static volatile int studied;
    static volatile int pickups;
    static volatile String lastError = "";
    private static final LinkedList<String> LOG = new LinkedList<>();

    static synchronized void log(String s) {
        LOG.addFirst(Util.clock(System.currentTimeMillis()) + "  " + s);
        while (LOG.size() > 14) LOG.removeLast();
    }

    static synchronized String logText() {
        StringBuilder b = new StringBuilder();
        for (String s : LOG) b.append(s).append("\n");
        return b.toString().trim();
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private Sig sig;
    private Peer peer;
    private String sid;
    private long sessStart;
    private long disconnectAt;
    private Motion motion;
    private SharedPreferences sp;
    private String day = "";
    private int tickN = 0;
    private boolean saverApplied = true;

    private VideoSource vSource;
    private VideoTrack vTrack;
    private AudioSource aSource;
    private AudioTrack aTrack;
    private RtpSender vSender;
    private SurfaceTextureHelper sth;
    private CameraVideoCapturer cap;
    private boolean capturing;
    private boolean capFront;
    private int lensIdx = 0;
    private boolean restartCap = false;

    private LocationManager lm;
    private Location lastLoc;
    private boolean locOn = false;
    private final LocationListener locL = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            lastLoc = l;
        }

        @Override
        public void onProviderEnabled(String p) {
        }

        @Override
        public void onProviderDisabled(String p) {
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onStatusChanged(String p, int s, Bundle b) {
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!armed) return;
            try {
                onTick();
            } catch (Exception e) {
                log("tick error " + e);
            }
            h.postDelayed(this, 1000);
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        sp = Util.sp(this);
        Rtc.init(this);
        motion = new Motion(this, new Motion.Cb() {
            @Override
            public void picked(boolean p) {
                picked = p;
                if (p) {
                    pickups++;
                    save();
                }
                log(p ? "Phone picked up" : "Phone put back");
                applyCapture();
            }
        });
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        studied = sp.getInt("studied", 0);
        pickups = sp.getInt("pickups", 0);
        day = sp.getString("day", Util.today());
        if (!day.equals(Util.today())) {
            day = Util.today();
            studied = 0;
            pickups = 0;
        }
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        String a = in == null ? "arm" : in.getAction();
        if (a == null) a = "arm";
        if (a.equals("disarm")) {
            disarm();
            return START_NOT_STICKY;
        }
        if (!armed) {
            if (!goForeground()) {
                stopSelf();
                return START_NOT_STICKY;
            }
            if (a.equals("arm") || in == null) arm();
        } else {
            handleCmd(a);
        }
        return START_STICKY;
    }

    static void cmd(final Context c, final String a) {
        CamService s = inst;
        if (s != null && armed) {
            s.h.post(new Runnable() {
                @Override
                public void run() {
                    inst.handleCmd(a);
                }
            });
        } else if (a.equals("arm")) {
            Intent i = new Intent(c, CamService.class).setAction("arm");
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        }
    }

    private void handleCmd(String a) {
        if (a.equals("break10")) breakUntil = System.currentTimeMillis() + 10 * 60000L;
        else if (a.equals("break20")) breakUntil = System.currentTimeMillis() + 20 * 60000L;
        else if (a.equals("breakend")) breakUntil = 0;
        else if (a.equals("recal")) motion.recal();
        else if (a.equals("lens")) {
            lensIdx++;
            restartCap = true;
        } else if (a.equals("mode")) {
            String m = sp.getString("mode", "auto");
            sp.edit().putString("mode", m.equals("auto") ? "rear" : (m.equals("rear") ? "front" : "auto")).apply();
            restartCap = true;
        } else if (a.equals("prefs")) {
            syncLocation();
        } else if (a.equals("reply_on")) {
            setReply(true);
        } else if (a.equals("reply_off")) {
            setReply(false);
        }
        applyCapture();
        pushStatus();
    }

    private boolean goForeground() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("sc", "Study Cam", NotificationManager.IMPORTANCE_LOW));
            Intent oi = new Intent(this, CamActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 1, oi, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(this, "sc")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Study Cam is on")
                .setContentText("Camera starts only when mom opens the app")
                .setContentIntent(pi).setOngoing(true).build();
            if (Build.VERSION.SDK_INT >= 30) {
                int t = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                if (locGranted()) t |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                startForeground(1, n, t);
            } else {
                startForeground(1, n);
            }
            return true;
        } catch (Exception e) {
            lastError = "Could not start: " + e;
            log(lastError);
            return false;
        }
    }

    private boolean locGranted() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void arm() {
        armed = true;
        sp.edit().putBoolean("armed", true).apply();
        String secret = sp.getString("secret", "");
        sig = new Sig(Util.topic(secret), new Sig.L() {
            @Override
            public void onMsg(final JSONObject m, final long age) {
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        onSig(m, age);
                    }
                });
            }

            @Override
            public void onLink(boolean up) {
                if (link != up) log(up ? "Link to mom: online" : "Link to mom: offline, retrying");
                link = up;
            }
        });
        sig.start();
        motion.start();
        syncLocation();
        log("Started. Waiting for mom.");
        publishPresence();
        h.removeCallbacks(tick);
        h.postDelayed(tick, 1000);
    }

    private void disarm() {
        publishPresenceNow(false);
        armed = false;
        sp.edit().putBoolean("armed", false).apply();
        h.removeCallbacks(tick);
        endSession("stopped");
        motion.stop();
        stopLocation();
        if (sig != null) {
            sig.stop();
            sig = null;
        }
        save();
        link = false;
        log("Stopped.");
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        armed = false;
        h.removeCallbacksAndMessages(null);
        endSession(null);
        if (motion != null) motion.stop();
        stopLocation();
        if (sig != null) sig.stop();
        inst = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------ signaling

    private void onSig(JSONObject m, long age) {
        if (!armed) return;
        if ("c".equals(m.optString("f"))) return;
        String k = m.optString("k");
        String s = m.optString("s");
        if (k.equals("hello")) {
            if (age > 45) return;
            log("Mom is opening the app");
            startSession(s);
        } else if (k.equals("answer") && s.equals(sid) && peer != null) {
            peer.accept(Util.unpack(m.optString("p")));
            log("Got answer, connecting");
        } else if (k.equals("bye") && s.equals(sid)) {
            endSession("mom left");
        }
    }

    private void startSession(String id) {
        endSession(null);
        sid = id;
        sessStart = System.currentTimeMillis();
        disconnectAt = 0;
        viewing = true;
        connected = false;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            am.setSpeakerphoneOn(true);
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0);
        } catch (Exception ignored) {
        }
        try {
            vSource = Rtc.factory.createVideoSource(false);
            vTrack = Rtc.factory.createVideoTrack("v", vSource);
            aSource = Rtc.factory.createAudioSource(new MediaConstraints());
            aTrack = Rtc.factory.createAudioTrack("a", aSource);
            aTrack.setEnabled(replying);
            sth = SurfaceTextureHelper.create("cap", Rtc.egl.getEglBaseContext());
            final String mySid = id;
            peer = new Peer(new Peer.Cb() {
                @Override
                public void sdp(String sdp) {
                    if (sig == null || !mySid.equals(sid)) return;
                    try {
                        JSONObject o = new JSONObject();
                        o.put("k", "offer").put("s", mySid).put("f", "c").put("p", Util.pack(sdp));
                        sig.send(o);
                        log("Offer sent");
                    } catch (Exception ignored) {
                    }
                }

                @Override
                public void state(String st) {
                    if (!mySid.equals(sid)) return;
                    onPeerState(st);
                }

                @Override
                public void data(String t) {
                    try {
                        JSONObject o = new JSONObject(t);
                        if ("talk".equals(o.optString("t"))) momTalking = o.optBoolean("on");
                    } catch (Exception ignored) {
                    }
                }

                @Override
                public void video(VideoTrack t) {
                }
            });
            vSender = peer.pc.addTrack(vTrack, Collections.singletonList("s"));
            Rtc.tune(vSender, saver());
            saverApplied = saver();
            peer.pc.addTrack(aTrack, Collections.singletonList("s"));
            peer.offer();
            applyCapture();
        } catch (Exception e) {
            lastError = "Session error: " + e;
            log(lastError);
            endSession(null);
        }
    }

    private void onPeerState(String st) {
        log("Connection: " + st);
        if (st.equals("CONNECTED") || st.equals("COMPLETED")) {
            connected = true;
            disconnectAt = 0;
            pushStatus();
        } else if (st.equals("DISCONNECTED")) {
            if (disconnectAt == 0) disconnectAt = System.currentTimeMillis();
        } else if (st.equals("FAILED") || st.equals("CLOSED") || st.startsWith("ERROR")) {
            lastError = st;
            endSession("connection " + st.toLowerCase());
        }
    }

    private void endSession(String why) {
        if (why != null && peer != null) log("Session ended: " + why);
        if (peer != null) {
            peer.close();
            peer = null;
        }
        stopCap();
        if (sth != null) {
            try {
                sth.dispose();
            } catch (Exception ignored) {
            }
            sth = null;
        }
        if (vTrack != null) {
            vTrack.dispose();
            vTrack = null;
        }
        if (vSource != null) {
            vSource.dispose();
            vSource = null;
        }
        if (aTrack != null) {
            aTrack.dispose();
            aTrack = null;
        }
        if (aSource != null) {
            aSource.dispose();
            aSource = null;
        }
        vSender = null;
        sid = null;
        viewing = false;
        connected = false;
        momTalking = false;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setSpeakerphoneOn(false);
            am.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------ camera

    private boolean saver() {
        return sp.getBoolean("saver", true);
    }

    private boolean onBreak() {
        return breakUntil > System.currentTimeMillis();
    }

    private String status() {
        if (onBreak()) return "break";
        if (picked) return "picked";
        return "studying";
    }

    private boolean wantFront() {
        String m = sp.getString("mode", "auto");
        if (m.equals("front")) return true;
        if (m.equals("rear")) return false;
        return picked;
    }

    private void applyCapture() {
        boolean want = peer != null && vSource != null && !onBreak();
        if (want) {
            boolean front = wantFront();
            if (!capturing || front != capFront || restartCap) {
                restartCap = false;
                startCap(front);
            }
        } else if (capturing) {
            stopCap();
        }
    }

    private String pickCam(Camera2Enumerator en, boolean front) {
        List<String> backs = new ArrayList<>();
        String frontName = null;
        String any = null;
        for (String n : en.getDeviceNames()) {
            any = n;
            if (en.isFrontFacing(n)) {
                if (frontName == null) frontName = n;
            } else if (en.isBackFacing(n)) {
                backs.add(n);
            }
        }
        if (front && frontName != null) return frontName;
        if (!backs.isEmpty()) return backs.get(lensIdx % backs.size());
        return frontName != null ? frontName : any;
    }

    private void startCap(boolean front) {
        stopCap();
        try {
            Camera2Enumerator en = new Camera2Enumerator(this);
            String name = pickCam(en, front);
            if (name == null) {
                lastError = "No camera found";
                log(lastError);
                return;
            }
            cap = en.createCapturer(name, null);
            cap.initialize(sth, this, vSource.getCapturerObserver());
            boolean s = saver();
            cap.startCapture(s ? 854 : 1280, s ? 480 : 720, s ? 15 : 24);
            capFront = front;
            capturing = true;
            log("Camera on: " + (front ? "front" : "back") + (s ? " (saver)" : ""));
        } catch (Exception e) {
            lastError = "Camera error: " + e;
            log(lastError);
            capturing = false;
        }
    }

    private void stopCap() {
        if (cap != null) {
            try {
                cap.stopCapture();
            } catch (Exception ignored) {
            }
            try {
                cap.dispose();
            } catch (Exception ignored) {
            }
            cap = null;
            if (capturing) log("Camera off");
        }
        capturing = false;
    }

    private void setReply(boolean on) {
        replying = on;
        if (aTrack != null) aTrack.setEnabled(on);
    }

    // ------------------------------------------------------------ status

    private int batLevel() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) return -1;
        int l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return l < 0 ? -1 : Math.round(l * 100f / sc);
    }

    private boolean charging() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private JSONObject statusJson(String kind) {
        JSONObject o = new JSONObject();
        try {
            o.put("k", kind).put("t", "s").put("f", "c");
            o.put("st", status()).put("br", onBreak() ? breakUntil : 0);
            o.put("sd", studied).put("pk", pickups);
            o.put("bat", batLevel()).put("chg", charging());
            o.put("rep", replying).put("at", System.currentTimeMillis());
            o.put("front", capturing && capFront);
            if (sp.getBoolean("shareLoc", false) && lastLoc != null) {
                o.put("lat", lastLoc.getLatitude()).put("lon", lastLoc.getLongitude()).put("lt", lastLoc.getTime());
            }
        } catch (Exception ignored) {
        }
        return o;
    }

    private void pushStatus() {
        if (peer != null) peer.send(statusJson("s").toString());
    }

    private void publishPresence() {
        publishPresenceNow(true);
    }

    private void publishPresenceNow(boolean on) {
        if (sig == null) return;
        try {
            JSONObject o = statusJson("pres");
            o.put("armed", on);
            sig.send(o);
        } catch (Exception ignored) {
        }
    }

    private void save() {
        sp.edit().putInt("studied", studied).putInt("pickups", pickups).putString("day", day).apply();
    }

    private void onTick() {
        tickN++;
        if (!day.equals(Util.today())) {
            day = Util.today();
            studied = 0;
            pickups = 0;
        }
        if (breakUntil > 0 && !onBreak()) breakUntil = 0;
        if (status().equals("studying")) studied++;
        if (tickN % 30 == 0) save();
        if (saver() != saverApplied) {
            saverApplied = saver();
            if (vSender != null) Rtc.tune(vSender, saverApplied);
            restartCap = true;
        }
        applyCapture();
        if (tickN % 2 == 0) pushStatus();
        if (peer != null) {
            long now = System.currentTimeMillis();
            if (!connected && now - sessStart > 50000) endSession("could not connect in 50 seconds");
            else if (disconnectAt > 0 && now - disconnectAt > 20000) endSession("connection lost");
        }
        if (tickN % 1800 == 0) publishPresence();
    }

    // ------------------------------------------------------------ location

    private void syncLocation() {
        if (sp.getBoolean("shareLoc", false) && locGranted()) startLocation();
        else stopLocation();
    }

    @SuppressWarnings("MissingPermission")
    private void startLocation() {
        if (locOn || lm == null) return;
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 120000L, 100f, locL);
                Location l = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (l != null) lastLoc = l;
                locOn = true;
            } else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 180000L, 100f, locL);
                locOn = true;
            }
        } catch (Exception e) {
            log("Location error " + e);
        }
    }

    private void stopLocation() {
        if (locOn && lm != null) {
            try {
                lm.removeUpdates(locL);
            } catch (Exception ignored) {
            }
        }
        locOn = false;
        lastLoc = null;
    }
}
