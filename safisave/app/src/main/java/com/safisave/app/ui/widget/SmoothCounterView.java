package com.safisave.app.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Choreographer;

import androidx.annotation.Nullable;

import com.google.android.material.textview.MaterialTextView;

/**
 * A number that glides toward its target every frame (critically damped smoothing) instead of
 * snapping, e.g. download speed and ETA.
 */
public class SmoothCounterView extends MaterialTextView implements Choreographer.FrameCallback {
    public interface Formatter { String format(double value); }

    private double value = Double.NaN;
    private double target;
    private Formatter formatter = v -> String.valueOf(Math.round(v));
    private boolean running;
    private long lastFrame;

    public SmoothCounterView(Context context) { super(context); }
    public SmoothCounterView(Context context, @Nullable AttributeSet attrs) { super(context, attrs); }

    public void setFormatter(Formatter f) { formatter = f; }

    public void setTarget(double t) {
        target = t;
        if (Double.isNaN(value)) { value = t; setText(formatter.format(value)); return; }
        if (!running && isAttachedToWindow()) {
            running = true;
            lastFrame = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    /** Jump without animation, e.g. when a recycled row is rebound. */
    public void reset(double t) {
        value = t;
        target = t;
        setText(formatter.format(t));
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        double dt = lastFrame == 0 ? 0.016 : Math.min(0.05, (frameTimeNanos - lastFrame) / 1e9);
        lastFrame = frameTimeNanos;
        double k = 1 - Math.exp(-dt * 7.0);
        value += (target - value) * k;
        if (Math.abs(target - value) < Math.max(0.5, Math.abs(target) * 0.002)) value = target;
        setText(formatter.format(value));
        if (value != target && isAttachedToWindow()) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            running = false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this);
        running = false;
        super.onDetachedFromWindow();
    }
}
