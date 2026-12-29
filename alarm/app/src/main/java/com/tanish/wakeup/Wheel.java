package com.tanish.wakeup;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

final class Wheel extends View {
    private final String[] items;
    private final boolean wrap;
    private float pos;
    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float rowH;
    private final float baseSize;
    private VelocityTracker vt;
    private float lastY;
    private ValueAnimator anim;
    private int lastTick;

    Wheel(Context c, String[] items, boolean wrap, int start) {
        super(c);
        this.items = items;
        this.wrap = wrap;
        this.pos = start;
        this.lastTick = start;
        rowH = Ui.dp(c, 58);
        baseSize = c.getResources().getDisplayMetrics().scaledDensity * 46f;
        tp.setTypeface(Ui.cond());
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setColor(0xFFFFFFFF);
        lp.setColor(Ui.RED);
        lp.setStrokeWidth(Ui.dp(c, 1.5f));
    }

    int value() {
        int n = items.length;
        int r = Math.round(pos);
        if (wrap) return ((r % n) + n) % n;
        return Math.max(0, Math.min(n - 1, r));
    }

    void set(int v) {
        pos = v;
        lastTick = v;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 86), w), (int) (rowH * 3));
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = items.length;
        float w = getWidth();
        float cy = getHeight() / 2f;
        int base = Math.round(pos);
        for (int k = -2; k <= 2; k++) {
            int idx = base + k;
            if (!wrap && (idx < 0 || idx >= n)) continue;
            int m = ((idx % n) + n) % n;
            float dist = idx - pos;
            float ad = Math.abs(dist);
            float a = Math.max(0f, 1f - ad / 2.0f);
            tp.setAlpha((int) (255 * a * a));
            tp.setTextSize(baseSize * (1f - 0.24f * Math.min(1f, ad)));
            float y = cy + dist * rowH - (tp.ascent() + tp.descent()) / 2f;
            c.drawText(items[m], w / 2f, y, tp);
        }
        float x1 = w * 0.18f;
        float x2 = w * 0.82f;
        c.drawLine(x1, cy - rowH / 2f, x2, cy - rowH / 2f, lp);
        c.drawLine(x1, cy + rowH / 2f, x2, cy + rowH / 2f, lp);
    }

    private void tick() {
        int r = Math.round(pos);
        if (r != lastTick) {
            lastTick = r;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    private float clamp(float v) {
        if (wrap) return v;
        return Math.max(0f, Math.min(items.length - 1f, v));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (anim != null) anim.cancel();
                lastY = e.getY();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                pos = clamp(pos - (e.getY() - lastY) / rowH);
                lastY = e.getY();
                tick();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float vy = 0f;
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    vy = vt.getYVelocity();
                    vt.recycle();
                    vt = null;
                }
                float target = Math.round(clamp(pos - vy / rowH * 0.2f));
                snap(target);
                return true;
            default:
                return true;
        }
    }

    private void snap(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(Math.min(900, 180 + (long) (Math.abs(target - pos) * 45)));
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pos = (Float) a.getAnimatedValue();
                tick();
                invalidate();
            }
        });
        anim.start();
    }
}
