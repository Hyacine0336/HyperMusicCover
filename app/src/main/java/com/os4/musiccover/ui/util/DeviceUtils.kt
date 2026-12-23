package com.os4.musiccover.ui.util

import android.content.Context
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.os4.musiccover.PadLayout

/**
 * Whether this physical device is a tablet (slate Pad), regardless of current rotation,
 * split-screen, or floating window bounds. Rejects hinge foldables explicitly and measures the
 * full display via [WindowManager.getMaximumWindowMetrics] (public API on minSdk 35+).
 */
fun isTabletDevice(context: Context): Boolean {
    if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)) {
        return false
    }
    val wm = context.getSystemService(WindowManager::class.java)
    val metrics = wm?.maximumWindowMetrics
    if (metrics != null) {
        val b = metrics.bounds
        return PadLayout.isTabletScreen(b.width(), b.height(), metrics.density)
    }
    val dm = context.resources.displayMetrics
    return PadLayout.isTabletScreen(dm.widthPixels, dm.heightPixels, dm.density)
}

@Composable
fun rememberIsTabletDevice(): Boolean {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(context, config) { isTabletDevice(context) }
}
