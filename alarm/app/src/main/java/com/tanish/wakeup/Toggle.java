package com.tanish.wakeup;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.View;

final class Toggle extends View {
    interface Change {
        void on(boolean checked);
    }

    private boolean checked;
    private float t;
    private final Change cb;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final ArgbEvaluator ev = new ArgbEvaluator();
    private ValueAnimator va;

    Toggle(Context c, boolean checked, Change cb) {
        super(c);
        this.checked = checked;
        this.t = checked ? 1f : 0f;
        this.cb = cb;
        setClickable(true);
        setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flip();
            }
        });
    }

    private void flip() {
        checked = !checked;
        animateTo(checked ? 1f : 0f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (cb != null) cb.on(checked);
    }

    private void animateTo(float target) {
        if (va != null) va.cancel();
        va = ValueAnimator.ofFloat(t, target);
        va.setDuration(180);
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        va.start();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(Ui.dp(getContext(), 54), Ui.dp(getContext(), 30));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float sw = Ui.dp(getContext(), 1.5f);
        r.set(sw, sw, w - sw, h - sw);
        int track = (Integer) ev.evaluate(t, 0xFF151515, Ui.RED);
        int stroke = (Integer) ev.evaluate(t, 0xFF3A3A3A, Ui.RED);
        p.setStyle(Paint.Style.FILL);
        p.setColor(track);
        c.drawRoundRect(r, h / 2f, h / 2f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setColor(stroke);
        c.drawRoundRect(r, h / 2f, h / 2f, p);
        float kr = h / 2f - Ui.dp(getContext(), 5);
        float cx = h / 2f + (w - h) * t;
        p.setStyle(Paint.Style.FILL);
        p.setColor((Integer) ev.evaluate(t, 0xFF6A6863, 0xFFFFFFFF));
        c.drawCircle(cx, h / 2f, kr, p);
    }
}
