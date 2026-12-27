package com.renzo.without;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class CrownMarkView extends View {
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint metal = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint facet = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint jewel = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path crown = new Path();
        private final Path upperRim = new Path();
        private final Path facetPath = new Path();
        private ValueAnimator rimAnimator;
        private float glintProgress;

        private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

        CrownMarkView(Context context) {
            super(context);
            halo.setStyle(Paint.Style.FILL);
            metal.setStyle(Paint.Style.FILL);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeJoin(Paint.Join.ROUND);
            rim.setStrokeCap(Paint.Cap.ROUND);
            facet.setStyle(Paint.Style.FILL);
            band.setStyle(Paint.Style.FILL);
            jewel.setStyle(Paint.Style.FILL);
            glint.setStyle(Paint.Style.FILL);
            setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (rimAnimator != null) rimAnimator.cancel();
            rimAnimator = ValueAnimator.ofFloat(0f, 1f);
            rimAnimator.setDuration(4000L);
            rimAnimator.setRepeatCount(ValueAnimator.INFINITE);
            rimAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
            rimAnimator.addUpdateListener(value -> {
                glintProgress = (Float) value.getAnimatedValue();
                invalidate();
            });
            rimAnimator.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (rimAnimator != null) {
                rimAnimator.cancel();
                rimAnimator = null;
            }
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0f || h <= 0f) return;

            halo.setShader(new RadialGradient(w * 0.5f, h * 0.58f, h * 0.92f,
                    new int[]{0x665E461B, 0x283D2C0A, 0x003D2C0A},
                    null, Shader.TileMode.CLAMP));
            canvas.drawCircle(w * 0.5f, h * 0.56f, h * 0.92f, halo);

            crown.reset();
            crown.moveTo(w * 0.08f, h * 0.30f);
            crown.quadTo(w * 0.095f, h * 0.18f, w * 0.13f, h * 0.12f);
            crown.quadTo(w * 0.18f, h * 0.28f, w * 0.23f, h * 0.38f);
            crown.quadTo(w * 0.28f, h * 0.45f, w * 0.31f, h * 0.12f);
            crown.quadTo(w * 0.34f, h * 0.04f, w * 0.38f, h * 0.16f);
            crown.quadTo(w * 0.43f, h * 0.36f, w * 0.50f, h * 0.43f);
            crown.quadTo(w * 0.57f, h * 0.36f, w * 0.62f, h * 0.16f);
            crown.quadTo(w * 0.66f, h * 0.04f, w * 0.69f, h * 0.12f);
            crown.quadTo(w * 0.72f, h * 0.45f, w * 0.77f, h * 0.38f);
            crown.quadTo(w * 0.82f, h * 0.28f, w * 0.87f, h * 0.12f);
            crown.quadTo(w * 0.905f, h * 0.18f, w * 0.92f, h * 0.30f);
            crown.lineTo(w * 0.83f, h * 0.79f);
            crown.quadTo(w * 0.50f, h * 0.96f, w * 0.17f, h * 0.79f);
            crown.close();

            metal.setShader(new LinearGradient(0, h * 0.05f, 0, h * 0.96f,
                    new int[]{0xFFFFF3C4, 0xFFF5D061, 0xFFD4AF37, 0xFF8A6314, 0xFF3D2C0A},
                    new float[]{0f, 0.22f, 0.52f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            metal.setShadowLayer(dp(2.4f), 0, dp(1.2f), 0xAA3D2C0A);
            canvas.drawPath(crown, metal);
            metal.clearShadowLayer();

            rim.setStrokeWidth(dp(1.05f));
            rim.setShader(new LinearGradient(0, 0, w, h,
                    new int[]{0xFFF5D061, 0xFFFFF3C4, 0xFFD4AF37},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(crown, rim);

            facetPath.reset();
            facetPath.moveTo(w * 0.12f, h * 0.20f);
            facetPath.quadTo(w * 0.23f, h * 0.38f, w * 0.31f, h * 0.18f);
            facetPath.quadTo(w * 0.39f, h * 0.52f, w * 0.50f, h * 0.48f);
            facetPath.quadTo(w * 0.61f, h * 0.52f, w * 0.69f, h * 0.18f);
            facetPath.quadTo(w * 0.77f, h * 0.38f, w * 0.88f, h * 0.20f);
            facetPath.lineTo(w * 0.79f, h * 0.68f);
            facetPath.quadTo(w * 0.50f, h * 0.83f, w * 0.21f, h * 0.68f);
            facetPath.close();
            facet.setShader(new LinearGradient(0, h * 0.12f, w, h * 0.76f,
                    new int[]{0x55FFFFFF, 0x08FFFFFF, 0x0040300B},
                    null, Shader.TileMode.CLAMP));
            canvas.drawPath(facetPath, facet);

            band.setShader(new LinearGradient(0, h * 0.72f, 0, h * 0.96f,
                    new int[]{0xFFFFF3C4, 0xFFE5BC55, 0xFF8A6314},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(w * 0.16f, h * 0.72f, w * 0.84f, h * 0.92f,
                    dp(3), dp(3), band);
            rim.setShader(null);
            rim.setColor(0xFFFFE19A);
            rim.setStrokeWidth(dp(0.75f));
            canvas.drawRoundRect(w * 0.16f, h * 0.72f, w * 0.84f, h * 0.92f,
                    dp(3), dp(3), rim);
            rim.setColor(0x995A3D10);
            canvas.drawLine(w * 0.24f, h * 0.80f, w * 0.76f, h * 0.80f, rim);
            canvas.drawLine(w * 0.29f, h * 0.87f, w * 0.71f, h * 0.87f, rim);

            float[] tips = {0.13f, 0.31f, 0.50f, 0.69f, 0.87f};
            for (float tip : tips) {
                jewel.setShader(new RadialGradient(w * tip, h * 0.13f, dp(3.5f),
                        new int[]{0xFFFFF3C4, 0xFFF5D061, 0xFF8A6314},
                        null, Shader.TileMode.CLAMP));
                canvas.drawCircle(w * tip, h * (tip == 0.50f ? 0.43f : 0.12f),
                        dp(2.4f), jewel);
            }
            jewel.setShader(null);
            canvas.drawCircle(w * 0.50f, h * 0.82f, dp(1.8f), jewel);

            upperRim.reset();
            upperRim.moveTo(w * 0.08f, h * 0.30f);
            upperRim.quadTo(w * 0.095f, h * 0.18f, w * 0.13f, h * 0.12f);
            upperRim.quadTo(w * 0.18f, h * 0.28f, w * 0.23f, h * 0.38f);
            upperRim.quadTo(w * 0.28f, h * 0.45f, w * 0.31f, h * 0.12f);
            upperRim.quadTo(w * 0.34f, h * 0.04f, w * 0.38f, h * 0.16f);
            upperRim.quadTo(w * 0.43f, h * 0.36f, w * 0.50f, h * 0.43f);
            upperRim.quadTo(w * 0.57f, h * 0.36f, w * 0.62f, h * 0.16f);
            upperRim.quadTo(w * 0.66f, h * 0.04f, w * 0.69f, h * 0.12f);
            upperRim.quadTo(w * 0.72f, h * 0.45f, w * 0.77f, h * 0.38f);
            upperRim.quadTo(w * 0.82f, h * 0.28f, w * 0.87f, h * 0.12f);
            upperRim.quadTo(w * 0.905f, h * 0.18f, w * 0.92f, h * 0.30f);

            PathMeasure pathMeasure = new PathMeasure(upperRim, false);
            float[] position = new float[2];
            float[] tangent = new float[2];
            float pulse = (float) Math.sin(glintProgress * Math.PI);
            if (pathMeasure.getLength() > 0f
                    && pathMeasure.getPosTan(pathMeasure.getLength() * glintProgress,
                    position, tangent)) {
                glint.setShader(new RadialGradient(position[0], position[1], dp(8),
                        new int[]{0xCCFFF3C4, 0x66F5D061, 0x00D4AF37},
                        null, Shader.TileMode.CLAMP));
                glint.setAlpha((int) (220f * pulse));
                canvas.drawCircle(position[0], position[1], dp(8), glint);
                rim.setShader(null);
                rim.setColor(0xCCFFF3C4);
                rim.setStrokeWidth(dp(1.5f));
                canvas.drawCircle(position[0], position[1], dp(1.35f), rim);
            }
        }
    }
