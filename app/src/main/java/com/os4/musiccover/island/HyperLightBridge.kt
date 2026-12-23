package com.os4.musiccover.island

import android.content.Context
import android.view.View
import android.widget.ImageView
import com.os4.musiccover.BuildConfig
import com.os4.musiccover.Gen
import com.os4.musiccover.Xp
import java.util.WeakHashMap

/**
 * Bridges HyperLight 1.2.5+ SFG API ([HyperLightSoftGlassClient]) into the lock screen super
 * islands and shortcut discs. Keeps a single process-wide client, pushes live snapshot changes
 * back into [MiniPlayerRuntime], and ensures every managed View is tagged with 0x484C5347 so
 * HyperLight's own hooks exit early without double-tuning.
 */
internal object HyperLightBridge {

    @Volatile private var client: HyperLightSoftGlassClient? = null
    @Volatile private var enabled = false
    private val ownerCallbacks = LinkedHashMap<String, () -> Unit>()

    /** Reusable 42-slot scratch arrays on the main thread (zero allocations per frame). */
    private val dressBuf = FloatArray(HyperLightSoftGlassClient.GLASS_PARAMS_SIZE)
    private val aodBuf = FloatArray(HyperLightSoftGlassClient.GLASS_PARAMS_SIZE)

    /** Scratch for the AOD frame's blend colours, grown once to the longest the OEM hands over. */
    private var aodBlendBuf = IntArray(0)

    /** Layout listeners attached to views whose size was 0 at dress time or changes dynamically. */
    private val layoutListeners = WeakHashMap<View, View.OnLayoutChangeListener>()

    /**
     * The views HyperLight is dressing right now. [applyAodFrame] leaves every other view to the
     * system material: it runs over all dressed views, including ones that fell back to
     * [IslandMaterial.replay], and taking one over mid-dim would leave it half-managed.
     */
    private val managed = java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    /** Starts or stops the HyperLight SFG client according to the user's switch. */
    fun syncEnabled(context: Context, wantEnabled: Boolean, onChanged: () -> Unit) {
        setOwnerEnabled("default", context, wantEnabled, onChanged)
    }

    /**
     * Tracks per-owner HyperLight interest so multiple callers ([MiniPlayerRuntime] and
     * [CornerShortcuts]) never overwrite each other's snapshot callback or prematurely stop the
     * shared client.
     */
    fun setOwnerEnabled(
        owner: String,
        context: Context,
        wantEnabled: Boolean,
        onChanged: (() -> Unit)? = null,
    ) {
        val anyWanted: Boolean
        synchronized(this) {
            if (wantEnabled) {
                ownerCallbacks[owner] = onChanged ?: {}
            } else {
                ownerCallbacks.remove(owner)
            }
            anyWanted = ownerCallbacks.isNotEmpty()
        }
        enabled = anyWanted
        if (!anyWanted) {
            stopClient()
            return
        }
        val appCtx = context.applicationContext ?: context
        synchronized(this) {
            if (client != null) return
            val created = runCatching {
                HyperLightSoftGlassClient(
                    appCtx,
                    BuildConfig.APPLICATION_ID,
                    "HyperMusicCover",
                    BuildConfig.VERSION_NAME,
                ) { snap ->
                    Xp.log("MCMini: HyperLight SFG snapshot rev=${snap.revision} avail=${snap.available} " +
                        "soft=${snap.softGlassEnabled} liquid=${snap.liquidGlassEnabled} " +
                        "unify=${snap.unifyEnabled} preset=${snap.currentPresetId}")
                    val copy = synchronized(this) { ownerCallbacks.values.toList() }
                    for (cb in copy) {
                        runCatching { cb() }
                    }
                }
            }.onFailure {
                Xp.w("MCMini: HyperLight init failed: $it")
            }.getOrNull() ?: return
            client = created
            runCatching { created.start() }.onFailure {
                Xp.w("MCMini: HyperLight start failed: $it")
                client = null
            }
        }
    }

    private fun stopClient() {
        val c = client
        client = null
        if (c != null) {
            runCatching { c.stop() }
        }
    }

    /** True when user opted in AND HyperLight 1.2.5+ SFG API reports soft glass active. */
    fun isActive(): Boolean {
        if (!enabled) return false
        val s = client?.snapshot ?: return false
        return s.available && s.softGlassEnabled
    }

    fun revision(): Long = client?.snapshot?.revision ?: -1L

    fun presetTag(): String {
        val s = client?.snapshot ?: return "none"
        val mode = when {
            s.liquidGlassEnabled && s.softGlassEnabled -> "liquid+soft"
            s.liquidGlassEnabled -> "liquid"
            s.softGlassEnabled -> "soft"
            else -> "off"
        }
        return if (s.currentPresetId.isNotEmpty()) "$mode/${s.currentPresetId}" else mode
    }

