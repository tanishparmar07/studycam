package com.tanish.studycam2;

import org.json.JSONObject;

import java.io.IOException;
import java.util.LinkedList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSource;

/** Tiny message relay over the free ntfy.sh service. Only used to set up the video call. */
final class Sig {
    interface L {
        void onMsg(JSONObject m, long ageSec);

        void onLink(boolean up);
    }

    static final String BASE = "https://ntfy.sh/";
    private static final MediaType TXT = MediaType.parse("text/plain; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build();

    private final String topic;
    private final L l;
    private volatile boolean run;
    private volatile Call cur;
    private long since;
    private final LinkedList<String> seen = new LinkedList<>();
    private final ExecutorService pub = Executors.newSingleThreadExecutor();

    Sig(String topic, L l) {
        this.topic = topic;
        this.l = l;
    }

    void start() {
        if (run) return;
        run = true;
        since = System.currentTimeMillis() / 1000 - 30;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "sig");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        run = false;
        Call c = cur;
        if (c != null) c.cancel();
        pub.shutdown();
    }

    private void loop() {
        int fails = 0;
        while (run) {
            try {
                Request r = new Request.Builder().url(BASE + topic + "/json?since=" + since).build();
                cur = HTTP.newCall(r);
                Response resp = cur.execute();
                try {
                    if (!resp.isSuccessful()) throw new IOException("http " + resp.code());
                    l.onLink(true);
                    fails = 0;
                    BufferedSource src = resp.body().source();
                    while (run) {
                        String line = src.readUtf8Line();
                        if (line == null) break;
                        handle(line);
                    }
                } finally {
                    resp.close();
                }
            } catch (Exception e) {
                // fall through and reconnect
            }
            if (!run) break;
            l.onLink(false);
            fails++;
            try {
                Thread.sleep(Math.min(30000, 2000L * fails));
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private void handle(String line) {
        try {
            JSONObject o = new JSONObject(line);
            if (!"message".equals(o.optString("event"))) return;
            String id = o.optString("id");
            if (seen.contains(id)) return;
            seen.add(id);
            if (seen.size() > 80) seen.removeFirst();
            long time = o.optLong("time");
            if (time > since) since = time;
            JSONObject m = new JSONObject(o.optString("message"));
            l.onMsg(m, Math.max(0, System.currentTimeMillis() / 1000 - time));
        } catch (Exception e) {
            // not one of ours
        }
    }

    void send(final JSONObject m) {
        try {
            pub.execute(new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < 3; i++) {
                        try {
                            Request r = new Request.Builder().url(BASE + topic)
                                .post(RequestBody.create(m.toString(), TXT)).build();
                            Response resp = HTTP.newCall(r).execute();
                            boolean ok = resp.isSuccessful();
                            resp.close();
                            if (ok) return;
                        } catch (Exception e) {
                            // retry
                        }
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            });
        } catch (Exception e) {
            // executor already shut down
        }
    }

    /** Blocking: the newest "pres" message from the last day, or null. Call off the main thread. */
    static JSONObject lastPresence(String topic) {
        try {
            Request r = new Request.Builder().url(BASE + topic + "/json?poll=1&since=24h").build();
            Response resp = HTTP.newCall(r).execute();
            JSONObject best = null;
            try {
                if (!resp.isSuccessful()) return null;
                BufferedSource src = resp.body().source();
                String line;
                while ((line = src.readUtf8Line()) != null) {
                    try {
                        JSONObject o = new JSONObject(line);
                        if (!"message".equals(o.optString("event"))) continue;
                        JSONObject m = new JSONObject(o.optString("message"));
                        if ("pres".equals(m.optString("k"))) {
                            m.put("_t", o.optLong("time"));
                            best = m;
                        }
                    } catch (Exception e) {
                        // skip
                    }
                }
            } finally {
                resp.close();
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }
}
