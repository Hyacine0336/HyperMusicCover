// Copyright 2025-2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
//
// Adaptive window helpers adapted from compose-miuix-ui/miuix example `utils/AdaptiveUtils.kt`.

package com.os4.musiccover.ui.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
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

/**
 * Whether the current window is wide enough for Miuix's adaptive rail layout.
 * Adapted from compose-miuix-ui/miuix example `AdaptiveUtils.kt` (Apache-2.0).
 */
@Composable
fun rememberIsWideScreen(): Boolean {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    return remember(windowInfo, density) {
        computedStateOf {
            val containerSize = windowInfo.containerSize
            if (containerSize.width <= 0) return@computedStateOf false
            with(density) {
                val widthDp = containerSize.width.toDp()
                val heightDp = containerSize.height.toDp()
                val ratio = heightDp / widthDp
                widthDp >= 840.dp || (widthDp >= 600.dp && ratio < 1.2f)
            }
        }
    }.value
}

/**
 * Whether the Miuix navigation rail should default to expanded (expanded panel at >= 1200dp,
 * collapsed top capsule on narrower wide windows).
 * Adapted from compose-miuix-ui/miuix example `AdaptiveUtils.kt` (Apache-2.0).
 */
@Composable
fun rememberExpandNavigationRail(): Boolean {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    return remember(windowInfo, density) {
        computedStateOf {
            val containerSize = windowInfo.containerSize
            with(density) {
                containerSize.width.toDp() >= 1200.dp
            }
        }
    }.value
}

@Composable
fun isInMultiWindowMode(): Boolean {
    LocalConfiguration.current
    return LocalContext.current.findActivity()?.isInMultiWindowMode == true
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
