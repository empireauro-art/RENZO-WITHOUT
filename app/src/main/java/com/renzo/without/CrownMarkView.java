package com.renzo.without;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

public final class CrownMarkView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint active = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint node = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path diamond = new Path();
    private final RectF orbit = new RectF();
    private ValueAnimator animator;
    private float sweepAngle;

    public CrownMarkView(Context context) {
        super(context);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        active.setStyle(Paint.Style.STROKE);
        active.setStrokeCap(Paint.Cap.ROUND);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);
        core.setStyle(Paint.Style.FILL);
        node.setStyle(Paint.Style.FILL);
        setContentDescription("RENZO PRIME orbital telemetry emblem");
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 360f);
        animator.setDuration(3600L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> {
            sweepAngle = (Float) value.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator.removeAllUpdateListeners();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        if (size <= 0f) return;
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float r = size * 0.43f;
        orbit.set(cx - r, cy - r, cx + r, cy + r);

        ring.setStrokeWidth(dp(1.1f));
        ring.setColor(0x66506B91);
        canvas.drawCircle(cx, cy, r, ring);
        ring.setColor(0x443D5A7E);
        canvas.drawCircle(cx, cy, r * 0.72f, ring);
        ring.setColor(0x334D6A90);
        canvas.drawCircle(cx, cy, r * 0.47f, ring);

        active.setStrokeWidth(dp(1.7f));
        active.setColor(0x9900F0FF);
        canvas.drawArc(orbit, 206f, 78f, false, active);
        canvas.drawArc(orbit, 18f, 38f, false, active);
        active.setStrokeWidth(dp(2.2f));
        active.setColor(0xCC00F0FF);
        canvas.drawArc(orbit, sweepAngle - 38f, 38f, false, active);

        float inner = r * 0.76f;
        float radians = (float) Math.toRadians(sweepAngle);
        float sx = cx + (float) Math.cos(radians) * inner;
        float sy = cy + (float) Math.sin(radians) * inner;
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(0x5500F0FF);
        canvas.drawCircle(sx, sy, dp(4.5f), glow);

        tick.setStrokeWidth(dp(1.4f));
        tick.setColor(0xFF00F0FF);
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90f);
            float x1 = cx + (float) Math.cos(a) * (r + dp(1));
            float y1 = cy + (float) Math.sin(a) * (r + dp(1));
            float x2 = cx + (float) Math.cos(a) * (r + dp(5));
            float y2 = cy + (float) Math.sin(a) * (r + dp(5));
            canvas.drawLine(x1, y1, x2, y2, tick);
        }

        diamond.reset();
        float d = r * 0.34f;
        diamond.moveTo(cx, cy - d);
        diamond.lineTo(cx + d, cy);
        diamond.lineTo(cx, cy + d);
        diamond.lineTo(cx - d, cy);
        diamond.close();
        core.setShader(new LinearGradient(cx - d, cy - d, cx + d, cy + d,
                new int[]{0xFF00F0FF, 0xFFE0F7FA, 0xFF00AFC7},
                null, Shader.TileMode.CLAMP));
        canvas.drawPath(diamond, core);
        core.setShader(null);

        node.setColor(0xFF00E676);
        canvas.drawCircle(cx, cy, dp(4), node);
        node.setColor(0xFFFFFFFF);
        canvas.drawCircle(cx, cy, dp(1.65f), node);

        node.setColor(0xFF00F0FF);
        canvas.drawCircle(cx + r * 0.72f, cy - r * 0.48f, dp(1.8f), node);
        node.setColor(0xFF8D7BFF);
        canvas.drawCircle(cx - r * 0.74f, cy + r * 0.42f, dp(1.6f), node);
    }
}
