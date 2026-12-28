package com.renzo.without;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Dark cyber-radar backdrop drawn directly into the root and splash surfaces. */
final class CyberRadarBackgroundDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int alpha = 255;
    private ColorFilter colorFilter;

    CyberRadarBackgroundDrawable(float density) {
        this.density = Math.max(1f, density);
    }

    private float dp(float value) {
        return value * density;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float width = bounds.width();
        float height = bounds.height();
        if (width <= 0f || height <= 0f) return;

        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);

        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(alpha);
        paint.setColorFilter(colorFilter);
        paint.setShader(new LinearGradient(0f, 0f, 0f, height,
                new int[]{0xFF03060C, 0xFF071224, 0xFF03060C},
                new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, width, height, paint);

        paint.setShader(new RadialGradient(width * 0.52f, dp(60f), dp(300f),
                new int[]{0x1A00F0FF, 0x0B00F0FF, 0x0000F0FF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, width, height, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(0.7f, dp(0.65f)));
        paint.setColor(0x25173558);
        float grid = dp(24f);
        for (float x = 0f; x <= width; x += grid) {
            canvas.drawLine(x, 0f, x, height, paint);
        }
        for (float y = 0f; y <= height; y += grid) {
            canvas.drawLine(0f, y, width, y, paint);
        }

        paint.setStrokeWidth(dp(1f));
        paint.setColor(0x331B426A);
        float centreX = width * 0.90f;
        float centreY = dp(70f);
        canvas.drawCircle(centreX, centreY, dp(72f), paint);
        canvas.drawCircle(centreX, centreY, dp(98f), paint);
        canvas.drawCircle(centreX, centreY, dp(124f), paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x440D223D);
        float dotGap = dp(8f);
        for (float y = dp(8f); y < height; y += dotGap) {
            for (float x = dp(8f); x < width; x += dotGap) {
                canvas.drawCircle(x, y, dp(0.55f), paint);
            }
        }

        paint.setColorFilter(null);
        paint.setShader(null);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int value) {
        alpha = Math.max(0, Math.min(255, value));
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        colorFilter = filter;
        invalidateSelf();
    }

    @SuppressWarnings("deprecation")
    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
