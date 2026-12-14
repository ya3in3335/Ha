package com.safisave.app.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.color.MaterialColors;

/**
 * Circular progress ring with a glowing gradient sweep. Progress moves on a spring (never snaps),
 * a bright highlight orbits the arc while downloading, and on success the ring closes and
 * morphs into a check mark that draws itself.
 */
public class ProgressRingView extends View {
    public static final int STATE_PROGRESS = 0;
    public static final int STATE_INDETERMINATE = 1;
    public static final int STATE_SUCCESS = 2;
    public static final int STATE_ERROR = 3;
    public static final int STATE_PAUSED = 4;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Matrix matrix = new Matrix();
    private final Path checkPath = new Path();
    private final Path crossPath = new Path();
    private final Path partial = new Path();
    private SweepGradient gradient;
    private final PathMeasure measure = new PathMeasure();
    private float checkLength, crossLength;

    private float shown;      // displayed progress 0..1 (spring driven)
    private float spin;       // rotation of the highlight / indeterminate arc
    private float markDraw;   // 0..1 check/cross drawing progress
    private int state = STATE_INDETERMINATE;
    private final int cPrimary, cTertiary, cSuccess, cError;
    private final float stroke;
    private ValueAnimator spinner;

    private final SpringAnimation progressSpring;
    private static final FloatPropertyCompat<ProgressRingView> SHOWN = new FloatPropertyCompat<ProgressRingView>("shown") {
        @Override public float getValue(ProgressRingView v) { return v.shown * 1000f; }
        @Override public void setValue(ProgressRingView v, float value) { v.shown = value / 1000f; v.invalidate(); }
    };

    public ProgressRingView(Context context) { this(context, null); }

