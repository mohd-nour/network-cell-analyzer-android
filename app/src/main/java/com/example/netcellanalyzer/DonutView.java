package com.example.netcellanalyzer;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Draws either one ring cut into shares, or one ring per value that fills up like a gauge. */
public class DonutView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float[] values = {};
    private int[] colors = {};
    private boolean gauge;
    private String center = "";
    private float progress = 1;
    private ValueAnimator animator;

    public DonutView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        text.setColor(context.getColor(R.color.text));
    }

    /** Values are fractions of the whole ring and should add up to 1. */
    public void showShares(float[] values, int[] colors, boolean animate) {
        show(values, colors, false, "", animate);
    }

    /** Each value from 0 to 1 fills its own ring, outermost first. */
    public void showGauges(float[] values, int[] colors, String center, boolean animate) {
        show(values, colors, true, center, animate);
    }

    private void show(float[] values, int[] colors, boolean gauge, String center,
                      boolean animate) {
        this.values = values;
        this.colors = colors;
        this.gauge = gauge;
        this.center = center;
        if (animator != null) animator.cancel();
        if (!animate) {
            progress = 1;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(0, 1).setDuration(600);
        animator.setInterpolator(new DecelerateInterpolator(2));
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.end();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        int rings = gauge ? Math.max(1, values.length) : 1;
        float band = size * 0.21f; // same thickness as the original charts
        float gap = rings > 1 ? size * 0.015f : 0;
        if (rings > 1) band = size * 0.3f;
        float width = (band - gap * (rings - 1)) / rings;
        paint.setStrokeWidth(width);
        float angle = -90;
        for (int i = 0; i < rings; i++) {
            float radius = size / 2 - width / 2 - i * (width + gap);
            box.set(cx - radius, cy - radius, cx + radius, cy + radius);
            if (gauge || values.length == 0) {
                paint.setColor(getContext().getColor(R.color.track));
                canvas.drawOval(box, paint);
            }
            if (gauge && i < values.length) {
                paint.setColor(colors[i]);
                canvas.drawArc(box, -90, 360 * values[i] * progress, false, paint);
            }
        }
        if (!gauge) {
            for (int i = 0; i < values.length; i++) {
                float sweep = 360 * values[i] * progress;
                paint.setColor(colors[i]);
                canvas.drawArc(box, angle, sweep, false, paint);
                angle += sweep;
            }
        }
        text.setTextSize(size * 0.15f);
        canvas.drawText(center, cx, cy - (text.ascent() + text.descent()) / 2, text);
    }
}