    /**
     * Applies HyperLight SFG soft glass parameters to a lock screen island [view] and tunes its
     * blur [container] radius. Returns true when HyperLight took over dressing; returns false when
     * HyperLight is unavailable or disabled so the caller can fall back to [IslandMaterial.replay].
     */
    fun applyIsland(
        view: ImageView,
        container: View?,
        rawGlassParams: FloatArray?,
        rawBlendColors: IntArray?,
        baseSmallBlur: Int,
        baseBigBlur: Int,
        baseBgBlur: Int,
        dozeAmount: Float,
        isLightWallpaper: Boolean,
        fullAod: Boolean,
    ): Boolean {
        val c = client ?: return false
        val s = c.snapshot
        if (!enabled || !s.available || !s.softGlassEnabled) {
            return false
        }
        val scene = if (fullAod && dozeAmount >= 0.99f) {
            HyperLightSoftGlassClient.Scene.AOD
        } else {
            HyperLightSoftGlassClient.Scene.LOCKSCREEN
        }
        c.tuneInto(
            rawGlassParams,
            dressBuf,
            scene,
            HyperLightSoftGlassClient.Tint.NOTIFICATION,
            dozeAmount,
            isLightWallpaper,
            true,
        )
        val blurPair = c.tuneGlassBlurRadius(baseSmallBlur, baseBigBlur)
        val bgBlur = c.tuneBackgroundBlurRadius(baseBgBlur)
        val blend = rawBlendColors?.let {
            c.tuneBlendColors(it, HyperLightSoftGlassClient.Tint.NOTIFICATION)
        }

        if (container != null) {
            HyperLightSoftGlassClient.markExternalManaged(container)
            runCatching {
                View::class.java.getMethod(
                    "setMiGlassBlurRadius",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                ).invoke(container, blurPair[0], blurPair[1])
            }
            if (bgBlur >= 0) {
                runCatching {
                    View::class.java.getMethod(
                        "setMiBackgroundBlurRadius",
                        Int::class.javaPrimitiveType,
                    ).invoke(container, bgBlur)
                }
            }
        }

        view.setImageDrawable(null)
        HyperLightSoftGlassClient.applySystemGlass(
            view,
            dressBuf,
            blurPair[0],
            blurPair[1],
            bgBlur,
            blend,
            true,
        )
        managed.add(view)
        watchLayoutForSdf(view)
        return true
    }

    /** Zero-allocation per-frame AOD dim update for views managed by HyperLight SFG API. */
    fun applyAodFrame(
        view: ImageView,
        rawGlassParams: FloatArray?,
        rawBlendColors: IntArray?,
        dozeAmount: Float,
        isLightWallpaper: Boolean,
    ): Boolean {
        if (!managed.contains(view)) return false
        val c = client ?: return false
        val s = c.snapshot
        if (!enabled || !s.available || !s.softGlassEnabled) {
            return false
        }
        c.tuneInto(
            rawGlassParams,
            aodBuf,
            HyperLightSoftGlassClient.Scene.LOCKSCREEN,
            HyperLightSoftGlassClient.Tint.NOTIFICATION,
            dozeAmount,
            isLightWallpaper,
            true,
        )
        val blend = rawBlendColors?.let { src ->
            if (aodBlendBuf.size < src.size) aodBlendBuf = IntArray(src.size)
            c.tuneBlendInto(src, aodBlendBuf, HyperLightSoftGlassClient.Tint.NOTIFICATION)
        }
        HyperLightSoftGlassClient.applyGlassParamsOnly(view, aodBuf, blend)
        return true
    }

    /** Ensures SDF bounds update as soon as a view finishes laying out or resizes (pill morphs). */
    private fun watchLayoutForSdf(view: View) {
        if (layoutListeners.containsKey(view)) return
        val listener = View.OnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob ->
            if (!enabled || !isActive()) return@OnLayoutChangeListener
            val w = r - l
            val h = b - t
            val ow = or - ol
            val oh = ob - ot
            if (w > 0 && h > 0 && (w != ow || h != oh)) {
                HyperLightSoftGlassClient.updateSdfMaxSize(v)
            }
        }
        layoutListeners[view] = listener
        Gen.layoutChange(view, listener)
    }

    /** Removes HyperLight external-managed marker and layout watcher when reverting to system material. */
    fun clearView(view: View, container: View?) {
        managed.remove(view)
        layoutListeners.remove(view)?.let { l ->
            runCatching { Gen.unlayoutChange(view, l) }
        }
        HyperLightSoftGlassClient.clearExternalManaged(view)
        if (container != null) {
            HyperLightSoftGlassClient.clearExternalManaged(container)
        }
    }

    fun describe(): String {
        val s = client?.snapshot
        return "hl=[on=$enabled active=${isActive()} avail=${s?.available ?: false} " +
            "soft=${s?.softGlassEnabled ?: false} liquid=${s?.liquidGlassEnabled ?: false} " +
            "rev=${s?.revision ?: -1} blur=${s?.glassBlurPercent ?: 100}/${s?.backgroundBlurPercent ?: 100} " +
            "preset=${s?.currentPresetId.orEmpty()}]"
    }

    fun retire() {
        for ((v, l) in layoutListeners.toMap()) {
            runCatching { Gen.unlayoutChange(v, l) }
        }
        layoutListeners.clear()
        managed.clear()
        stopClient()
        enabled = false
        synchronized(this) {
            ownerCallbacks.clear()
        }
    }
}