    public ProgressRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;
        stroke = 5 * d;
        cPrimary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFF8C7CFF);
        cTertiary = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary, 0xFF4DE1FF);
        cSuccess = 0xFF3DDC97;
        cError = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError, 0xFFFF5370);
        int surface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.WHITE);

        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(stroke);
        track.setColor(Color.argb(38, Color.red(surface), Color.green(surface), Color.blue(surface)));

        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setStrokeWidth(stroke);

        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeWidth(stroke * 2.6f);
        glow.setMaskFilter(new BlurMaskFilter(stroke * 1.8f, BlurMaskFilter.Blur.NORMAL));
        setLayerType(LAYER_TYPE_SOFTWARE, null); // BlurMaskFilter needs a software layer (small view)

        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeCap(Paint.Cap.ROUND);
        mark.setStrokeJoin(Paint.Join.ROUND);
        mark.setStrokeWidth(stroke * 1.1f);

        progressSpring = new SpringAnimation(this, SHOWN);
        progressSpring.setSpring(new SpringForce().setStiffness(120f).setDampingRatio(0.85f));
        progressSpring.setMinimumVisibleChange(1f);
    }

    public void setProgress(float fraction) {
        if (fraction < 0) { setState(STATE_INDETERMINATE); return; }
        if (state != STATE_PROGRESS) setState(STATE_PROGRESS);
        progressSpring.animateToFinalPosition(Math.max(0f, Math.min(1f, fraction)) * 1000f);
    }

    /** Jump without animation (used when a recycled card is bound to another job). */
    public void snapTo(float fraction) {
        progressSpring.cancel();
        shown = Math.max(0f, fraction);
        invalidate();
    }

    public int getState() { return state; }

    public void setState(int newState) {
        if (state == newState) return;
        state = newState;
        if (newState == STATE_SUCCESS || newState == STATE_ERROR) {
            progressSpring.animateToFinalPosition(1000f);
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setStartDelay(220);
            a.setDuration(620);
            a.setInterpolator(new SpringInterpolator(0.8, 9));
            a.addUpdateListener(v -> { markDraw = (float) v.getAnimatedValue(); invalidate(); });
            a.start();
        } else {
            markDraw = 0f;
        }
        invalidate();
    }

    /** Shows the final state immediately (no animation), e.g. for history items. */
    public void showDone(boolean success) {
        state = success ? STATE_SUCCESS : STATE_ERROR;
        progressSpring.cancel();
        shown = 1f;
        markDraw = 1f;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        spinner = ValueAnimator.ofFloat(0f, 360f);
        spinner.setDuration(1400);
        spinner.setRepeatCount(ValueAnimator.INFINITE);
        spinner.setInterpolator(new LinearInterpolator()); // continuous rotation
        spinner.addUpdateListener(a -> {
            spin = (float) a.getAnimatedValue();
            if (state == STATE_PROGRESS || state == STATE_INDETERMINATE) invalidate();
        });
        spinner.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (spinner != null) spinner.cancel();
        progressSpring.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float pad = stroke * 2.2f;
        float size = Math.min(w, h);
        float l = (w - size) / 2f + pad, t = (h - size) / 2f + pad;
        bounds.set(l, t, l + size - 2 * pad, t + size - 2 * pad);
        gradient = new SweepGradient(bounds.centerX(), bounds.centerY(),
                new int[]{cPrimary, cTertiary, cPrimary}, new float[]{0f, 0.5f, 1f});
        float cx = bounds.centerX(), cy = bounds.centerY(), r = bounds.width() / 2f;
        checkPath.reset();
        checkPath.moveTo(cx - r * 0.42f, cy + r * 0.02f);
        checkPath.lineTo(cx - r * 0.12f, cy + r * 0.32f);
        checkPath.lineTo(cx + r * 0.45f, cy - r * 0.30f);
        crossPath.reset();
        crossPath.moveTo(cx - r * 0.3f, cy - r * 0.3f);
        crossPath.lineTo(cx + r * 0.3f, cy + r * 0.3f);
        crossPath.moveTo(cx + r * 0.3f, cy - r * 0.3f);
        crossPath.lineTo(cx - r * 0.3f, cy + r * 0.3f);
        checkLength = totalLength(checkPath);
        crossLength = totalLength(crossPath);
    }

    private float totalLength(Path p) {
        measure.setPath(p, false);
        float total = 0;
        do { total += measure.getLength(); } while (measure.nextContour());
        return total;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (gradient == null) return;
        canvas.drawOval(bounds, track);
        float cx = bounds.centerX(), cy = bounds.centerY();

        if (state == STATE_INDETERMINATE) {
            matrix.setRotate(spin, cx, cy);
            gradient.setLocalMatrix(matrix);
            arc.setShader(gradient);
            glow.setShader(gradient);
            glow.setAlpha(110);
            float sweep = 70 + 50 * (float) Math.sin(Math.toRadians(spin * 2));
            canvas.drawArc(bounds, spin - 90, sweep, false, glow);
            canvas.drawArc(bounds, spin - 90, sweep, false, arc);
            return;
        }

        int solid = state == STATE_SUCCESS ? cSuccess : state == STATE_ERROR ? cError : 0;
        if (solid != 0) {
            arc.setShader(null);
            glow.setShader(null);
            arc.setColor(solid);
            glow.setColor(solid);
        } else {
            // The gradient slowly rotates so a bright band sweeps along the arc.
            matrix.setRotate(state == STATE_PAUSED ? -90 : spin - 90, cx, cy);
            gradient.setLocalMatrix(matrix);
            arc.setShader(gradient);
            glow.setShader(gradient);
        }
        float sweep = 360f * shown;
        if (sweep > 0.5f) {
            glow.setAlpha(state == STATE_PAUSED ? 40 : 120);
            arc.setAlpha(state == STATE_PAUSED ? 140 : 255);
            canvas.drawArc(bounds, -90, sweep, false, glow);
            canvas.drawArc(bounds, -90, sweep, false, arc);
        }

        if (markDraw > 0f && (state == STATE_SUCCESS || state == STATE_ERROR)) {
            Path src = state == STATE_SUCCESS ? checkPath : crossPath;
            mark.setColor(solid);
            partial.reset();
            float remaining = (state == STATE_SUCCESS ? checkLength : crossLength) * Math.min(1f, markDraw);
            measure.setPath(src, false);
            do {
                float len = measure.getLength();
                measure.getSegment(0, Math.min(len, remaining), partial, true);
                remaining -= len;
            } while (remaining > 0 && measure.nextContour());
            canvas.drawPath(partial, mark);
        }
    }
}
