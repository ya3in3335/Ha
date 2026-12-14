package com.safisave.app.ui.widget;

import android.view.View;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Small helpers around androidx SpringAnimation: physical motion, never linear tweens. */
public final class Springs {
    private Springs() {}

    public static SpringAnimation to(View v, DynamicAnimation.ViewProperty prop, float target, float stiffness, float damping) {
        int key = keyFor(prop);
        Object tag = v.getTag(key);
        SpringAnimation anim;
        if (tag instanceof SpringAnimation) {
            anim = (SpringAnimation) tag;
        } else {
            anim = new SpringAnimation(v, prop);
            anim.setSpring(new SpringForce());
            v.setTag(key, anim);
        }
        anim.getSpring().setStiffness(stiffness).setDampingRatio(damping);
        anim.animateToFinalPosition(target);
        return anim;
    }

    public static void scale(View v, float target) {
        to(v, DynamicAnimation.SCALE_X, target, SpringForce.STIFFNESS_MEDIUM, 0.55f);
        to(v, DynamicAnimation.SCALE_Y, target, SpringForce.STIFFNESS_MEDIUM, 0.55f);
    }

    /** Pops a view in from below with a spring; used for list items and sections. */
    public static void enter(View v, long delayMs) {
        v.setAlpha(0f);
        v.setTranslationY(v.getResources().getDisplayMetrics().density * 36);
        v.setScaleX(0.96f);
        v.setScaleY(0.96f);
        v.postDelayed(() -> {
            to(v, DynamicAnimation.ALPHA, 1f, SpringForce.STIFFNESS_LOW, 1f);
            to(v, DynamicAnimation.TRANSLATION_Y, 0f, SpringForce.STIFFNESS_LOW, 0.62f);
            scale(v, 1f);
        }, delayMs);
    }

    private static int keyFor(DynamicAnimation.ViewProperty p) {
        if (p == DynamicAnimation.SCALE_X) return com.safisave.app.R.id.spring_scale_x;
        if (p == DynamicAnimation.SCALE_Y) return com.safisave.app.R.id.spring_scale_y;
        if (p == DynamicAnimation.ROTATION_X) return com.safisave.app.R.id.spring_rotation_x;
        if (p == DynamicAnimation.ROTATION_Y) return com.safisave.app.R.id.spring_rotation_y;
        if (p == DynamicAnimation.TRANSLATION_Y) return com.safisave.app.R.id.spring_translation_y;
        if (p == DynamicAnimation.TRANSLATION_Z) return com.safisave.app.R.id.spring_translation_z;
        if (p == DynamicAnimation.ALPHA) return com.safisave.app.R.id.spring_alpha;
        return com.safisave.app.R.id.spring_other;
    }
}
