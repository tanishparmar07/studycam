package com.tanish.studycam2;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/** Notices when the phone is lifted off its stand. Uses the accelerometer only, which costs almost no battery. */
final class Motion implements SensorEventListener {
    interface Cb {
        void picked(boolean p);
    }

    private final SensorManager sm;
    private final Sensor acc;
    private final Cb cb;
    private final float[] g = new float[3];
    private float[] ref;
    private boolean gInit;
    private long startedAt;
    private int moving;
    private int still;
    volatile boolean picked;

    Motion(Context c, Cb cb) {
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        acc = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.cb = cb;
    }

    void start() {
        if (acc == null) return;
        gInit = false;
        ref = null;
        picked = false;
        moving = 0;
        still = 0;
        startedAt = System.currentTimeMillis();
        sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_NORMAL);
    }

    void stop() {
        if (sm != null) sm.unregisterListener(this);
        picked = false;
    }

    void recal() {
        if (gInit) ref = g.clone();
        picked = false;
        moving = 0;
        still = 0;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float[] v = e.values;
        if (!gInit) {
            g[0] = v[0];
            g[1] = v[1];
            g[2] = v[2];
            gInit = true;
        } else {
            for (int i = 0; i < 3; i++) g[i] = 0.8f * g[i] + 0.2f * v[i];
        }
        double lin = Math.sqrt((v[0] - g[0]) * (v[0] - g[0]) + (v[1] - g[1]) * (v[1] - g[1]) + (v[2] - g[2]) * (v[2] - g[2]));
        if (ref == null) {
            if (System.currentTimeMillis() - startedAt > 5000 && lin < 0.6) ref = g.clone();
            return;
        }
        double dot = g[0] * ref[0] + g[1] * ref[1] + g[2] * ref[2];
        double n1 = Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
        double n2 = Math.sqrt(ref[0] * ref[0] + ref[1] * ref[1] + ref[2] * ref[2]);
        double c = n1 * n2 == 0 ? 1 : Math.max(-1, Math.min(1, dot / (n1 * n2)));
        double angle = Math.toDegrees(Math.acos(c));
        if (!picked) {
            if (angle > 18 || lin > 2.5) {
                moving++;
                if (moving >= 3) {
                    picked = true;
                    still = 0;
                    cb.picked(true);
                }
            } else {
                moving = 0;
            }
        } else {
            if (angle < 8 && lin < 0.7) {
                still++;
                if (still >= 15) {
                    picked = false;
                    moving = 0;
                    cb.picked(false);
                }
            } else {
                still = 0;
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {
    }
}
