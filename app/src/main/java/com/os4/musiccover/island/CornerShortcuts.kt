package com.os4.musiccover.island

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import com.os4.musiccover.Gen
import com.os4.musiccover.Main
import com.os4.musiccover.PadLayout
import com.os4.musiccover.Settings
import com.os4.musiccover.Xp
import com.os4.musiccover.clock.ClockCollapse
import com.os4.musiccover.corner.CornerLayout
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

    /** How often the placement is looked at again; the split moves without announcing it. */
    private const val POLL_MS = 250L

    private var loader: ClassLoader? = null
    private var bottom: WeakReference<View>? = null

    /** The bottom area's injector, for the camera launch it already has. */
    private var owner: WeakReference<Any>? = null

    /** The notification panel's controller, the only live reading of the shade there is. */
    private var panelRef: WeakReference<Any>? = null
    private var overlay: FrameLayout? = null
    private var left: Disc? = null
    private var right: Disc? = null
    private var polling = false
    private var glyphsLogged = false
    private var lastFire = "none"

    private var placedLeft = Int.MIN_VALUE
    private var placedRight = Int.MIN_VALUE
    private var placedSplit = -1
    private var placedX0 = Int.MIN_VALUE
    private var placedX1 = Int.MIN_VALUE
    private var syncedWanted = -1
    private var lastNote = "not placed yet"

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
        Settings.CORNER_LEFT.then { rebuild() }
        Settings.CORNER_RIGHT.then { rebuild() }
    }

    private fun rebuild() {
        val base = bottom?.get() ?: return
        if (!base.isAttachedToWindow) return
        val root = base.rootView as? ViewGroup ?: return
        val ctx = root.context
        val dm = ctx.resources.displayMetrics

        // A pad's own two discs, and in landscape only. A phone already has its own shortcut discs
        // and would wear two pairs; nothing here is laid out for anything but the split either.
        if (!padScreen(dm)) {
            clear(root)
            return
        }
        if (!PadLayout.isPadLandscape(dm.widthPixels, dm.heightPixels, dm.density)) {
            // Portrait, or a foldable that is not a pad in landscape: nothing to wear, but keep
            // looking, so a rotation back to landscape brings them again.
            clear(root)
            poll()
            return
        }

        syncHyperLight(ctx)

        val wantLeft = Settings.CORNER_LEFT.get()
        val wantRight = Settings.CORNER_RIGHT.get()
        if (wantLeft == Disc.NONE && wantRight == Disc.NONE) {
            drop(root)
            return
        }

        // Two behaviours, as the lock screen and the surfaces over it ask for different things:
        // on the plain lock screen the buttons follow the split; under the control centre or the
        // notification centre they stay at the screen's own corners. The glyph is worn either way.
        val plain = !overlaid()
        val split = plain && ClockCollapse.padSplit()
        val rects = CornerLayout.place(
            dm.widthPixels, dm.heightPixels, dm.density, split, !ClockCollapse.padLyricsOnRight())
        if (rects.size < 2) return

        if (wantLeft == placedLeft && wantRight == placedRight && (if (split) 1 else 0) == placedSplit
            && rects[0].left == placedX0 && rects[1].left == placedX1) {
            poll()
            return
        }
        placedLeft = wantLeft
        placedRight = wantRight
        placedSplit = if (split) 1 else 0
        placedX0 = rects[0].left
        placedX1 = rects[1].left
        Xp.log(TAG + "placed: screen=${dm.widthPixels}x${dm.heightPixels} plain=$plain" +
            " split=$split shade=${ShadeLayer.expansion()} stack=${stackState()}" +
            " cc=${Main.controlCenterUp()}" +
            " clockShown=${Main.sContainer?.isShown()} clockAlpha=${Main.sContainer?.alpha}" +
            " clockOnRight=${!ClockCollapse.padLyricsOnRight()}" +
            " left=${rects[0].left}..${rects[0].right} right=${rects[1].left}..${rects[1].right}")
        lastNote = "screen=${dm.widthPixels}x${dm.heightPixels} plain=$plain split=$split" +
            " shade=${ShadeLayer.expansion()} stack=${stackState()} cc=${Main.controlCenterUp()}" +
            " clockShown=${Main.sContainer?.isShown()} clockAlpha=${Main.sContainer?.alpha}" +
            " clockOnRight=${!ClockCollapse.padLyricsOnRight()}" +
            " left=${rects[0].left}..${rects[0].right} right=${rects[1].left}..${rects[1].right}" +
            " glyphs=${Settings.CORNER_LEFT.get()}/${Settings.CORNER_RIGHT.get()}"

        val host = overlay(root)
        if (!glyphsLogged) {
            glyphsLogged = true
            Xp.log(TAG + "glyphs: pad link vector paths, drawn over the glass")
        }
        place(host, disc(host, 0), rects[0], wantLeft, ctx)
        place(host, disc(host, 1), rects[1], wantRight, ctx)
        poll()
    }

    /**
     * True while the control centre or the notification centre is over the lock screen.
     *
     * The notification panel's own bar state is the reading: it is a live field, so it says what
     * is in front now. The expansion ShadeLayer keeps is not - the OEM force-closes the panel on
     * some paths without writing the last value back, and a lock screen with no panel over it then
     * read 1.0 for the rest of the process (measured 2026-12-18, `op corners` on a plain lock
     * screen). The stack's LIST is still read, because it is what made the centre answer while
     * nothing played; it does not answer while music does.
     */
    private fun overlaid(): Boolean {
        if (Main.controlCenterUp()) return true
        if (stackState() == "LIST") return true
        val bar = panelBar()
        return if (bar != null) bar != BAR_KEYGUARD else ShadeLayer.expansion() > 0.01f
    }

    /** The panel controller's StatusBarState, or null when there is no controller to ask. */
    private fun panelBar(): Int? = try {
        val self = panelRef?.get() ?: return null
        Xp.getObjectField(self, "mBarState") as? Int
    } catch (t: Throwable) {
        null
    }

    /** Whether this is a pad at all, whichever way it is held. */
    private fun padScreen(dm: android.util.DisplayMetrics): Boolean {
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0 || dm.density <= 0f) return false
        return minOf(dm.widthPixels, dm.heightPixels) / dm.density >= PadLayout.MIN_TABLET_SW_DP
    }

    /** The notification stack's own state, or what it could not be read as. */
    private fun stackState(): String = try {
        NumState.state() ?: "unread"
    } catch (t: Throwable) {
        "threw"
    }

    private fun poll() {
        if (polling) return
        polling = true
        tick()
    }

    private fun tick() {
        Gen.postDelayed({
            val base = bottom?.get()
            if (base == null || !base.isAttachedToWindow || !Gen.live()) {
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
     * Starts or stops HyperLight's SFG client to match the switch. The islands ask for this
     * themselves and a Pad has none, so nothing had ever started it and applyIsland answered
     * false for want of a client.
     */
    private fun syncHyperLight(ctx: Context) {
        val want = hyperLightWanted(ctx)
        if (want == syncedWanted) return
        syncedWanted = want
        HyperLightBridge.syncEnabled(ctx, want == 1) {
            placedLeft = Int.MIN_VALUE
            rebuild()
        }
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
        val lp = FrameLayout.LayoutParams(rect.width(), rect.height())
        lp.leftMargin = rect.left
        lp.topMargin = rect.top
        if (disc.parent === host) disc.layoutParams = lp else host.addView(disc, lp)
        disc.setOnClickListener { fire(ctx, action) }
        disc.dress(loader)
    }

    private fun fire(ctx: Context, action: Int) {
        try {
            if (action == Disc.CAMERA) {
                val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launch(i, ctx)
            } else if (action == Disc.TORCH) {
                Disc.toggleTorch(ctx)
            }
        } catch (t: Throwable) {
            Xp.w(TAG + "action $action failed: " + t)
        }
    }

    /**
     * Opens the camera the way the lock screen's own shortcut does.
     *
     * A phone's lock screen camera comes up over the keyguard and leaves the device locked; the
     * OEM's own launch is what does that, so it is the one to call. Nothing here takes the keyguard
     * down: an unlock behind a lock screen shortcut would be a way past the PIN.
     */
    private fun launch(intent: Intent, ctx: Context) {
        val m = oemCameraMethod()
        if (m != null) {
            try {
                m.isAccessible = true
                m.invoke(owner?.get())
                lastFire = "bottom area ${m.name}"
                return
            } catch (t: Throwable) {
                Xp.w(TAG + "the bottom area's ${m.name} failed: " + t)
            }
        }
        ctx.startActivity(intent)
        lastFire = if (m == null) "started" else "started, ${m.name} failed"
    }

    /**
     * The bottom area's own camera launch: a no-argument method whose name says it starts one.
     *
     * Only a name that can mean nothing but starting the camera is taken - a view updater or a
     * getter is left alone - and the probe lists every camera method there is, so a name this
     * does not take is visible rather than silently missing.
     */
    private fun oemCameraMethod(): java.lang.reflect.Method? {
        val self = owner?.get() ?: return null
        var c: Class<*>? = self.javaClass
        while (c != null) {
            for (m in c.declaredMethods) {
                if (m.parameterCount != 0 || m.returnType != Void.TYPE) continue
                val n = m.name.lowercase()
                if (!n.contains("camera")) continue
                if (!n.contains("launch") && !n.contains("start") && !n.contains("open")) continue
                return m
            }
            c = c.superclass
        }
        return null
    }

    /** Every camera method the bottom area and its view have, for `op corners`. */
    private fun cameraMethods(): String {
        val names = LinkedHashSet<String>()
        for (target in listOfNotNull(owner?.get(), bottom?.get())) {
            var c: Class<*>? = target.javaClass
            while (c != null) {
                for (m in c.declaredMethods) {
                    if (m.name.lowercase().contains("camera")) {
                        names.add(m.name + "/" + m.parameterCount)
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
        // Not clickable: a touch that misses both discs has to reach the lock screen under it.
        made.isClickable = false
        made.isFocusable = false
        host.addView(made, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay = made
        return made
    }

    private fun drop(host: ViewGroup) {
        val o = overlay
        overlay = null
        left = null
        right = null
        if (o != null && o.parent === host) host.removeView(o)
    }

    /** Takes the discs off and forgets what was placed, so the next one is placed afresh. */
    private fun clear(host: ViewGroup) {
        drop(host)
        placedLeft = Int.MIN_VALUE
        placedRight = Int.MIN_VALUE
        placedSplit = -1
        placedX0 = Int.MIN_VALUE
        placedX1 = Int.MIN_VALUE
    }

    /**
     * What the corners are doing now, and what the last placement decided, for `op corners`.
     *
     * Both halves, because an unchanged placement is not placed again: the note alone says
     * nothing about a state the buttons are sitting in unchanged, which is exactly what a centre
     * pulled down over a lock screen that was already split looks like.
     */
    @JvmStatic
    fun describe(): String {
        val dm = bottom?.get()?.rootView?.context?.resources?.displayMetrics
        val over = overlaid()
        return "live: screen=${dm?.widthPixels}x${dm?.heightPixels}" +
            " pad=${dm != null && padScreen(dm)}" +
            " plain=${!over} split=${!over && ClockCollapse.padSplit()}" +
            " bar=${panelBar() ?: "none"} shade=${ShadeLayer.expansion()}" +
            " cc=${Main.controlCenterUp()} stack=${stackState()}" +
            " clockShown=${Main.sContainer?.isShown()} clockAlpha=${Main.sContainer?.alpha}" +
            " clockOnRight=${!ClockCollapse.padLyricsOnRight()}" +
            " glyphs=${Settings.CORNER_LEFT.get()}/${Settings.CORNER_RIGHT.get()}" +
            " fire=$lastFire camera=[${cameraMethods()}] || placed: $lastNote"
    }

    /** The hot reload's teardown: nothing of ours is left in the tree it inherited. */
    @JvmStatic
    fun retire() {        val o = overlay
        overlay = null
        left = null
        right = null
        bottom = null
        owner = null
        panelRef = null
        syncedWanted = -1
        polling = false
        val parent = o?.parent as? ViewGroup
        if (parent != null) parent.removeView(o)
    }

    /**
     * One corner shortcut: a round glass disc with its glyph under the glass.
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


            private var torchOn = false

            fun toggleTorch(ctx: Context) {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE)
                    as? android.hardware.camera2.CameraManager ?: return
                var id: String? = null
                for (c in cm.cameraIdList) {
                    val flash = cm.getCameraCharacteristics(c)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)
                    if (flash != null && flash) {
                        id = c
                        break
                    }
                }
                if (id == null) {
                    Xp.w(TAG + "no camera with a flash on this device")
                    return
                }
                torchOn = !torchOn
                cm.setTorchMode(id, torchOn)
            }
        }

        private val glyph = GlyphView(context)
        private val element = MaterialElement(context)
        private var action = NONE

        init {
            clipChildren = false
            // The element first, the glyph over it: the glass is drawn on the element and would
            // paint over a glyph underneath, which is how the icon went missing.
            addView(element, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(glyph, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            // Round at rest, as ShortcutDisc is: the glass draws its rim along this outline.
            val round = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val r = minOf(view.width, view.height) / 2f
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
            outlineProvider = round
            element.shape = round
        }

        fun setAction(a: Int) {
            action = a
            glyph.setAction(a)
            isClickable = a != NONE
        }

        /** The module's own material path, the one the islands and the phone's discs go through. */
        fun dress(cl: ClassLoader?) {
            if (cl == null) return
            try {
                MiniPlayerRuntime.material(element, cl, false)
            } catch (t: Throwable) {
                Xp.w(TAG + "material unavailable: " + t)
            }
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
            private var action = NONE

            fun setAction(a: Int) {
                action = a
                invalidate()
            }

            override fun onDraw(canvas: Canvas) {
                if (action == NONE) return
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0 || h <= 0) return
                val camera = action == CAMERA
                val box = if (camera) CAMERA_BOX else TORCH_BOX
                val ops = if (camera) CAMERA_OPS else TORCH_OPS
                val ratio = if (camera) CAMERA_RATIO else TORCH_RATIO
                val bw = box[2] - box[0]
                val bh = box[3] - box[1]
                // The glyph's own box, centred in the disc, its longest side at the phone's share.
                val side = minOf(w, h) * ratio
                val k = side / maxOf(bw, bh)
                val ox = (w - bw * k) / 2f - box[0] * k
                val oy = (h - bh * k) / 2f - box[1] * k
                val path = Path()
                path.fillType = Path.FillType.EVEN_ODD
                for ((op, a) in ops) {
                    when (op) {
                        "moveTo" -> path.moveTo(a[0] * k + ox, a[1] * k + oy)
                        "lineTo" -> path.lineTo(a[0] * k + ox, a[1] * k + oy)
                        "cubicTo" -> path.cubicTo(
                            a[0] * k + ox, a[1] * k + oy, a[2] * k + ox, a[3] * k + oy,
                            a[4] * k + ox, a[5] * k + oy)
                        "close" -> path.close()
                    }
                }
                canvas.drawPath(path, paint)
            }
        }
    }
}
