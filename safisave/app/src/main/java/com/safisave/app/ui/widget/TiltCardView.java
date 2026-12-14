package com.safisave.app.ui.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

/**
 * A card with depth: it tilts in 3D toward the finger (parallax), sinks slightly when pressed,
 * lifts its shadow, and springs back on release. Shadows are tinted with the primary colour
 * on Android 9+ for a soft coloured glow.
 */
public class TiltCardView extends MaterialCardView {
    private static final float MAX_TILT = 7f;
    private final float restZ;

    public TiltCardView(Context context) { this(context, null); }

    public TiltCardView(Context context, AttributeSet attrs) {
        this(context, attrs, com.google.android.material.R.attr.materialCardViewStyle);
    }

    public TiltCardView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float d = getResources().getDisplayMetrics().density;
        restZ = 0f;
        setCameraDistance(9000 * d);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int glow = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFF7C4DFF);
            setOutlineSpotShadowColor(glow);
            setOutlineAmbientShadowColor(glow);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                float nx = (e.getX() / Math.max(1, getWidth())) * 2f - 1f;  // -1..1
                float ny = (e.getY() / Math.max(1, getHeight())) * 2f - 1f;
                nx = Math.max(-1f, Math.min(1f, nx));
                ny = Math.max(-1f, Math.min(1f, ny));
                setPivotX(getWidth() / 2f);
                setPivotY(getHeight() / 2f);
                Springs.to(this, DynamicAnimation.ROTATION_Y, nx * MAX_TILT, SpringForce.STIFFNESS_MEDIUM, 0.6f);
                Springs.to(this, DynamicAnimation.ROTATION_X, -ny * MAX_TILT, SpringForce.STIFFNESS_MEDIUM, 0.6f);
                Springs.scale(this, 0.975f);
                Springs.to(this, DynamicAnimation.TRANSLATION_Z, restZ + 10 * getResources().getDisplayMetrics().density,
                        SpringForce.STIFFNESS_LOW, 0.7f);
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
            default:
                break;
        }
        super.onTouchEvent(e);
        return true; // keep receiving MOVE/UP so the card always springs back
    }

    private void release() {
        Springs.to(this, DynamicAnimation.ROTATION_Y, 0f, SpringForce.STIFFNESS_LOW, 0.45f);
        Springs.to(this, DynamicAnimation.ROTATION_X, 0f, SpringForce.STIFFNESS_LOW, 0.45f);
        Springs.scale(this, 1f);
        Springs.to(this, DynamicAnimation.TRANSLATION_Z, restZ, SpringForce.STIFFNESS_LOW, 0.7f);
    }
}
