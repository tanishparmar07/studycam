package com.tanish.wakeup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class Chart extends View {
    private double[] vals = new double[0];
    private String[] labs = new String[0];
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    Chart(Context c) {
        super(c);
        bar.setColor(Ui.RED);
        txt.setColor(Ui.SUB);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(c.getResources().getDisplayMetrics().scaledDensity * 11f);
        line.setColor(0xFF333333);
        line.setStrokeWidth(2f);
    }

    void set(double[] v, String[] l) {
        vals = v;
        labs = l;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Ui.dp(getContext(), 300), w), Ui.dp(getContext(), 170));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        int n = vals.length;
        float top = Ui.dp(getContext(), 18);
        float bottom = h - Ui.dp(getContext(), 22);
        cv.drawLine(0, bottom, w, bottom, line);
        if (n == 0) {
            txt.setTextAlign(Paint.Align.CENTER);
            cv.drawText("No sleep data yet", w / 2f, h / 2f, txt);
            return;
        }
        double max = 8;
        for (double v : vals) max = Math.max(max, v);
        float slot = w / (float) n;
        float bw = slot * 0.55f;
        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2f;
            float bh = (float) (vals[i] / max) * (bottom - top);
            if (vals[i] > 0) {
                r.set(cx - bw / 2f, bottom - bh, cx + bw / 2f, bottom);
                cv.drawRoundRect(r, 6f, 6f, bar);
                cv.drawText(String.format(java.util.Locale.US, "%.1f", vals[i]), cx, bottom - bh - 6f, txt);
            }
            cv.drawText(labs[i], cx, h - 6f, txt);
        }
    }
}
