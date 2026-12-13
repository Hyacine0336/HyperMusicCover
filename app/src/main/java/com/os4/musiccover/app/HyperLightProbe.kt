package com.os4.musiccover.app

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.os4.musiccover.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * App-process read-only probe for HyperLight 1.2.5+ SFG API status, used by the settings UI to
 * display whether HyperLight is installed and whether soft/liquid glass is currently active.
 */
internal object HyperLightProbe {

    private const val PACKAGE = "com.kiminonawa.HyperLight"
    private val CALL_URI: Uri = Uri.parse("content://com.kiminonawa.HyperLight.provider.softglass")

    data class Status(
        val installed: Boolean = false,
        val apiAvailable: Boolean = false,
        val softGlassEnabled: Boolean = false,
        val liquidGlassEnabled: Boolean = false,
        val presetId: String = "",
    ) {
        val glassActive: Boolean get() = apiAvailable && (softGlassEnabled || liquidGlassEnabled)
    }

    suspend fun query(context: Context): Status = withContext(Dispatchers.IO) {
        val installed = runCatching {
            context.packageManager.getPackageInfo(PACKAGE, 0)
            true
        }.getOrDefault(false)
        val extras = Bundle().apply {
            putString("client_package", BuildConfig.APPLICATION_ID)
            putString("client_name", "HyperMusicCover")
            putString("client_version", BuildConfig.VERSION_NAME)
            putString("client_process", BuildConfig.APPLICATION_ID)
        }
        val res = runCatching {
            context.contentResolver.call(CALL_URI, "get_snapshot", null, extras)
        }.getOrNull() ?: return@withContext Status(installed = installed)
        Status(
            installed = true,
            apiAvailable = true,
            softGlassEnabled = res.getBoolean("soft_glass_enabled", false),
            liquidGlassEnabled = res.getBoolean("liquid_glass_enabled", false),
            presetId = res.getString("current_preset_id", "").orEmpty(),
        )
    }
}
