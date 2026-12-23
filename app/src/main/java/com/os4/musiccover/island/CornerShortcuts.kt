package com.os4.musiccover.island

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.provider.MediaStore
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import com.os4.musiccover.Gen
import com.os4.musiccover.Main
import com.os4.musiccover.PadLayout
import com.os4.musiccover.Settings
import com.os4.musiccover.Xp
import com.os4.musiccover.clock.ClockCollapse
import com.os4.musiccover.corner.CornerLayout
import com.os4.musiccover.lyrics.LockLyrics
import com.os4.musiccover.shade.ShadeLayer
import java.lang.ref.WeakReference

/**
 * The lock screen's two bottom corner shortcuts.
 *
 * Each is a round glass disc with its glyph over the glass, the way a phone's shortcut disc is:
 * the islands never draw a glyph of their own and never dress a view they have not put through
 * the window first, and both of those are what made the first version of these look wrong.
 *
 * The glyphs are the phone lock screen's own, traced off it: solid shapes with real holes, white
 * at the opacity the phone draws them at, which is what leaves the wallpaper readable through
 * them. The system drawables were tried and carry a round or opaque background of their own.
 */
internal object CornerShortcuts {

    private const val TAG = "MCCorner: "
    private const val INJECTOR = "com.android.keyguard.injector.KeyguardBottomAreaInjector"
    private const val BOTTOM_VIEW = "mKeyguardBottomAreaView"
    private const val PANEL = "com.android.systemui.shade.NotificationPanelViewController"

    /** StatusBarState.KEYGUARD: the lock screen, with no shade over it. */
    private const val BAR_KEYGUARD = 1

    /** SystemUI CAMERA_LAUNCH_SOURCE_AFFORDANCE for OEM lock-screen camera launchers. */
    private const val CAMERA_LAUNCH_SOURCE_AFFORDANCE = 1

    /** Fallback poll cadence while actively on a screen-on tablet lock screen. */
    private const val POLL_MS = 250L

    private var loader: ClassLoader? = null
    @Volatile private var bottom: WeakReference<View>? = null
    private var hostRef: WeakReference<ViewGroup>? = null

    /** The bottom area's injector, for the camera launch it already has. */
    private var owner: WeakReference<Any>? = null

    /** The notification panel's controller, for bar state and OEM lock-screen camera launch. */
    private var panelRef: WeakReference<Any>? = null
    private var overlay: FrameLayout? = null
    private var left: Disc? = null
    private var right: Disc? = null
    private var polling = false
    private var glyphsLogged = false
    private var lastFire = "none"
    private var hostLayoutListener: View.OnLayoutChangeListener? = null

    private var placedLeft = Int.MIN_VALUE
    private var placedRight = Int.MIN_VALUE
    private var placedSplit = -1
    private var placedSidePos = Float.NaN
    private var placedX0 = Int.MIN_VALUE
    private var placedX1 = Int.MIN_VALUE
    private var placedTop = Int.MIN_VALUE
    private var placedW = Int.MIN_VALUE
    private var placedH = Int.MIN_VALUE
    private var placedInset = Int.MIN_VALUE
    private var placedVisible = -1
    private var syncedWanted = -1
    private var lastNote = "not placed yet"

    /** Current host-space rects (index 0 left, 1 right) when visible on lock screen. */
    private val activeRects = arrayOfNulls<CornerLayout.Rect>(2)
    private val baseRects = arrayOfNulls<CornerLayout.Rect>(2)
    private val liveLeftX = FloatArray(2)
    private val liveTopY = FloatArray(2)
    private val squeezeShiftX = FloatArray(2)
    private var lastBottomInset = 0
    private var lastSplit = false
    private var lastSidePos = 0f
    private var animSidePos = 0f

    /** Critically-damped spring for smooth corner slide between clock half (1f) and display corners (0f). */
    private var splitPos = 0f
    private var splitTarget = 0f
    private var splitVel = 0f
    private var splitAnimating = false
    private var splitLastNs = 0L
    private var splitFrame: Choreographer.FrameCallback? = null

    private var torchManager: CameraManager? = null
    private var torchCameraId: String? = null
    private var torchCallback: CameraManager.TorchCallback? = null
    @Volatile private var torchOn = false
    @Volatile private var torchSeen = false

    private var touchSide = -1
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchGone = false
    private var localPressSide = -1

    private val hlCallback: () -> Unit = {
        placedVisible = -1
        Gen.post { safeRebuild("hyperlight") }
    }

    @JvmStatic
    fun install(cl: ClassLoader) {
        loader = cl
        try {
            val injector = Xp.findClass(INJECTOR, cl)
            Xp.hookAll("sysui.corner.update_icons", injector, "updateIcons") { chain ->
                val result = chain.proceed()
                if (!Gen.live()) return@hookAll result
                try {
                    val self = chain.thisObject
                    if (self != null) owner = WeakReference(self)
                    val view = if (self == null) null else Xp.getObjectField(self, BOTTOM_VIEW) as? View
                    if (view != null) bottom = WeakReference(view)
                    rebuild()
                } catch (t: Throwable) {
                    Xp.w(TAG + "rebuild failed: " + t)
                }
                result
            }
            Xp.log(TAG + "hooked $INJECTOR.updateIcons")
        } catch (t: Throwable) {
            Xp.w(TAG + "no $INJECTOR, corner shortcuts stay off: " + t)
        }
        // The panel controller is kept only to read its bar state; the shade's expansion alone is
        // kept as the answer on a build that has no such controller to hook.
        try {
            val panel = Xp.findClass(PANEL, cl)
            Xp.hookAllConstructors("sysui.corner.panel_ctor", panel) { chain ->
                val made = chain.proceed()
                val self = chain.thisObject
                if (self != null) panelRef = WeakReference(self)
                made
            }
        } catch (t: Throwable) {
            Xp.w(TAG + "no $PANEL, the shade is read from its expansion alone: " + t)
        }
    }

    @JvmStatic
    fun bindSettings() {
        Settings.CORNER_LEFT.then { safeRebuild("setting-left") }
        Settings.CORNER_RIGHT.then { safeRebuild("setting-right") }
    }

    @JvmStatic
    fun onSceneChanged() {
        if (!Gen.live()) return
        if (bottom?.get() == null) return
        Gen.post { safeRebuild("scene") }
    }

    @JvmStatic
    fun onMaterialChanged() {
        if (!Gen.live()) return
        Gen.post {
            left?.takeIf { it.visibility == View.VISIBLE }?.markDressStale()
            right?.takeIf { it.visibility == View.VISIBLE }?.markDressStale()
        }
    }

