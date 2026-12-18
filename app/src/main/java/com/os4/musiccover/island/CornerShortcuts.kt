package com.os4.musiccover.island

import android.content.Context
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
import com.os4.musiccover.Settings
import com.os4.musiccover.Xp
import com.os4.musiccover.clock.ClockCollapse
import com.os4.musiccover.corner.CornerLayout
import com.os4.musiccover.shade.ShadeLayer
import java.lang.ref.WeakReference

/**
 * The lock screen's two bottom corner shortcuts.
 *
 * Each is a round glass disc with its glyph under the glass, the way a phone's shortcut disc is:
 * the islands never draw a glyph of their own and never dress a view they have not put through
 * the window first, and both of those are what made the first version of these look wrong.
 *
 * The glyphs are Pad Link's own vector paths, lifted from its APK - it draws them rather than
 * loading a system drawable, and the system drawables turned out to carry a round or opaque
 * background of their own.
 */
internal object CornerShortcuts {

    private const val TAG = "MCCorner: "
    private const val INJECTOR = "com.android.keyguard.injector.KeyguardBottomAreaInjector"
    private const val BOTTOM_VIEW = "mKeyguardBottomAreaView"

    /** How often the placement is looked at again; the split moves without announcing it. */
    private const val POLL_MS = 250L

    private var loader: ClassLoader? = null
    private var bottom: WeakReference<View>? = null
    private var overlay: FrameLayout? = null
    private var left: Disc? = null
    private var right: Disc? = null
    private var polling = false
    private var glyphsLogged = false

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

        syncHyperLight(ctx)

        val wantLeft = Settings.CORNER_LEFT.get()
        val wantRight = Settings.CORNER_RIGHT.get()
        if (wantLeft == Disc.NONE && wantRight == Disc.NONE) {
            drop(root)
            return
        }

