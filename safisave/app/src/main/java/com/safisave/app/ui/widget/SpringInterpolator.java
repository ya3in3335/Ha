package com.safisave.app.ui.widget;

import android.animation.TimeInterpolator;

/**
 * Closed-form damped spring, usable wherever an Interpolator is expected (fragment transitions,
 * ViewPropertyAnimator). Under-damped by default so motion settles with a soft overshoot.
 */
public class SpringInterpolator implements TimeInterpolator, android.view.animation.Interpolator {
    private final double damping;   // ratio, < 1 overshoots
    private final double stiffness; // angular frequency in "durations"

    public SpringInterpolator() { this(0.72, 11.0); }

    public SpringInterpolator(double dampingRatio, double omega) {
        this.damping = dampingRatio;
        this.stiffness = omega;
    }

    @Override
    public float getInterpolation(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double w = stiffness;
        double z = damping;
        double wd = w * Math.sqrt(1 - z * z);
        double env = Math.exp(-z * w * t);
        double v = 1 - env * (Math.cos(wd * t) + (z * w / wd) * Math.sin(wd * t));
        return (float) v;
    }
}