    /**
     * Drives [splitPos] 1:1 from live morph progress (`0f` = bottom-center island / full-display
     * corners, `1f` = expanded card / split clock half) without fighting [rebuild] or side swaps.
     */
    @JvmStatic
    fun onLiveSplitProgress(progress: Float) {
        if (!Gen.live()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Gen.post { onLiveSplitProgress(progress) }
            return
        }
        val o = overlay ?: return
        if (o.visibility != View.VISIBLE) return
        val host = hostRef?.get() ?: return
        val dm = host.context.resources.displayMetrics
        val hostW = if (host.width > 0) host.width else dm.widthPixels
        val hostH = if (host.height > 0) host.height else dm.heightPixels
        if (!PadLayout.isPadLandscape(hostW, hostH, dm.density)) return
        stopSplitAnim()
        val p = progress.coerceIn(0f, 1f)
        splitPos = p
        splitTarget = p
        lastSplit = p > 0.001f
        placedSplit = if (p >= 0.5f) 1 else 0
        val side = if (ClockCollapse.padSideAnimating() || lastSplit) {
            ClockCollapse.padSidePos().also { animSidePos = it }
        } else {
            animSidePos
        }
        applyHorizontalPositions(host, splitPos, side)
    }

    /**
     * Called immediately when Pad split or music-island collapse state changes so the corner discs
     * start sliding on the exact same frame as the island/media-card morph instead of waiting for
     * the 250ms fallback poll.
     */
    @JvmStatic
    fun onSplitStateChanged() {
        if (!Gen.live() || bottom?.get() == null) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            safeRebuild("split")
        } else {
            Gen.post { safeRebuild("split") }
        }
    }

    private fun wantSplit(isLandscape: Boolean): Boolean =
        isLandscape &&
            ClockCollapse.padSplit() &&
            !ClockCollapse.exiting() &&
            !MiniPlayerRuntime.padCornersUseFullWidth()

    private fun applyHorizontalPositions(host: ViewGroup, splitK: Float, sidePos: Float) {
        val dm = host.context.resources.displayMetrics
        val hostW = if (host.width > 0) host.width else dm.widthPixels
        val hostH = if (host.height > 0) host.height else dm.heightPixels
        val rects = CornerLayout.place(hostW, hostH, dm.density, splitK, sidePos, lastBottomInset)
        if (rects.size < 2) return
        for (i in 0..1) {
            val d = if (i == 0) left else right
            if (d == null || d.visibility != View.VISIBLE) {
                activeRects[i] = null
                continue
            }
            liveLeftX[i] = rects[i].left.toFloat()
            liveTopY[i] = rects[i].top.toFloat()
            activeRects[i] = rects[i]
            d.translationX = liveLeftX[i] + squeezeShiftX[i]
            d.translationY = liveTopY[i]
        }
    }

    private fun animateSplitTo(target: Float) {
        val clamped = target.coerceIn(0f, 1f)
        if (splitAnimating && kotlin.math.abs(splitTarget - clamped) < 0.001f) return
        if (!splitAnimating && kotlin.math.abs(splitPos - clamped) < 0.001f) {
            splitPos = clamped
            splitTarget = clamped
            return
        }
        splitTarget = clamped
        if (splitAnimating) return
        splitAnimating = true
        splitLastNs = 0L
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!Gen.live() || !splitAnimating) {
                    stopSplitAnim()
                    return
                }
                val host = hostRef?.get()
                val o = overlay
                if (host == null || o == null || o.visibility != View.VISIBLE) {
                    stopSplitAnim()
                    return
                }
                val dt = if (splitLastNs == 0L) 1f / 60f
                    else ((frameTimeNanos - splitLastNs) / 1e9f).coerceIn(1f / 240f, 1f / 20f)
                splitLastNs = frameTimeNanos
                val response = Settings.SPRING.get().coerceIn(0.32f, 0.55f)
                val w0 = (2.0 * Math.PI / response).toFloat()
                val x0 = splitPos - splitTarget
                val v0 = splitVel
                val decay = kotlin.math.exp((-w0 * dt).toDouble()).toFloat()
                val c2 = v0 + w0 * x0
                splitPos = (splitTarget + (x0 + c2 * dt) * decay).coerceIn(0f, 1f)
                splitVel = (c2 - w0 * (x0 + c2 * dt)) * decay
                val side = if (lastSplit && ClockCollapse.padSideAnimating()) {
                    ClockCollapse.padSidePos().also { animSidePos = it }
                } else {
                    animSidePos
                }
                if (kotlin.math.abs(splitPos - splitTarget) < 0.001f &&
                    kotlin.math.abs(splitVel) < 0.003f
                ) {
                    splitPos = splitTarget
                    splitVel = 0f
                    splitAnimating = false
                    splitFrame = null
                    splitLastNs = 0L
                    applyHorizontalPositions(host, splitPos, side)
                } else {
                    applyHorizontalPositions(host, splitPos, side)
                    Gen.frame(this)
                }
            }
        }
        splitFrame = cb
        Gen.frame(cb)
    }

    private fun stopSplitAnim() {
        val f = splitFrame
        splitFrame = null
        if (f != null) Gen.unframe(f)
        splitAnimating = false
        splitVel = 0f
        splitLastNs = 0L
    }

    /**
     * Slides active corner discs in lockstep with [ClockCollapse.padSidePos] during a three-finger
     * side swap without touching LayoutParams or re-running glass dressing per frame.
     */
    @JvmStatic
    fun onPadSideStep() {
        try {
            val o = overlay ?: return
            if (o.visibility != View.VISIBLE) return
            val host = hostRef?.get() ?: return
            if (lastSplit || splitPos > 0.001f) {
                animSidePos = ClockCollapse.padSidePos()
                applyHorizontalPositions(host, splitPos, animSidePos)
            }
            if (!ClockCollapse.padSideAnimating()) {
                placedSidePos = Float.NaN
                Gen.post { safeRebuild("side-swap-end") }
            }
        } catch (t: Throwable) {
            Xp.w(TAG + "onPadSideStep failed: " + t)
        }
    }

    /** Rest (non-squeezed) visible disc rects mapped into [targetHost] coordinates. */
    fun restDiscRectsIn(targetHost: ViewGroup): Array<CornerLayout.Rect?> {
        val out = arrayOfNulls<CornerLayout.Rect>(2)
        val o = overlay ?: return out
        if (o.visibility != View.VISIBLE) return out
        val hostLoc = IntArray(2)
        val overlayLoc = IntArray(2)
        targetHost.getLocationOnScreen(hostLoc)
        o.getLocationOnScreen(overlayLoc)
        val dx = overlayLoc[0] - hostLoc[0]
        val dy = overlayLoc[1] - hostLoc[1]
        for (i in 0..1) {
            val d = if (i == 0) left else right
            if (d == null || d.visibility != View.VISIBLE || d.width <= 0 || d.height <= 0) continue
            val l = kotlin.math.round(liveLeftX[i]).toInt() + dx
            val t = kotlin.math.round(liveTopY[i]).toInt() + dy
            out[i] = CornerLayout.Rect(l, t, l + d.width, t + d.height)
        }
        return out
    }

    /** Active visible disc rects mapped into [targetHost] coordinates (index 0 left, 1 right). */
    fun activeDiscRectsIn(targetHost: ViewGroup): Array<CornerLayout.Rect?> {
        val out = arrayOfNulls<CornerLayout.Rect>(2)
        val o = overlay ?: return out
        if (o.visibility != View.VISIBLE) return out
        val hostLoc = IntArray(2)
        val discLoc = IntArray(2)
        targetHost.getLocationOnScreen(hostLoc)
        for (i in 0..1) {
            val d = if (i == 0) left else right
            if (d == null || d.visibility != View.VISIBLE || d.width <= 0 || d.height <= 0) continue
            d.getLocationOnScreen(discLoc)
            val l = discLoc[0] - hostLoc[0]
            val t = discLoc[1] - hostLoc[1]
            out[i] = CornerLayout.Rect(l, t, l + d.width, t + d.height)
        }
        return out
    }

    /** Returns 0 (left) or 1 (right) if screen coordinates fall on an active visible corner disc. */
    fun hitDisc(rawX: Float, rawY: Float, padDp: Float = 0f): Int? {
        val o = overlay ?: return null
        if (o.visibility != View.VISIBLE) return null
        val loc = IntArray(2)
        for (i in 0..1) {
            val d = if (i == 0) left else right
            if (d == null || d.visibility != View.VISIBLE || d.width <= 0 || d.height <= 0) continue
            d.getLocationOnScreen(loc)
            val pad = if (padDp > 0f) padDp * d.resources.displayMetrics.density else 0f
            if (rawX >= loc[0] - pad && rawX <= loc[0] + d.width + pad &&
                rawY >= loc[1] - pad && rawY <= loc[1] + d.height + pad) {
                return i
            }
        }
        return null
    }

    /**
     * Routes shade-window touches directly to active corner discs before keyguard/panel gesture
     * interceptors above `keyguard_root_view` can swallow or cancel them.
     */
    @JvmStatic
    fun routeTouch(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            resetTouch()
            if (!canShowOnLockScreen()) return false
            val side = hitDisc(ev.rawX, ev.rawY, padDp = 8f) ?: return false
            val d = (if (side == 0) left else right) ?: return false
            if (d.visibility != View.VISIBLE || d.currentAction() == Disc.NONE) return false
            touchSide = side
            touchDownX = ev.rawX
            touchDownY = ev.rawY
            touchGone = false
            if (!MiniPlayerRuntime.isPressingCorner() &&
                d.scaleX == 1f && d.scaleY == 1f && squeezeShiftX[side] == 0f
            ) {
                localPressSide = side
                d.scaleX = 0.90f
                d.scaleY = 0.90f
            }
            return true
        }
        if (touchSide < 0) return false
        when (action) {
            MotionEvent.ACTION_MOVE -> {
                if (!touchGone) {
                    val d = if (touchSide == 0) left else right
                    if (d != null) {
                        val slop = ViewConfiguration.get(d.context).scaledTouchSlop
                        if (kotlin.math.hypot(ev.rawX - touchDownX, ev.rawY - touchDownY) > slop) {
                            touchGone = true
                            MiniPlayerRuntime.releaseCornerPress()
                            clearLocalPress()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val side = touchSide
                val gone = touchGone
                val d = if (side == 0) left else right
                resetTouch()
                if (!gone && d != null && d.visibility == View.VISIBLE && d.currentAction() != Disc.NONE) {
                    d.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    fire(d.context, d.currentAction())
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                resetTouch()
                return true
            }
        }
        return true
    }

    private fun clearLocalPress() {
        val side = localPressSide
        if (side < 0) return
        localPressSide = -1
        val d = (if (side == 0) left else right) ?: return
        if (squeezeShiftX[side] == 0f) {
            d.scaleX = 1f
            d.scaleY = 1f
        }
    }

    private fun resetTouch() {
        clearLocalPress()
        touchSide = -1
        touchGone = false
    }

    /** Applies [MiniSqueeze] deformation to an active corner disc without altering LayoutParams. */
    fun applySqueeze(side: Int, shiftX: Float, scaleX: Float, scaleY: Float) {
        val d = (if (side == 0) left else right) ?: return
        if (d.visibility != View.VISIBLE) return
        squeezeShiftX[side] = shiftX
        d.translationX = liveLeftX[side] + shiftX
        d.translationY = liveTopY[side]
        d.scaleX = scaleX
        d.scaleY = scaleY
    }

    fun clearSqueeze(side: Int) {
        squeezeShiftX[side] = 0f
        val d = (if (side == 0) left else right) ?: return
        d.translationX = liveLeftX[side]
        d.translationY = liveTopY[side]
        d.scaleX = 1f
        d.scaleY = 1f
    }

    fun setGlyphTint(color: Int?) {
        left?.setGlyphTint(color)
        right?.setGlyphTint(color)
    }

    private fun safeRebuild(where: String) {
        try {
            rebuild()
        } catch (t: Throwable) {
            Xp.w(TAG + "rebuild($where) failed: " + t)
        }
    }

    private fun rebuild() {
        val base = bottom?.get() ?: return
        if (!base.isAttachedToWindow) return
        val host = findKeyguardHost(base) ?: return
        val ctx = host.context
        val dm = ctx.resources.displayMetrics
        val hostW = if (host.width > 0) host.width else dm.widthPixels
        val hostH = if (host.height > 0) host.height else dm.heightPixels

        // Tablet-only (portrait and landscape), excluding phones and hinge foldables.
        if (!isTabletDevice(ctx, hostW, hostH, dm.density)) {
            clear(host)
            return
        }
        bindHostLayout(host)

        val wantLeft = Settings.CORNER_LEFT.get()
        val wantRight = Settings.CORNER_RIGHT.get()
        if (wantLeft == Disc.NONE && wantRight == Disc.NONE) {
            clear(host)
            return
        }

        syncHyperLight(ctx)

        val visible = canShowOnLockScreen()
        if (!visible) {
            resetTouch()
            stopSplitAnim()
            activeRects[0] = null
            activeRects[1] = null
            overlay?.visibility = View.GONE
            placedVisible = 0
            // Do not keep polling when the screen is off or unlocked.
            if (Main.screenOn() && Main.keyguardShowing()) {
                poll()
            }
            return
        }

        val isLandscape = PadLayout.isPadLandscape(hostW, hostH, dm.density)
        val liveProgress = if (isLandscape && ClockCollapse.padSplit() && !ClockCollapse.exiting()) {
            MiniPlayerRuntime.padCornerSplitProgress()
        } else {
            null
        }
        val split = wantSplit(isLandscape)
        val sidePos = if (split || (liveProgress ?: 0f) > 0.001f) ClockCollapse.padSidePos() else animSidePos
        val bottomInset = ClockCollapse.safeBottomInset(host).toInt()
        val splitInt = if (split) 1 else 0
        val overlayLive = overlay?.let {
            it.parent === host && it.visibility == View.VISIBLE && it.alpha == 1f
        } ?: false
        val structuralChange = !overlayLive ||
            wantLeft != placedLeft || wantRight != placedRight ||
            hostW != placedW || hostH != placedH ||
            bottomInset != placedInset ||
            placedVisible != 1

        if (!structuralChange) {
            if (liveProgress != null) {
                stopSplitAnim()
                splitPos = liveProgress
                splitTarget = liveProgress
                lastSplit = liveProgress > 0.001f
                placedSplit = if (liveProgress >= 0.5f) 1 else 0
                val liveSide = if (ClockCollapse.padSideAnimating() || lastSplit) {
                    ClockCollapse.padSidePos().also { animSidePos = it }
                } else {
                    animSidePos
                }
                applyHorizontalPositions(host, splitPos, liveSide)
            } else {
                val targetSplit = if (split) 1f else 0f
                if (splitInt != placedSplit || (!splitAnimating && kotlin.math.abs(splitPos - targetSplit) > 0.001f)) {
                    if (split) animSidePos = ClockCollapse.padSidePos()
                    placedSplit = splitInt
                    lastSplit = split
                    placedSidePos = animSidePos
                    animateSplitTo(targetSplit)
                } else if (split && sidePos != placedSidePos && !ClockCollapse.padSideAnimating()) {
                    animSidePos = sidePos
                    placedSidePos = sidePos
                    applyHorizontalPositions(host, splitPos, animSidePos)
                }
            }
            poll()
            return
        }

        stopSplitAnim()
        if (split || (liveProgress ?: 0f) > 0.001f) animSidePos = ClockCollapse.padSidePos()
        splitPos = liveProgress ?: if (split) 1f else 0f
        splitTarget = splitPos
        lastSplit = splitPos > 0.001f
        val rects = CornerLayout.place(hostW, hostH, dm.density, splitPos, animSidePos, bottomInset)
        if (rects.size < 2) return

        placedLeft = wantLeft
        placedRight = wantRight
        placedSplit = splitInt
        placedSidePos = animSidePos
        placedX0 = rects[0].left
        placedX1 = rects[1].left
        placedTop = rects[0].top
        placedW = hostW
        placedH = hostH
        placedInset = bottomInset
        placedVisible = 1
        lastBottomInset = bottomInset
        lastSplit = split
        lastSidePos = animSidePos
        baseRects[0] = if (wantLeft != Disc.NONE) rects[0] else null
        baseRects[1] = if (wantRight != Disc.NONE) rects[1] else null
        activeRects[0] = baseRects[0]
        activeRects[1] = baseRects[1]
        liveLeftX[0] = rects[0].left.toFloat()
        liveLeftX[1] = rects[1].left.toFloat()
        liveTopY[0] = rects[0].top.toFloat()
        liveTopY[1] = rects[1].top.toFloat()
        squeezeShiftX[0] = 0f
        squeezeShiftX[1] = 0f

        lastNote = "screen=${hostW}x${hostH} land=$isLandscape split=$split inset=$bottomInset" +
            " bar=${panelBar() ?: "none"} sbState=${MiniPlayerScene.statusBarState}" +
            " shade=${ShadeLayer.expansion()} cc=${Main.controlCenterUp()}" +
            " occluded=${MiniPlayerScene.keyguardOccluded}" +
            " clockOnRight=${!ClockCollapse.padLyricsOnRight()}" +
            " left=${rects[0].left}..${rects[0].right} right=${rects[1].left}..${rects[1].right}" +
            " top=${rects[0].top} glyphs=$wantLeft/$wantRight"

        val hostOverlay = overlay(host)
        hostOverlay.visibility = View.VISIBLE
        hostOverlay.alpha = 1f
        if (!glyphsLogged) {
            glyphsLogged = true
            Xp.log(TAG + "glyphs: phone-traced paths, drawn over the glass")
        }
        place(hostOverlay, disc(hostOverlay, 0), rects[0], wantLeft, ctx)
        place(hostOverlay, disc(hostOverlay, 1), rects[1], wantRight, ctx)
        hostOverlay.invalidate()
        poll()
    }

    /**
     * Strict lock-screen-only gate: true only while the screen is interactive on the plain tablet
     * keyguard, with no shade, control center, bouncer, AOD, editor, or showWhenLocked app over it.
     */
    private fun canShowOnLockScreen(): Boolean {
        if (!Main.screenOn()) return false
        if (MiniPlayerScene.aodActive) return false
        if (!Main.keyguardShowing()) return false
        if (!Main.onKeyguardNow()) return false
        if (LockLyrics.lockScreenGone()) return false
        if (MiniPlayerScene.keyguardGoingAway) return false
        if (MiniPlayerScene.keyguardOccluded) return false
        if (Main.bouncerShown()) return false
        if (MiniPlayerScene.controlCenterIsActive) return false
        if (Main.miniPlayerControlCenterUp() || Main.controlCenterUp()) return false
        if (MiniPlayerScene.blocksMiniPlayer) return false
        val sb = MiniPlayerScene.statusBarState
        if (sb >= 0) {
            if (sb != BAR_KEYGUARD) return false
        } else {
            val bar = panelBar()
            if (bar != null) {
                if (bar != BAR_KEYGUARD) return false
            } else if (ShadeLayer.expansion() > 0.01f) {
                return false
            }
        }
        return true
    }

    /** The panel controller's StatusBarState, or null when there is no controller to ask. */
    private fun panelBar(): Int? = try {
        val self = panelRef?.get() ?: return null
        Xp.getObjectField(self, "mBarState") as? Int
    } catch (t: Throwable) {
        null
    }

    /** Tablet check (portrait or landscape), excluding phones and hinge foldables. */
    private fun isTabletDevice(ctx: Context, w: Int, h: Int, density: Float): Boolean {
        if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)) {
            return false
        }
        return PadLayout.isTabletScreen(w, h, density)
    }

    /** Finds `keyguard_root_view` above [base] so the discs sit below shade, CC, and bouncer. */
    private fun findKeyguardHost(base: View): ViewGroup? {
        var v: View? = base
        val res = base.resources
        while (v != null) {
            val id = v.id
            if (id != View.NO_ID && v is ViewGroup) {
                val name = runCatching { res.getResourceEntryName(id) }.getOrNull()
                if (name == "keyguard_root_view") return v
            }
            v = v.parent as? View
        }
        return base.rootView as? ViewGroup
    }

    private fun bindHostLayout(host: ViewGroup) {
        val prev = hostRef?.get()
        if (prev === host && hostLayoutListener != null) return
        val oldL = hostLayoutListener
        if (prev != null && oldL != null) {
            Gen.unlayoutChange(prev, oldL)
        }
        hostRef = WeakReference(host)
        val listener = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                Gen.post { safeRebuild("host-layout") }
            }
        }
        hostLayoutListener = listener
        Gen.layoutChange(host, listener)
    }

    private fun poll() {
        if (polling) return
        polling = true
        tick()
    }

    private fun tick() {
        Gen.postDelayed({
            val base = bottom?.get()
            val wantAny = Settings.CORNER_LEFT.get() != Disc.NONE ||
                Settings.CORNER_RIGHT.get() != Disc.NONE
            if (base == null || !base.isAttachedToWindow || !Gen.live() || !wantAny ||
                !Main.screenOn() || !Main.keyguardShowing()
            ) {
                polling = false
                return@postDelayed
            }
            try {
                rebuild()
            } catch (t: Throwable) {
                Xp.w(TAG + "poll failed: " + t)
            }
            tick()
        }, POLL_MS)
    }

    /**
     * Registers corner shortcut interest in HyperLight's shared SFG client without overwriting
     * [MiniPlayerRuntime]'s callback.
     */
    private fun syncHyperLight(ctx: Context) {
        val want = hyperLightWanted(ctx)
        if (want == syncedWanted) return
        syncedWanted = want
        HyperLightBridge.setOwnerEnabled("corners", ctx, want == 1, hlCallback)
    }

    private fun hyperLightWanted(ctx: Context): Int = try {
        if (org.json.JSONObject(MiniPlayerRuntime.configJson(ctx))
                .optBoolean(MiniPlayerConfig.HYPERLIGHT_GLASS)) 1 else 0
    } catch (t: Throwable) {
        0
    }

    private fun disc(host: FrameLayout, index: Int): Disc {
        val existing = if (index == 0) left else right
        if (existing != null && existing.parent === host) return existing
        val made = Disc(host.context)
        if (index == 0) left = made else right = made
        return made
    }

    private fun place(host: FrameLayout, disc: Disc, rect: CornerLayout.Rect, action: Int,
                      ctx: Context) {
        disc.setAction(action)
        if (action == Disc.NONE) {
            disc.visibility = View.GONE
            return
        }
        disc.visibility = View.VISIBLE
        disc.scaleX = 1f
        disc.scaleY = 1f
        val lp = FrameLayout.LayoutParams(rect.width(), rect.height())
        if (disc.parent === host) {
            val cur = disc.layoutParams
            if (cur == null || cur.width != rect.width() || cur.height != rect.height()) {
                disc.layoutParams = lp
            }
        } else {
            host.addView(disc, lp)
        }
        disc.translationX = rect.left.toFloat()
        disc.translationY = rect.top.toFloat()
        if (action == Disc.TORCH) {
            ctx.getSystemService(CameraManager::class.java)?.let(::ensureTorchCallback)
        }
        disc.dress(loader)
        disc.invalidate()
    }

    private fun fire(ctx: Context, action: Int) {
        if (!canShowOnLockScreen()) {
            lastFire = "blocked"
            Xp.log(TAG + "fire($action) blocked: ${describe()}")
            return
        }
        try {
            if (action == Disc.CAMERA) {
                launchCamera(ctx)
            } else if (action == Disc.TORCH) {
                toggleTorch(ctx)
            }
            Xp.log(TAG + "fire($action) -> $lastFire")
        } catch (t: Throwable) {
            lastFire = "err:$action"
            Xp.w(TAG + "action $action failed: " + t)
        }
    }

    /**
     * Opens the camera the way the lock screen's own shortcut does, without dismissing keyguard.
     *
     * Tries mCameraGestureHelper, KeyguardBottomAreaInjector, mKeyguardBottomAreaView, and
     * NotificationPanelViewController in order. When none match or one throws, falls back to
     * INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE (when locked and secure) or
     * INTENT_ACTION_STILL_IMAGE_CAMERA via Context.startActivityAsUser(CURRENT).
     */
    private fun launchCamera(ctx: Context) {
        val panel = panelRef?.get()
        if (panel != null) {
            val helper = runCatching { Xp.getObjectField(panel, "mCameraGestureHelper") }.getOrNull()
            if (helper != null && tryInvokeCamera(helper, "cameraHelper")) return
        }
        val inj = owner?.get()
        if (inj != null && tryInvokeCamera(inj, "bottomAreaInjector")) return
        val bv = bottom?.get()
        if (bv != null && tryInvokeCamera(bv, "bottomAreaView")) return
        if (panel != null && tryInvokeCamera(panel, "panel")) return

        val km = ctx.getSystemService(KeyguardManager::class.java)
        val secure = km != null && km.isKeyguardLocked && km.isKeyguardSecure
        val action = if (secure) {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (secure) addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        startAsUser(ctx, intent)
        lastFire = if (secure) "secure intent" else "camera intent"
    }

    private fun tryInvokeCamera(target: Any, label: String): Boolean {
        val excluded = arrayOf(
            "animation", "goingtosleep", "gesture", "callback", "listener",
            "pending", "intent", "affordance", "preview", "icon", "view", "state"
        )
        for (exactOnly in booleanArrayOf(true, false)) {
            var c: Class<*>? = target.javaClass
            while (c != null) {
                for (m in c.declaredMethods) {
                    if (m.returnType != Void.TYPE) continue
                    val n = m.name.lowercase()
                    if (exactOnly) {
                        if (n != "launchcamera") continue
                    } else {
                        if (!n.contains("camera")) continue
                        if (!n.startsWith("launch") && !n.startsWith("start") && !n.startsWith("open")) continue
                        if (excluded.any { n.contains(it) }) continue
                    }
                    val p = m.parameterTypes
                    val args: Array<Any?> = when {
                        p.isEmpty() -> emptyArray()
                        p.size == 1 && p[0] == Int::class.javaPrimitiveType ->
                            arrayOf(CAMERA_LAUNCH_SOURCE_AFFORDANCE)
                        p.size == 1 && p[0] == String::class.java ->
                            arrayOf("lockscreen_affordance")
                        p.size == 2 && p[0] == Boolean::class.javaPrimitiveType &&
                            p[1] == Int::class.javaPrimitiveType ->
                            arrayOf(false, CAMERA_LAUNCH_SOURCE_AFFORDANCE)
                        else -> continue
                    }
                    try {
                        m.isAccessible = true
                        m.invoke(target, *args)
                        lastFire = "$label.${m.name}/${p.size}"
                        return true
                    } catch (t: Throwable) {
                        Xp.w(TAG + "$label.${m.name}/${p.size} failed: " + t)
                    }
                }
                c = c.superclass
            }
        }
        return false
    }

    private fun startAsUser(ctx: Context, intent: Intent) {
        try {
            val m = Context::class.java.getMethod(
                "startActivityAsUser", Intent::class.java, UserHandle::class.java
            )
            val current = UserHandle::class.java.getField("CURRENT").get(null) as UserHandle
            m.invoke(ctx, intent, current)
        } catch (t: Throwable) {
            Xp.w(TAG + "startActivityAsUser failed, falling back: " + t)
            ctx.startActivity(intent)
        }
    }

    private fun toggleTorch(ctx: Context) {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return
        ensureTorchCallback(cm)
        val id = torchCameraId ?: findTorchCameraId(cm).also { torchCameraId = it }
        if (id == null) {
            lastFire = "torch:no-flash"
            Xp.w(TAG + "no camera with a flash on this device")
            return
        }
        if (!torchSeen) {
            Gen.postDelayed({
                runCatching {
                    val next = !torchOn
                    cm.setTorchMode(id, next)
                    lastFire = "torch=$next"
                }.onFailure {
                    lastFire = "torch:err"
                    Xp.w(TAG + "torch toggle failed: " + it)
                }
            }, 50L)
            return
        }
        runCatching {
            val next = !torchOn
            cm.setTorchMode(id, next)
            lastFire = "torch=$next"
        }.onFailure {
            lastFire = "torch:err"
            Xp.w(TAG + "torch toggle failed: " + it)
        }
    }

    private fun ensureTorchCallback(cm: CameraManager) {
        if (torchCallback != null) return
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (torchCameraId == null || cameraId == torchCameraId) {
                    torchCameraId = cameraId
                    torchOn = enabled
                    torchSeen = true
                }
            }

            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId == torchCameraId) torchOn = false
            }
        }
        torchManager = cm
        torchCallback = cb
        cm.registerTorchCallback(cb, Main.main())
    }

    private fun findTorchCameraId(cm: CameraManager): String? {
        var fallback: String? = null
        for (c in cm.cameraIdList) {
            val ch = cm.getCameraCharacteristics(c)
            val flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            if (!flash) continue
            if (ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                return c
            }
            if (fallback == null) fallback = c
        }
        return fallback
    }

    /** Every camera method the panel and bottom area have, for `op corners`. */
    private fun cameraMethods(): String {
        val names = LinkedHashSet<String>()
        for (target in listOfNotNull(panelRef?.get(), owner?.get(), bottom?.get())) {
            var c: Class<*>? = target.javaClass
            while (c != null) {
                for (m in c.declaredMethods) {
                    if (m.name.lowercase().contains("camera")) {
                        names.add("${c.simpleName}.${m.name}/${m.parameterCount}")
                    }
                }
                c = c.superclass
            }
        }
        return if (names.isEmpty()) "none" else names.joinToString(",")
    }

    private fun overlay(host: ViewGroup): FrameLayout {
        val o = overlay
        if (o != null && o.parent === host) return o
        drop(host)
        val made = FrameLayout(host.context)
        // keyguard_root_view is a ConstraintLayout whose blueprint binder calls
        // ConstraintSet.clone(); every direct child MUST have a non-NO_ID view id.
        made.id = View.generateViewId()
        // Not clickable: a touch that misses both discs has to reach the lock screen under it.
        made.isClickable = false
        made.isFocusable = false
        made.clipChildren = false
        made.clipToPadding = false
        host.addView(made, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        Gen.ownView(host, made)
        overlay = made
        return made
    }

    private fun drop(host: ViewGroup) {
        val o = overlay
        overlay = null
        left = null
        right = null
        activeRects[0] = null
        activeRects[1] = null
        baseRects[0] = null
        baseRects[1] = null
        (o?.parent as? ViewGroup)?.removeView(o)
    }

    /** Takes the discs off and forgets what was placed, so the next one is placed afresh. */
    private fun clear(host: ViewGroup) {
        resetTouch()
        stopSplitAnim()
        drop(host)
        placedLeft = Int.MIN_VALUE
        placedRight = Int.MIN_VALUE
        placedSplit = -1
        placedSidePos = Float.NaN
        placedX0 = Int.MIN_VALUE
        placedX1 = Int.MIN_VALUE
        placedTop = Int.MIN_VALUE
        placedW = Int.MIN_VALUE
        placedH = Int.MIN_VALUE
        placedInset = Int.MIN_VALUE
        placedVisible = -1
        squeezeShiftX[0] = 0f
        squeezeShiftX[1] = 0f
    }

    /**
     * What the corners are doing now, and what the last placement decided, for `op corners`.
     */
    @JvmStatic
    fun describe(): String {
        val host = hostRef?.get() ?: bottom?.get()?.rootView as? ViewGroup
        val dm = host?.context?.resources?.displayMetrics
        val w = if (host != null && host.width > 0) host.width else dm?.widthPixels ?: 0
        val h = if (host != null && host.height > 0) host.height else dm?.heightPixels ?: 0
        val visible = canShowOnLockScreen()
        return "live: screen=${w}x${h}" +
            " tablet=${host != null && dm != null && isTabletDevice(host.context, w, h, dm.density)}" +
            " visible=$visible split=${visible && dm != null && PadLayout.isPadLandscape(w, h, dm.density) && ClockCollapse.padSplit()}" +
            " bar=${panelBar() ?: "none"} sbState=${MiniPlayerScene.statusBarState}" +
            " shade=${ShadeLayer.expansion()} occluded=${MiniPlayerScene.keyguardOccluded}" +
            " cc=${Main.controlCenterUp()} bouncer=${Main.bouncerShown()}" +
            " torch=$torchOn(seen=$torchSeen)" +
            " glyphs=${Settings.CORNER_LEFT.get()}/${Settings.CORNER_RIGHT.get()}" +
            " fire=$lastFire camera=[${cameraMethods()}] || placed: $lastNote"
    }

    /** The hot reload's teardown: nothing of ours is left in the tree it inherited. */
    @JvmStatic
    fun retire() {
        resetTouch()
        stopSplitAnim()
        val o = overlay
        val host = hostRef?.get()
        val hl = hostLayoutListener
        if (host != null && hl != null) {
            Gen.unlayoutChange(host, hl)
        }
        torchCallback?.let { cb ->
            runCatching { torchManager?.unregisterTorchCallback(cb) }
        }
        torchCallback = null
        torchManager = null
        torchCameraId = null
        torchSeen = false
        hostLayoutListener = null
        hostRef = null
        overlay = null
        left = null
        right = null
        bottom = null
        owner = null
        panelRef = null
        syncedWanted = -1
        polling = false
        placedLeft = Int.MIN_VALUE
        placedRight = Int.MIN_VALUE
        placedSplit = -1
        placedSidePos = Float.NaN
        placedX0 = Int.MIN_VALUE
        placedX1 = Int.MIN_VALUE
        placedTop = Int.MIN_VALUE
        placedW = Int.MIN_VALUE
        placedH = Int.MIN_VALUE
        placedInset = Int.MIN_VALUE
        placedVisible = -1
        activeRects[0] = null
        activeRects[1] = null
        baseRects[0] = null
        baseRects[1] = null
        val parent = o?.parent as? ViewGroup
        if (parent != null) parent.removeView(o)
    }

    /**
     * One corner shortcut: a round glass disc with its glyph over the glass.
     *
     * The element is what the module's own material path dresses, and the outline is fixed on it
     * because NotificationUtil.applyElementViewBlend starts with setRoundRect and would otherwise
     * put the notification card's corner on it - which is what MaterialElement exists to stop.
     */
    private class Disc(context: Context) : FrameLayout(context) {

        companion object {
            const val NONE = 0
            const val CAMERA = 1
            const val TORCH = 2

            /** The glyph's longest side as a share of the disc, as the phone's own are. */
            private const val TORCH_RATIO = 0.50f
            private const val CAMERA_RATIO = 0.456f

            /** White at the opacity the phone draws its own glyph at, over three wallpapers. */
            private const val GLYPH_ALPHA = 163

            private val TORCH_BOX = floatArrayOf(144.5f, 2306.0f, 185.5f, 2384.0f)
            private val TORCH_OPS = arrayOf(
                "moveTo" to floatArrayOf(147.50f, 2306.00f),
                "lineTo" to floatArrayOf(182.50f, 2306.00f),
                "cubicTo" to floatArrayOf(184.16f, 2306.00f, 185.50f, 2307.34f, 185.50f, 2309.00f),
                "lineTo" to floatArrayOf(185.50f, 2309.00f),
                "cubicTo" to floatArrayOf(185.50f, 2310.66f, 184.16f, 2312.00f, 182.50f, 2312.00f),
                "lineTo" to floatArrayOf(147.50f, 2312.00f),
                "cubicTo" to floatArrayOf(145.84f, 2312.00f, 144.50f, 2310.66f, 144.50f, 2309.00f),
                "lineTo" to floatArrayOf(144.50f, 2309.00f),
                "cubicTo" to floatArrayOf(144.50f, 2307.34f, 145.84f, 2306.00f, 147.50f, 2306.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(147.00f, 2317.00f),
                "lineTo" to floatArrayOf(183.00f, 2317.00f),
                "cubicTo" to floatArrayOf(185.50f, 2317.00f, 186.00f, 2319.00f, 185.50f, 2321.00f),
                "cubicTo" to floatArrayOf(184.50f, 2326.00f, 175.50f, 2329.00f, 175.50f, 2337.00f),
                "lineTo" to floatArrayOf(175.50f, 2375.00f),
                "cubicTo" to floatArrayOf(175.50f, 2379.97f, 171.47f, 2384.00f, 166.50f, 2384.00f),
                "lineTo" to floatArrayOf(163.50f, 2384.00f),
                "cubicTo" to floatArrayOf(158.53f, 2384.00f, 154.50f, 2379.97f, 154.50f, 2375.00f),
                "lineTo" to floatArrayOf(154.50f, 2337.00f),
                "cubicTo" to floatArrayOf(154.50f, 2329.00f, 145.50f, 2326.00f, 144.50f, 2321.00f),
                "cubicTo" to floatArrayOf(144.00f, 2319.00f, 144.50f, 2317.00f, 147.00f, 2317.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(164.00f, 2335.50f),
                "lineTo" to floatArrayOf(166.00f, 2335.50f),
                "cubicTo" to floatArrayOf(168.21f, 2335.50f, 170.00f, 2337.29f, 170.00f, 2339.50f),
                "lineTo" to floatArrayOf(170.00f, 2356.50f),
                "cubicTo" to floatArrayOf(170.00f, 2358.71f, 168.21f, 2360.50f, 166.00f, 2360.50f),
                "lineTo" to floatArrayOf(164.00f, 2360.50f),
                "cubicTo" to floatArrayOf(161.79f, 2360.50f, 160.00f, 2358.71f, 160.00f, 2356.50f),
                "lineTo" to floatArrayOf(160.00f, 2339.50f),
                "cubicTo" to floatArrayOf(160.00f, 2337.29f, 161.79f, 2335.50f, 164.00f, 2335.50f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(164.00f, 2348.00f),
                "lineTo" to floatArrayOf(166.00f, 2348.00f),
                "cubicTo" to floatArrayOf(167.10f, 2348.00f, 168.00f, 2348.90f, 168.00f, 2350.00f),
                "lineTo" to floatArrayOf(168.00f, 2356.00f),
                "cubicTo" to floatArrayOf(168.00f, 2357.10f, 167.10f, 2358.00f, 166.00f, 2358.00f),
                "lineTo" to floatArrayOf(164.00f, 2358.00f),
                "cubicTo" to floatArrayOf(162.90f, 2358.00f, 162.00f, 2357.10f, 162.00f, 2356.00f),
                "lineTo" to floatArrayOf(162.00f, 2350.00f),
                "cubicTo" to floatArrayOf(162.00f, 2348.90f, 162.90f, 2348.00f, 164.00f, 2348.00f),
                "close" to floatArrayOf(),
            )

            private val CAMERA_BOX = floatArrayOf(957.0f, 2315.0f, 1027.0f, 2375.0f)
            private val CAMERA_OPS = arrayOf(
                "moveTo" to floatArrayOf(965.00f, 2325.00f),
                "lineTo" to floatArrayOf(972.00f, 2325.00f),
                "lineTo" to floatArrayOf(981.12f, 2315.88f),
                "cubicTo" to floatArrayOf(981.71f, 2315.29f, 982.41f, 2315.00f, 983.24f, 2315.00f),
                "lineTo" to floatArrayOf(1000.76f, 2315.00f),
                "cubicTo" to floatArrayOf(1001.59f, 2315.00f, 1002.29f, 2315.29f, 1002.88f, 2315.88f),
                "lineTo" to floatArrayOf(1012.00f, 2325.00f),
                "lineTo" to floatArrayOf(1019.00f, 2325.00f),
                "cubicTo" to floatArrayOf(1023.42f, 2325.00f, 1027.00f, 2328.58f, 1027.00f, 2333.00f),
                "lineTo" to floatArrayOf(1027.00f, 2367.00f),
                "cubicTo" to floatArrayOf(1027.00f, 2371.42f, 1023.42f, 2375.00f, 1019.00f, 2375.00f),
                "lineTo" to floatArrayOf(965.00f, 2375.00f),
                "cubicTo" to floatArrayOf(960.58f, 2375.00f, 957.00f, 2371.42f, 957.00f, 2367.00f),
                "lineTo" to floatArrayOf(957.00f, 2333.00f),
                "cubicTo" to floatArrayOf(957.00f, 2328.58f, 960.58f, 2325.00f, 965.00f, 2325.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(1011.00f, 2348.50f),
                "cubicTo" to floatArrayOf(1011.00f, 2358.72f, 1002.72f, 2367.00f, 992.50f, 2367.00f),
                "cubicTo" to floatArrayOf(982.28f, 2367.00f, 974.00f, 2358.72f, 974.00f, 2348.50f),
                "cubicTo" to floatArrayOf(974.00f, 2338.28f, 982.28f, 2330.00f, 992.50f, 2330.00f),
                "cubicTo" to floatArrayOf(1002.72f, 2330.00f, 1011.00f, 2338.28f, 1011.00f, 2348.50f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(1005.50f, 2348.50f),
                "cubicTo" to floatArrayOf(1005.50f, 2355.68f, 999.68f, 2361.50f, 992.50f, 2361.50f),
                "cubicTo" to floatArrayOf(985.32f, 2361.50f, 979.50f, 2355.68f, 979.50f, 2348.50f),
                "cubicTo" to floatArrayOf(979.50f, 2341.32f, 985.32f, 2335.50f, 992.50f, 2335.50f),
                "cubicTo" to floatArrayOf(999.68f, 2335.50f, 1005.50f, 2341.32f, 1005.50f, 2348.50f),
                "close" to floatArrayOf(),
            )
        }

        private val glyph = GlyphView(context)
        private val element = MaterialElement(context)
        private var action = NONE
        private var pendingLoader: ClassLoader? = null
        private var dressedW = 0
        private var dressedH = 0
        private var needsDress = false
        private val round = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val r = minOf(view.width, view.height) / 2f
                outline.setRoundRect(0, 0, view.width, view.height, r)
            }
        }

        init {
            clipChildren = false
            clipToOutline = true
            outlineProvider = round
            outlineAmbientShadowColor = Color.TRANSPARENT
            outlineSpotShadowColor = Color.TRANSPARENT
            element.scaleType = ImageView.ScaleType.FIT_XY
            element.clipToOutline = true
            element.shape = round
            // The element first, the glyph over it: the glass is drawn on the element and would
            // paint over a glyph underneath, which is how the icon went missing.
            addView(element, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(glyph, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun currentAction(): Int = action

        fun setAction(a: Int) {
            action = a
            glyph.setAction(a)
            isClickable = false
        }

        /** Defer dressing until laid out (>1x1) so MiBlur/HyperLight never binds to a 0x0 node. */
        fun dress(cl: ClassLoader?) {
            if (cl == null) return
            pendingLoader = cl
            if (width <= 1 || height <= 1 || element.width <= 1 || element.height <= 1) {
                needsDress = true
                return
            }
            try {
                MiniPlayerRuntime.material(element, cl, false, allowWithoutMiniPlayer = true)
                element.outlineProvider = round
                element.clipToOutline = true
                element.invalidateOutline()
                invalidateOutline()
                dressedW = width
                dressedH = height
                needsDress = false
                element.invalidate()
                glyph.invalidate()
                invalidate()
            } catch (t: Throwable) {
                Xp.w(TAG + "material unavailable: " + t)
            }
        }

        fun markDressStale() {
            needsDress = true
            dressedW = 0
            dressedH = 0
            if (width > 1 && height > 1) {
                pendingLoader?.let { dress(it) }
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            invalidateOutline()
            element.invalidateOutline()
            if (w > 1 && h > 1 && (needsDress || dressedW != w || dressedH != h)) {
                pendingLoader?.let { dress(it) }
            }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            val w = right - left
            val h = bottom - top
            if (w > 1 && h > 1 && element.width > 1 && element.height > 1 &&
                (needsDress || dressedW != w || dressedH != h)
            ) {
                pendingLoader?.let { dress(it) }
            }
        }

        fun setGlyphTint(color: Int?) {
            glyph.setTint(color)
        }

        /**
         * The glyph, drawn from the phone's own lock screen shortcut shapes and scaled into the
         * disc.
         *
         * Solid, with real holes: the torch's switch slot and the camera's lens ring are cut out of
         * the path rather than painted over, so the glass shows through them. White at a fixed
         * opacity, which is what leaves the wallpaper readable through the glyph.
         */
        private class GlyphView(context: Context) : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.WHITE
                alpha = GLYPH_ALPHA
            }
            private val cachedPath = Path()
            private var pathDirty = true
            private var action = NONE

            fun setAction(a: Int) {
                if (action == a) return
                action = a
                pathDirty = true
                invalidate()
            }

            fun setTint(color: Int?) {
                val target = color ?: Color.WHITE
                if (paint.color == target && paint.alpha == GLYPH_ALPHA) return
                paint.color = target
                paint.alpha = GLYPH_ALPHA
                invalidate()
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                pathDirty = true
                invalidate()
            }

            private fun rebuildPath(w: Float, h: Float) {
                cachedPath.reset()
                if (action == NONE || w <= 0f || h <= 0f) return
                val camera = action == CAMERA
                val box = if (camera) CAMERA_BOX else TORCH_BOX
                val ops = if (camera) CAMERA_OPS else TORCH_OPS
                val ratio = if (camera) CAMERA_RATIO else TORCH_RATIO
                val bw = box[2] - box[0]
                val bh = box[3] - box[1]
                val side = minOf(w, h) * ratio
                val k = side / maxOf(bw, bh)
                val ox = (w - bw * k) / 2f - box[0] * k
                val oy = (h - bh * k) / 2f - box[1] * k
                cachedPath.fillType = Path.FillType.EVEN_ODD
                for ((op, a) in ops) {
                    when (op) {
                        "moveTo" -> cachedPath.moveTo(a[0] * k + ox, a[1] * k + oy)
                        "lineTo" -> cachedPath.lineTo(a[0] * k + ox, a[1] * k + oy)
                        "cubicTo" -> cachedPath.cubicTo(
                            a[0] * k + ox, a[1] * k + oy, a[2] * k + ox, a[3] * k + oy,
                            a[4] * k + ox, a[5] * k + oy)
                        "close" -> cachedPath.close()
                    }
                }
                pathDirty = false
            }

            override fun onDraw(canvas: Canvas) {
                if (action == NONE) return
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                if (pathDirty) rebuildPath(w, h)
                canvas.drawPath(cachedPath, paint)
            }
        }
    }
}
