package com.metrolist.shared.ui.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Volatile
private var cachedTier: GlassTier? = null

@Composable
internal actual fun rememberDeviceGlassTier(): GlassTier {
    val context = LocalContext.current
    return remember { cachedTier ?: detectGlassTier(context.applicationContext).also { cachedTier = it } }
}

// RenderEffect blur needs API 31; the refraction shader needs RuntimeShader from API 33.
private fun detectGlassTier(context: Context): GlassTier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return GlassTier.STATIC
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return GlassTier.LIGHT
    val activityManager = context.getSystemService(ActivityManager::class.java)
    val weak =
        activityManager == null ||
            activityManager.isLowRamDevice ||
            activityManager.memoryClass < 192 ||
            Runtime.getRuntime().availableProcessors() < 6
    return if (weak) GlassTier.LIGHT else GlassTier.FULL
}
