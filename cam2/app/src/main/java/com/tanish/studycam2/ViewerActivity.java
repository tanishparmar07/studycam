package com.tanish.studycam2;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.MediaConstraints;
import org.webrtc.RendererCommon;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoTrack;

import java.util.Collections;

public class ViewerActivity extends Activity {
    private SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SurfaceViewRenderer rv;
    private TextView pStatus, pBat, pInfo, offTitle, offSub, diag;
    private TextView talk;
    private View offLayer;
    private Sig sig;
    private Peer peer;
    private String sid;
    private String topic;
    private boolean connected;
    private boolean armedKnown;
    private boolean linkUp;
    private boolean started;
    private int tries;
    private long lastStatus;
    private long sessStart;
    private VideoTrack vt;
    private AudioSource aSource;
    private AudioTrack aTrack;
    private JSONObject state;
    private JSONObject lastPres;
    private String ice = "-";

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (peer != null) {
                if (connected && now - lastStatus > 14000) {
                    d("No data for 14s, reconnecting");
                    reconnect();
                } else if (!connected && now - sessStart > 35000) {
                    d("No connection in 35s");
                    reconnect();
                }
            }
            paint();
            h.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Util.sp(this);
        topic = Util.topic(sp.getString("secret", ""));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        Rtc.init(this);
        build();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        begin();
    }

    @Override
    protected void onStop() {
        super.onStop();
        end();
    }

    @Override
    protected void onDestroy() {
        try {
            rv.release();
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private void d(String s) {
        CamService.log("[mom] " + s);
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        rv = new SurfaceViewRenderer(this);
        rv.init(Rtc.egl.getEglBaseContext(), null);
        rv.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT);
        rv.setEnableHardwareScaler(true);
        root.addView(rv, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.VERTICAL);
        chips.setPadding(Util.dp(this, 12), Util.dp(this, 36), Util.dp(this, 12), 0);
        pStatus = pill("Connecting", Util.AMBER);
        pBat = pill("", 0xFF9FB3FF);
        chips.addView(pStatus);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
        bl.topMargin = Util.dp(this, 6);
        chips.addView(pBat, bl);
        root.addView(chips, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(Util.dp(this, 12), 0, Util.dp(this, 12), Util.dp(this, 18));
        diag = Util.tv(this, "", 10, 0x99FFFFFF, false);
        bottom.addView(diag);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        pInfo = pill("", Util.TXT);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, -2, 1f);
        row.addView(pInfo, il);
        talk = Util.btn(this, "Hold to talk", 0xFF1C2130);
        talk.setTextSize(16);
        talk.setPadding(Util.dp(this, 22), Util.dp(this, 16), Util.dp(this, 22), Util.dp(this, 16));
        talk.setOnTouchListener((v, e) -> {
            int a = e.getAction();
            if (a == MotionEvent.ACTION_DOWN) {
                talk(true);
                return true;
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                talk(false);
                return true;
            }
            return true;
        });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.leftMargin = Util.dp(this, 10);
        row.addView(talk, tl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Util.dp(this, 6);
        bottom.addView(row, rl);
        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        LinearLayout off = new LinearLayout(this);
        off.setOrientation(LinearLayout.VERTICAL);
        off.setGravity(Gravity.CENTER);
        off.setBackgroundColor(Util.BG);
        off.setPadding(Util.dp(this, 28), 0, Util.dp(this, 28), 0);
        offTitle = Util.tv(this, "Camera is not on", 26, Util.TXT, true);
        offTitle.setGravity(Gravity.CENTER);
        off.addView(offTitle);
        offSub = Util.tv(this, "", 15, Util.SUB, false);
        offSub.setGravity(Gravity.CENTER);
        offSub.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = Util.dp(this, 12);
        off.addView(offSub, sl);
        TextView retry = Util.btn(this, "Try again", Util.BLUE);
        retry.setOnClickListener(v -> {
            tries = 0;
            armedKnown = true;
            reconnect();
        });
        LinearLayout.LayoutParams rtl = new LinearLayout.LayoutParams(-2, -2);
        rtl.topMargin = Util.dp(this, 22);
        off.addView(retry, rtl);
        TextView role = Util.tv(this, "Change phone role / reset pairing", 12, Util.SUB, false);
        role.setPadding(0, Util.dp(this, 30), 0, 0);
        role.setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class).putExtra("reset", true));
            finish();
        });
        off.addView(role);
        offLayer = off;
        root.addView(off, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    private TextView pill(String s, int color) {
        TextView t = Util.tv(this, s, 13, color, true);
        t.setBackground(Util.rr(0xB80B0D12, Util.dp(this, 20)));
        t.setPadding(Util.dp(this, 12), Util.dp(this, 7), Util.dp(this, 12), Util.dp(this, 7));
        return t;
    }

    // ------------------------------------------------------------ connection

    private void begin() {
        if (started) return;
        started = true;
        connected = false;
        armedKnown = false;
        tries = 0;
        lastPres = null;
        sig = new Sig(topic, new Sig.L() {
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
            public void onLink(final boolean up) {
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        linkUp = up;
                        d(up ? "Link online" : "Link offline");
                    }
                });
            }
        });
        sig.start();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final JSONObject p = Sig.lastPresence(topic);
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!started) return;
                        if (p != null) {
                            lastPres = p;
                            armedKnown = p.optBoolean("armed");
                            d("Last news: camera " + (armedKnown ? "on" : "off"));
                        }
                        if (armedKnown && peer == null) connect();
                        paint();
                    }
                });
            }
        }).start();
        h.removeCallbacks(watchdog);
        h.postDelayed(watchdog, 2000);
        paint();
    }

    private void end() {
        started = false;
        h.removeCallbacksAndMessages(null);
        talk(false);
        sendBye();
        closePeer();
        if (sig != null) {
            sig.stop();
            sig = null;
        }
    }

    private void sendBye() {
        if (sig != null && sid != null) {
            try {
                sig.send(new JSONObject().put("k", "bye").put("s", sid).put("f", "v"));
            } catch (Exception ignored) {
            }
        }
    }

    private void onSig(JSONObject m, long age) {
        if (!started) return;
        if ("v".equals(m.optString("f"))) return;
        String k = m.optString("k");
        if (k.equals("pres")) {
            lastPres = m;
            boolean was = armedKnown;
            armedKnown = m.optBoolean("armed");
            if (armedKnown && !was) {
                tries = 0;
                d("Camera came online");
            }
            if (!armedKnown) {
                d("Camera went offline");
                sendBye();
                closePeer();
            } else if (peer == null && age < 120) {
                connect();
            }
        } else if (k.equals("offer") && peer != null && m.optString("s").equals(sid)) {
            d("Got offer, answering");
            peer.answer(Util.unpack(m.optString("p")));
        }
        paint();
    }

    private void connect() {
        if (!started || peer != null) return;
        if (tries >= 4) {
            d("Gave up after 4 tries");
            return;
        }
        tries++;
        sid = Util.rid();
        connected = false;
        sessStart = System.currentTimeMillis();
        lastStatus = sessStart;
        ice = "-";
        d("Connecting, try " + tries);
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            am.setSpeakerphoneOn(true);
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0);
        } catch (Exception ignored) {
        }
        final String mySid = sid;
        peer = new Peer(new Peer.Cb() {
            @Override
            public void sdp(String sdp) {
                if (sig == null || !mySid.equals(sid)) return;
                try {
                    sig.send(new JSONObject().put("k", "answer").put("s", mySid).put("f", "v").put("p", Util.pack(sdp)));
                    d("Answer sent");
                } catch (Exception ignored) {
                }
            }

            @Override
            public void state(String s) {
                if (!mySid.equals(sid)) return;
                ice = s;
                d("Connection: " + s);
                if (s.equals("CONNECTED") || s.equals("COMPLETED")) {
                    connected = true;
                    tries = 0;
                    lastStatus = System.currentTimeMillis();
                } else if (s.equals("FAILED") || s.equals("CLOSED") || s.startsWith("ERROR")) {
                    reconnect();
                }
                paint();
            }

            @Override
            public void data(String t) {
                try {
                    JSONObject o = new JSONObject(t);
                    if ("s".equals(o.optString("t"))) {
                        state = o;
                        lastStatus = System.currentTimeMillis();
                        paint();
                    }
                } catch (Exception ignored) {
                }
            }

            @Override
            public void video(VideoTrack t) {
                vt = t;
                t.addSink(rv);
            }
        });
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            aSource = Rtc.factory.createAudioSource(new MediaConstraints());
            aTrack = Rtc.factory.createAudioTrack("a", aSource);
            aTrack.setEnabled(false);
            peer.pc.addTrack(aTrack, Collections.singletonList("s"));
        }
        try {
            sig.send(new JSONObject().put("k", "hello").put("s", sid).put("f", "v"));
        } catch (Exception ignored) {
        }
    }

    private void closePeer() {
        if (vt != null) {
            try {
                vt.removeSink(rv);
            } catch (Exception ignored) {
            }
            vt = null;
        }
        rv.clearImage();
        if (peer != null) {
            peer.close();
            peer = null;
        }
        if (aTrack != null) {
            aTrack.dispose();
            aTrack = null;
        }
        if (aSource != null) {
            aSource.dispose();
            aSource = null;
        }
        connected = false;
        state = null;
        sid = null;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setSpeakerphoneOn(false);
            am.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {
        }
    }

    private void reconnect() {
        sendBye();
        closePeer();
        if (!started) return;
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (started && armedKnown && peer == null) connect();
            }
        }, 1500);
    }

    private void talk(boolean on) {
        if (aTrack != null) aTrack.setEnabled(on);
        if (peer != null) {
            try {
                peer.send(new JSONObject().put("t", "talk").put("on", on).toString());
            } catch (Exception ignored) {
            }
        }
        talk.setBackground(Util.rr(on ? Util.GREEN : 0xFF1C2130, Util.dp(this, 12)));
        talk.setText(on ? "Speaking..." : "Hold to talk");
    }

    // ------------------------------------------------------------ screen

    private void paint() {
        if (pStatus == null) return;
        boolean live = connected && state != null;
        offLayer.setVisibility(live ? View.GONE : View.VISIBLE);
        if (live) {
            String st = state.optString("st");
            long age = System.currentTimeMillis() - lastStatus;
            if (age > 7000) {
                pStatus.setText("Stream paused");
                pStatus.setTextColor(Util.AMBER);
            } else if (st.equals("break")) {
                pStatus.setText("On a break, back at " + Util.clock(state.optLong("br")));
                pStatus.setTextColor(Util.AMBER);
            } else if (st.equals("picked")) {
                pStatus.setText("Phone picked up");
                pStatus.setTextColor(Util.AMBER);
            } else {
                pStatus.setText(state.optBoolean("rep") ? "He is replying" : "Studying, live");
                pStatus.setTextColor(0xFF5BE08A);
            }
            int bl = state.optInt("bat", -1);
            String bt = bl >= 0 ? (state.optBoolean("chg") ? "Charging " : "Battery ") + bl + "%" : "";
            pBat.setText(bt);
            pBat.setVisibility(bt.isEmpty() ? View.GONE : View.VISIBLE);
            if (state.has("lat")) {
                pBat.setText(bt + (bt.isEmpty() ? "" : "   ") + "Open map");
                final double la = state.optDouble("lat");
                final double lo = state.optDouble("lon");
                pBat.setVisibility(View.VISIBLE);
                pBat.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + la + "," + lo + "?q=" + la + "," + lo + "(Study Cam)"))));
            } else {
                pBat.setOnClickListener(null);
            }
            pInfo.setText("Studied " + Util.dur(state.optInt("sd")) + "   Pick-ups " + state.optInt("pk"));
        } else {
            pStatus.setText("Connecting");
            pStatus.setTextColor(Util.AMBER);
            pBat.setVisibility(View.GONE);
            pInfo.setText("");
            String t;
            if (!linkUp) {
                offTitle.setText("No internet link");
                t = "Check this phone's internet. The app keeps retrying.";
            } else if (armedKnown) {
                offTitle.setText("Connecting to the camera...");
                t = "This takes a few seconds. If it stays here, tap Try again.";
            } else {
                offTitle.setText("Camera is not on");
                t = "He has not started the camera app yet.";
            }
            if (lastPres != null) {
                long at = lastPres.optLong("at", lastPres.optLong("_t") * 1000);
                t += "\n\nLast news: " + Util.clock(at) + ". Studied " + Util.dur(lastPres.optInt("sd")) + ", pick-ups " + lastPres.optInt("pk");
                int bl = lastPres.optInt("bat", -1);
                if (bl >= 0) t += ", battery " + bl + "%";
                t += ".";
            }
            offSub.setText(t);
        }
        diag.setText("link " + (linkUp ? "ok" : "down") + " | camera " + (armedKnown ? "on" : "off") + " | " + ice + " | try " + tries);
        talk.setVisibility(live ? View.VISIBLE : View.INVISIBLE);
    }
}
