package com.tanish.wakeup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class HoldButton extends View {
    interface Done {
        void onDone();
    }

    private final Paint pb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Path clip = new Path();
    private String text;
    private float prog = 0f;
    private ValueAnimator anim;
    private final Done done;
    private boolean holding = false;
    private final long holdMs = 2000;

    HoldButton(Context c, String text, int baseColor, int fillColor, int textColor, Done d) {
        super(c);
        this.text = text;
        this.done = d;
        pb.setColor(baseColor);
        pf.setColor(fillColor);
        pt.setColor(textColor);
        pt.setTextAlign(Paint.Align.CENTER);
        pt.setTypeface(Typeface.DEFAULT_BOLD);
        pt.setTextSize(c.getResources().getDisplayMetrics().scaledDensity * 16f);
    }

    void setText(String s) {
        text = s;
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int dw = Ui.dp(getContext(), 220);
        int dh = Ui.dp(getContext(), 60);
        setMeasuredDimension(resolveSize(dw, wSpec), resolveSize(dh, hSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        rf.set(0, 0, w, h);
        float r = h * 0.28f;
        canvas.drawRoundRect(rf, r, r, pb);
        canvas.save();
        clip.reset();
        clip.addRoundRect(rf, r, r, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawRect(0, 0, w * prog, h, pf);
        canvas.restore();
        float y = h / 2f - (pt.descent() + pt.ascent()) / 2f;
        canvas.drawText(text, w / 2f, y, pt);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                startHold();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getX() < 0 || e.getX() > getWidth() || e.getY() < 0 || e.getY() > getHeight()) {
                    cancelHold();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cancelHold();
                return true;
            default:
                return true;
        }
    }

    private void startHold() {
        if (anim != null) anim.cancel();
        holding = true;
        anim = ValueAnimator.ofFloat(prog, 1f);
        anim.setDuration((long) (holdMs * (1f - prog)) + 1);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                prog = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                holding = false;
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (done != null) done.onDone();
                postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        prog = 0f;
                        invalidate();
                    }
                }, 300);
            }
        });
        anim.start();
    }

    private void cancelHold() {
        if (!holding) return;
        holding = false;
        if (anim != null) anim.cancel();
        ValueAnimator back = ValueAnimator.ofFloat(prog, 0f);
        back.setDuration(200);
        back.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                prog = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        back.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (anim != null) anim.cancel();
    }
}
