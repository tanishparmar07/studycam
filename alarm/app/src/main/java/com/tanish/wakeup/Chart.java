package com.tanish.wakeup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

final class Chart extends View {
    private double[] vals = new double[0];
    private String[] labs = new String[0];
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint val = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goal = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    Chart(Context c) {
        super(c);
        float sd = c.getResources().getDisplayMetrics().scaledDensity;
        txt.setColor(Ui.SUB);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(sd * 10f);
        txt.setLetterSpacing(0.15f);
        val.setColor(Ui.TXT);
        val.setTextAlign(Paint.Align.CENTER);
        val.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        val.setTextSize(sd * 14f);
        line.setColor(Ui.LINE);
        line.setStrokeWidth(Ui.dp(c, 1));
        goal.setColor(Ui.RED);
        goal.setStyle(Paint.Style.STROKE);
        goal.setStrokeWidth(Ui.dp(c, 1));
        goal.setPathEffect(new DashPathEffect(new float[]{Ui.dp(c, 4), Ui.dp(c, 4)}, 0));
    }

    void set(double[] v, String[] l) {
        vals = v;
        labs = l;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 300), w), Ui.dp(getContext(), 190));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        int n = vals.length;
        float top = Ui.dp(getContext(), 26);
        float bottom = h - Ui.dp(getContext(), 24);
        cv.drawLine(0, bottom, w, bottom, line);
        if (n == 0) return;
        double max = 9;
        for (double v : vals) max = Math.max(max, v);
        float gy = bottom - (float) (8.0 / max) * (bottom - top);
        cv.drawLine(0, gy, w, gy, goal);
        float slot = w / (float) n;
        float bw = Math.min(slot * 0.42f, Ui.dp(getContext(), 30));
        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2f;
            float bh = (float) (vals[i] / max) * (bottom - top);
            if (vals[i] > 0) {
                bar.setColor(i == n - 1 ? Ui.RED : 0xFF3A3834);
                r.set(cx - bw / 2f, bottom - bh, cx + bw / 2f, bottom);
                cv.drawRoundRect(r, 3f, 3f, bar);
                cv.drawText(String.format(java.util.Locale.US, "%.1f", vals[i]), cx, bottom - bh - Ui.dp(getContext(), 6), val);
            }
            cv.drawText(labs[i].toUpperCase(java.util.Locale.US), cx, h - Ui.dp(getContext(), 6), txt);
        }
    }
}
