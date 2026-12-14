package com.safisave.app.ui;

import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;

/** Haptic feedback with fallbacks for devices older than Android 11. */
public final class Haptics {
    private Haptics() {}

    public static void confirm(View v) {
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
    }

    public static void reject(View v) {
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS);
    }

    public static void tick(View v) {
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 23 ? HapticFeedbackConstants.CONTEXT_CLICK : HapticFeedbackConstants.VIRTUAL_KEY);
    }
}