        val dm = ctx.resources.displayMetrics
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
     * The panels' own expansion is the signal: ShadeLayer hooks both of them - the notification
     * panel's NotificationPanelExpansionAnimator and the control centre's expand delegate - and
     * keeps how far each is open, 0 shut. The stack's own state is still read alongside, because
     * it is what made the centre answer while nothing played, but it does not answer while music
     * does: with a track on, the stack reads STACK under a pulled-down centre as well (measured,
     * 2026-12-18). Main's view probe of the control centre is kept for a build where that hook is
     * not in.
     */
    private fun overlaid(): Boolean {
        if (ShadeLayer.expansion() > 0.01f) return true
        if (Main.controlCenterUp()) return true
        return stackState() == "LIST"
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
                val i = android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            } else if (action == Disc.TORCH) {
                Disc.toggleTorch(ctx)
            }
        } catch (t: Throwable) {
            Xp.w(TAG + "action $action failed: " + t)
        }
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
        return "live: screen=${dm?.widthPixels}x${dm?.heightPixels} plain=${!over}" +
            " split=${!over && ClockCollapse.padSplit()}" +
            " shade=${ShadeLayer.expansion()} cc=${Main.controlCenterUp()}" +
            " stack=${stackState()}" +
            " clockShown=${Main.sContainer?.isShown()} clockAlpha=${Main.sContainer?.alpha}" +
            " clockOnRight=${!ClockCollapse.padLyricsOnRight()}" +
            " glyphs=${Settings.CORNER_LEFT.get()}/${Settings.CORNER_RIGHT.get()}" +
            " || placed: $lastNote"
    }

    /** The hot reload's teardown: nothing of ours is left in the tree it inherited. */
    @JvmStatic
    fun retire() {        val o = overlay
        overlay = null
        left = null
        right = null
        bottom = null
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

            private val TORCH_BOX = floatArrayOf(112f, 110f, 188f, 254f)
            private val TORCH_OPS = arrayOf(
                "moveTo" to floatArrayOf(116.00f, 110.00f),
                "lineTo" to floatArrayOf(184.00f, 110.00f),
                "cubicTo" to floatArrayOf(186.21f, 110.00f, 188.00f, 111.79f, 188.00f, 114.00f),
                "lineTo" to floatArrayOf(188.00f, 118.00f),
                "cubicTo" to floatArrayOf(188.00f, 120.21f, 186.21f, 122.00f, 184.00f, 122.00f),
                "lineTo" to floatArrayOf(116.00f, 122.00f),
                "cubicTo" to floatArrayOf(113.79f, 122.00f, 112.00f, 120.21f, 112.00f, 118.00f),
                "lineTo" to floatArrayOf(112.00f, 114.00f),
                "cubicTo" to floatArrayOf(112.00f, 111.79f, 113.79f, 110.00f, 116.00f, 110.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(116.00f, 126.00f),
                "lineTo" to floatArrayOf(184.00f, 126.00f),
                "lineTo" to floatArrayOf(167.00f, 158.00f),
                "lineTo" to floatArrayOf(167.00f, 244.00f),
                "cubicTo" to floatArrayOf(167.00f, 250.00f, 162.00f, 254.00f, 157.00f, 254.00f),
                "lineTo" to floatArrayOf(143.00f, 254.00f),
                "cubicTo" to floatArrayOf(138.00f, 254.00f, 133.00f, 250.00f, 133.00f, 244.00f),
                "lineTo" to floatArrayOf(133.00f, 158.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(150.00f, 168.00f),
                "cubicTo" to floatArrayOf(154.42f, 168.00f, 158.00f, 176.95f, 158.00f, 188.00f),
                "cubicTo" to floatArrayOf(158.00f, 199.05f, 154.42f, 208.00f, 150.00f, 208.00f),
                "cubicTo" to floatArrayOf(145.58f, 208.00f, 142.00f, 199.05f, 142.00f, 188.00f),
                "cubicTo" to floatArrayOf(142.00f, 176.95f, 145.58f, 168.00f, 150.00f, 168.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(154.00f, 196.00f),
                "cubicTo" to floatArrayOf(154.00f, 198.21f, 152.21f, 200.00f, 150.00f, 200.00f),
                "cubicTo" to floatArrayOf(147.79f, 200.00f, 146.00f, 198.21f, 146.00f, 196.00f),
                "cubicTo" to floatArrayOf(146.00f, 193.79f, 147.79f, 192.00f, 150.00f, 192.00f),
                "cubicTo" to floatArrayOf(152.21f, 192.00f, 154.00f, 193.79f, 154.00f, 196.00f),
                "close" to floatArrayOf(),
            )

            private val CAMERA_BOX = floatArrayOf(78f, 116f, 222f, 232f)
            private val CAMERA_OPS = arrayOf(
                "moveTo" to floatArrayOf(94.00f, 128.00f),
                "lineTo" to floatArrayOf(126.00f, 128.00f),
                "lineTo" to floatArrayOf(126.00f, 132.00f),
                "cubicTo" to floatArrayOf(126.00f, 122.00f, 132.00f, 116.00f, 142.00f, 116.00f),
                "lineTo" to floatArrayOf(158.00f, 116.00f),
                "cubicTo" to floatArrayOf(168.00f, 116.00f, 174.00f, 122.00f, 174.00f, 132.00f),
                "lineTo" to floatArrayOf(174.00f, 128.00f),
                "lineTo" to floatArrayOf(206.00f, 128.00f),
                "cubicTo" to floatArrayOf(214.84f, 128.00f, 222.00f, 135.16f, 222.00f, 144.00f),
                "lineTo" to floatArrayOf(222.00f, 216.00f),
                "cubicTo" to floatArrayOf(222.00f, 224.84f, 214.84f, 232.00f, 206.00f, 232.00f),
                "lineTo" to floatArrayOf(94.00f, 232.00f),
                "cubicTo" to floatArrayOf(85.16f, 232.00f, 78.00f, 224.84f, 78.00f, 216.00f),
                "lineTo" to floatArrayOf(78.00f, 144.00f),
                "cubicTo" to floatArrayOf(78.00f, 135.16f, 85.16f, 128.00f, 94.00f, 128.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(185.00f, 180.00f),
                "cubicTo" to floatArrayOf(185.00f, 199.33f, 169.33f, 215.00f, 150.00f, 215.00f),
                "cubicTo" to floatArrayOf(130.67f, 215.00f, 115.00f, 199.33f, 115.00f, 180.00f),
                "cubicTo" to floatArrayOf(115.00f, 160.67f, 130.67f, 145.00f, 150.00f, 145.00f),
                "cubicTo" to floatArrayOf(169.33f, 145.00f, 185.00f, 160.67f, 185.00f, 180.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(175.00f, 180.00f),
                "cubicTo" to floatArrayOf(175.00f, 193.81f, 163.81f, 205.00f, 150.00f, 205.00f),
                "cubicTo" to floatArrayOf(136.19f, 205.00f, 125.00f, 193.81f, 125.00f, 180.00f),
                "cubicTo" to floatArrayOf(125.00f, 166.19f, 136.19f, 155.00f, 150.00f, 155.00f),
                "cubicTo" to floatArrayOf(163.81f, 155.00f, 175.00f, 166.19f, 175.00f, 180.00f),
                "close" to floatArrayOf(),
                "moveTo" to floatArrayOf(168.00f, 180.00f),
                "cubicTo" to floatArrayOf(168.00f, 189.94f, 159.94f, 198.00f, 150.00f, 198.00f),
                "cubicTo" to floatArrayOf(140.06f, 198.00f, 132.00f, 189.94f, 132.00f, 180.00f),
                "cubicTo" to floatArrayOf(132.00f, 170.06f, 140.06f, 162.00f, 150.00f, 162.00f),
                "cubicTo" to floatArrayOf(159.94f, 162.00f, 168.00f, 170.06f, 168.00f, 180.00f),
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

        /** The glyph, drawn from Pad Link's paths and scaled into the disc. */
        private class GlyphView(context: Context) : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = Color.WHITE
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
                val box = if (action == CAMERA) CAMERA_BOX else TORCH_BOX
                val ops = if (action == CAMERA) CAMERA_OPS else TORCH_OPS
                val bw = box[2] - box[0]
                val bh = box[3] - box[1]
                // The glyph's own box, centred in the disc with a margin, longest side fitted.
                val side = minOf(w, h) * 0.44f
                val k = side / maxOf(bw, bh)
                val ox = (w - bw * k) / 2f - box[0] * k
                val oy = (h - bh * k) / 2f - box[1] * k
                paint.strokeWidth = maxOf(1.5f, side * 0.07f)
                // Semi-transparent, and less so than the glass it sits on: the glyph has to read
                // against whatever the glass is showing through.
                paint.alpha = 235
                val path = Path()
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
