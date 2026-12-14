package com.safisave.app.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * An "aurora" mesh gradient: several large soft colour blobs (from the dynamic Material palette)
 * drift on slow Lissajous paths behind the content. Each blob's shader is built once; per frame we
 * only translate the canvas, so it stays cheap.
 */
public class MeshGradientView extends View {
    private static final int BLOBS = 5;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RadialGradient[] shaders = new RadialGradient[BLOBS];
    private final float[] radius = new float[BLOBS];
    private final int[] colors = new int[BLOBS];
    private final float[][] path = {
            {0.15f, 0.10f, 0.23f, 0.17f, 0.0f},
            {0.85f, 0.25f, 0.19f, 0.13f, 1.7f},
            {0.30f, 0.80f, 0.17f, 0.21f, 3.1f},
            {0.75f, 0.70f, 0.13f, 0.23f, 4.4f},
            {0.50f, 0.45f, 0.29f, 0.11f, 5.9f},
    };
    private ValueAnimator clock;
    private float time;
    private int base;
    private float boost = 1f;

    public MeshGradientView(Context context) { this(context, null); }

    public MeshGradientView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        base = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.BLACK);
        int primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFF7C4DFF);
        int tertiary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary, 0xFF00E5FF);
        int secondary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondary, 0xFFFF4081);
        int primaryContainer = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer, primary);
        boolean dark = MaterialColors.isColorLight(base) == false;
        int alpha = dark ? 150 : 110;
        colors[0] = withAlpha(primary, alpha);
        colors[1] = withAlpha(tertiary, alpha - 20);
        colors[2] = withAlpha(secondary, alpha - 30);
        colors[3] = withAlpha(primaryContainer, alpha);
        colors[4] = withAlpha(blend(primary, tertiary), alpha - 50);
    }

    private static int withAlpha(int c, int a) { return Color.argb(Math.max(0, Math.min(255, a)), Color.red(c), Color.green(c), Color.blue(c)); }

    private static int blend(int a, int b) {
        return Color.rgb((Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2);
    }

    /** Briefly speeds up and brightens the drift, e.g. when a download starts. */
    public void pulse() {
        ValueAnimator a = ValueAnimator.ofFloat(1.8f, 1f);
        a.setDuration(1600);
        a.setInterpolator(new SpringInterpolator(0.9, 6));
        a.addUpdateListener(v -> boost = (float) v.getAnimatedValue());
        a.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float m = Math.max(w, h);
        for (int i = 0; i < BLOBS; i++) {
            radius[i] = m * (0.42f + 0.08f * (i % 3));
            shaders[i] = new RadialGradient(0, 0, radius[i],
                    new int[]{colors[i], withAlpha(colors[i], Color.alpha(colors[i]) / 3), Color.TRANSPARENT},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(1000);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator()); // a time base, not a visible tween
        clock.addUpdateListener(a -> {
            time += 0.0045f * boost;
            invalidate();
        });
        clock.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (clock != null) clock.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(base);
        int w = getWidth(), h = getHeight();
        for (int i = 0; i < BLOBS; i++) {
            if (shaders[i] == null) continue;
            float[] p = path[i];
            float x = w * (p[0] + p[2] * (float) Math.sin(time * (1.0 + i * 0.17) + p[4]));
            float y = h * (p[1] + p[3] * (float) Math.cos(time * (0.8 + i * 0.13) + p[4] * 0.7));
            float s = 1f + 0.12f * (float) Math.sin(time * 1.3 + i);
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(s, s);
            paint.setShader(shaders[i]);
            canvas.drawCircle(0, 0, radius[i], paint);
            canvas.restore();
        }
    }
}
