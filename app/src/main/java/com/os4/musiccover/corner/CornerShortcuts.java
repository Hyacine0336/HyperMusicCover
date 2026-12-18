package com.os4.musiccover.corner;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.os4.musiccover.Gen;
import com.os4.musiccover.Main;
import com.os4.musiccover.Settings;
import com.os4.musiccover.Xp;
import com.os4.musiccover.clock.ClockCollapse;
import com.os4.musiccover.island.HyperLightBridge;
import com.os4.musiccover.island.IslandMaterial;
import com.os4.musiccover.island.MiniPlayerConfig;
import com.os4.musiccover.island.MiniPlayerRuntime;

import org.json.JSONObject;

import kotlin.Unit;
import kotlin.jvm.functions.Function0;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The lock screen's two bottom corner shortcuts.
 *
 * They hang off the keyguard's bottom area: the OEM calls updateIcons() whenever it rebuilds that
 * area, which is when ours are rebuilt too. Where they stand follows the Pad landscape split (see
 * {@link CornerLayout}) and what they do is the two settings, so a change of either is picked up
 * on the next rebuild rather than through a listener of our own.
 */
public final class CornerShortcuts {

    private static final String TAG = "MCCorner: ";
    private static final String INJECTOR =
            "com.android.keyguard.injector.KeyguardBottomAreaInjector";
    private static final String BOTTOM_VIEW = "mKeyguardBottomAreaView";

    /** How long to wait for the OEM's recipe before trying again, and how often. */
    private static final long RETRY_MS = 200L;
    private static final int RETRIES = 5;

    /**
     * How often the placement is looked at again. The split comes and goes with the music and
     * nothing the OEM does announces it, so the buttons would otherwise keep the place they were
     * put when updateIcons() last ran.
     */
    private static final long POLL_MS = 250L;

    private static volatile ClassLoader sLoader;
    private static volatile WeakReference<View> sBottom;
    private static volatile FrameLayout sOverlay;
    private static volatile CornerButton sLeft;
    private static volatile CornerButton sRight;
    private static volatile boolean sTorchOn;
    private static volatile boolean sGlyphsLogged;
    private static volatile boolean sPolling;

    /** What the buttons were last put at, so a look that finds nothing new places nothing. */
    private static volatile int sPlacedLeft = Integer.MIN_VALUE;
    private static volatile int sPlacedRight = Integer.MIN_VALUE;
    private static volatile int sPlacedSplit = -1;
    private static volatile int sPlacedX0 = Integer.MIN_VALUE;
    private static volatile int sPlacedX1 = Integer.MIN_VALUE;

    /** What HyperLight was last asked for: -1 before the first ask. */
    private static volatile int sSyncedWanted = -1;

    /** Views whose glass is still being waited for, so a rebuild does not queue a second round. */
    private static final Map<View, Boolean> sRetrying =
            Collections.synchronizedMap(new WeakHashMap<View, Boolean>());

    private CornerShortcuts() {}

    /** Hooks the bottom area the shortcuts hang off. */
    public static void install(ClassLoader cl) {
        sLoader = cl;
        try {
            Class<?> injector = Xp.findClass(INJECTOR, cl);
            Xp.hookAll("sysui.corner.update_icons", injector, "updateIcons", chain -> {
                Object result = chain.proceed();
                if (!Gen.live()) return result;
                try {
                    Object self = chain.getThisObject();
                    View bottom = self == null ? null : (View) Xp.getObjectField(self, BOTTOM_VIEW);
                    if (bottom != null) sBottom = new WeakReference<>(bottom);
                    rebuild();
                } catch (Throwable t) {
                    Xp.w(TAG + "rebuild failed: " + t);
                }
                return result;
            });
            Xp.log(TAG + "hooked " + INJECTOR + ".updateIcons");
        } catch (Throwable t) {
            Xp.w(TAG + "no " + INJECTOR + ", corner shortcuts stay off: " + t);
        }
    }

    /** The two settings, each rebuilding on its own change. */
    public static void bindSettings() {
        Settings.CORNER_LEFT.then(c -> rebuild());
        Settings.CORNER_RIGHT.then(c -> rebuild());
    }

    /** Puts both buttons where the split says they go, or takes them away when neither is wanted. */
    private static void rebuild() {
        View bottom = sBottom == null ? null : sBottom.get();
        if (bottom == null || !bottom.isAttachedToWindow()) return;
        View root = bottom.getRootView();
        if (!(root instanceof ViewGroup)) return;
        ViewGroup host = (ViewGroup) root;
        Context ctx = host.getContext();
        syncHyperLight(ctx);

        int left = Settings.CORNER_LEFT.get();
        int right = Settings.CORNER_RIGHT.get();
        if (left == CornerButton.NONE && right == CornerButton.NONE) {
            drop(host);
            return;
        }

        android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        // The control centre lies over the lock screen rather than being a part of it, so the
        // buttons stay where the pad puts them instead of following the split under it.
        boolean split = ClockCollapse.padSplit() && !Main.controlCenterUp();
        CornerLayout.Rect[] rects = CornerLayout.place(
                dm.widthPixels, dm.heightPixels, dm.density,
                split, !ClockCollapse.padLyricsOnRight());
        if (rects.length < 2) return;

        // Nothing to do when the place and the actions are what they already are: re-dressing
        // the glass on every look would fight the material it is wearing.
        if (left == sPlacedLeft && right == sPlacedRight && (split ? 1 : 0) == sPlacedSplit
                && rects[0].left == sPlacedX0 && rects[1].left == sPlacedX1) {
            poll();
            return;
        }
        sPlacedLeft = left;
        sPlacedRight = right;
        sPlacedSplit = split ? 1 : 0;
        sPlacedX0 = rects[0].left;
        sPlacedX1 = rects[1].left;
        Xp.log(TAG + "placed: screen=" + dm.widthPixels + "x" + dm.heightPixels
                + " split=" + split + " clockOnRight=" + !ClockCollapse.padLyricsOnRight()
                + " left=" + rects[0].left + ".." + rects[0].right
                + " right=" + rects[1].left + ".." + rects[1].right
                + " top=" + rects[0].top);

        FrameLayout overlay = overlay(host);
        Drawable[] oem = oemIcons(bottom, ctx);
        if (!sGlyphsLogged) {
            sGlyphsLogged = true;
            Xp.log(TAG + "glyphs: oemLeft=" + (oem[0] != null) + " oemRight=" + (oem[1] != null)
                    + " camera=" + CornerButton.resolvedIconName(ctx, CornerButton.CAMERA)
                    + " torch=" + CornerButton.resolvedIconName(ctx, CornerButton.TORCH)
                    + " blur=" + dimen(ctx, "notification_glass_small_blur_max_radius", 36)
                    + "/" + dimen(ctx, "notification_glass_big_blur_max_radius", 500));
        }
        place(overlay, button(overlay, 0), rects[0], left, oem[0], ctx);
        place(overlay, button(overlay, 1), rects[1], right, oem[1], ctx);
        poll();
    }

    /**
     * The lock screen's own pictures for its two shortcuts, when this device has them.
     *
     * The islands never load a glyph of their own: the buttons are the lock screen's, drawn as
     * ever, and only a glass disc goes on top. Taking the picture off the same views is what
     * makes these buttons carry the same icon the phone's shortcuts do.
     */
    private static Drawable[] oemIcons(View bottom, Context ctx) {
        return new Drawable[]{
                oemIcon(bottom, ctx, new String[]{
                        "shortcut_view_left", "shortcut_view_left_layout", "left_shortcut"}),
                oemIcon(bottom, ctx, new String[]{
                        "shortcut_view_right", "shortcut_view_right_layout", "right_shortcut"}),
        };
    }

    private static Drawable oemIcon(View root, Context ctx, String[] names) {
        for (String name : names) {
            try {
                int id = ctx.getResources().getIdentifier(name, "id", "com.android.systemui");
                if (id == 0) continue;
                View v = root.findViewById(id);
                if (v == null) continue;
                Drawable d = findDrawable(v);
                if (d != null) return d.mutate();
            } catch (Throwable ignored) {
                // Try the next name; a view that will not answer is the same as one not there.
            }
        }
        return null;
    }

    private static Drawable findDrawable(View v) {
        if (v instanceof ImageView) {
            Drawable d = ((ImageView) v).getDrawable();
            if (d != null) return d;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                Drawable d = findDrawable(g.getChildAt(i));
                if (d != null) return d;
            }
        }
        return null;
    }

    /**
     * Looks at the placement again shortly, until the bottom area goes away. Cheap enough to
     * leave running: one place() of two rects and a comparison, four times a second, and only
     * while the keyguard's bottom area is on screen.
     */
    private static void poll() {
        if (sPolling) return;
        sPolling = true;
        tick();
    }

    private static void tick() {
        Gen.postDelayed(() -> {
            View bottom = sBottom == null ? null : sBottom.get();
            if (bottom == null || !bottom.isAttachedToWindow() || !Gen.live()) {
                sPolling = false;
                return;
            }
            try {
                rebuild();
            } catch (Throwable t) {
                Xp.w(TAG + "poll failed: " + t);
            }
            tick();
        }, POLL_MS);
    }

    /** The same button across rebuilds, so what it already wears is still there to be kept. */
    private static CornerButton button(FrameLayout overlay, int index) {
        CornerButton b = index == 0 ? sLeft : sRight;
        if (b != null && b.getParent() == overlay) return b;
        b = new CornerButton(overlay.getContext());
        if (index == 0) sLeft = b; else sRight = b;
        return b;
    }

    private static void place(FrameLayout overlay, CornerButton button, CornerLayout.Rect rect,
                              int action, Drawable oemIcon, Context ctx) {
        button.setAction(action, oemIcon);
        if (action == CornerButton.NONE) {
            button.setVisibility(View.GONE);
            return;
        }
        button.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(rect.width(), rect.height());
        lp.leftMargin = rect.left;
        lp.topMargin = rect.top;
        if (button.getParent() == overlay) {
            button.setLayoutParams(lp);
        } else {
            overlay.addView(button, lp);
        }
        button.setOnClickListener(v -> fire(ctx, action));
        dress(button, ctx);
    }

    /**
     * Starts or stops HyperLight's SFG client to match the switch.
     *
     * The islands ask for this themselves, and on a Pad there are none - so nothing had ever
     * started the client, {@code applyIsland} answered false for want of one, and the buttons
     * wore the OEM material or a plain fill instead of HyperLight's soft glass.
     */
    private static void syncHyperLight(Context ctx) {
        int want = hyperLightWanted(ctx) ? 1 : 0;
        if (want == sSyncedWanted) return;
        sSyncedWanted = want;
        HyperLightBridge.INSTANCE.syncEnabled(ctx, want == 1, new Function0<Unit>() {
            @Override
            public Unit invoke() {
                // The snapshot changed under the glass already worn: dress it again.
                sPlacedLeft = Integer.MIN_VALUE;
                rebuild();
                return Unit.INSTANCE;
            }
        });
    }

    private static boolean hyperLightWanted(Context ctx) {
        try {
            return new JSONObject(MiniPlayerRuntime.configJson(ctx))
                    .optBoolean(MiniPlayerConfig.HYPERLIGHT_GLASS);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * HyperLight's SFG soft glass when it is there, the OEM's own material when it is not, and a
     * plain fill when neither can be read yet - the same order the islands fall back in.
     *
     * A miss is not final: the attempt that failed has just asked SystemUI to apply its effect
     * once more, and the recipe that comes back is what the next try wears. Without the retries
     * the buttons would sit on a plain fill until the OEM happened to call updateIcons() again.
     */
    private static void dress(CornerButton button, Context ctx) {
        if (tryDress(button, ctx)) return;
        if (Boolean.TRUE.equals(sRetrying.get(button))) return;
        sRetrying.put(button, Boolean.TRUE);
        retryDress(button, ctx, 1);
    }

    private static void retryDress(CornerButton button, Context ctx, int attempt) {
        if (attempt > RETRIES) {
            sRetrying.remove(button);
            return;
        }
        Gen.postDelayed(() -> {
            if (!button.isAttachedToWindow() || tryDress(button, ctx)) {
                sRetrying.remove(button);
                return;
            }
            retryDress(button, ctx, attempt + 1);
        }, RETRY_MS);
    }

    private static boolean tryDress(CornerButton button, Context ctx) {
        ImageView glass = button.glass();
        try {
            // A plain fill left by an earlier attempt would be drawn over the glass.
            glass.setImageDrawable(null);
            int small = dimen(ctx, "notification_glass_small_blur_max_radius", 36);
            int big = dimen(ctx, "notification_glass_big_blur_max_radius", 500);
            // The button is the glass view's container, the way a notification row is the
            // island's: the blur has to be put through the window before anything shows, which
            // is why the islands do this and why the glass only showed under the control centre.
            applyContainerBlur(ctx, button, small, big);
            boolean worn = HyperLightBridge.INSTANCE.applyIsland(
                    glass, button,
                    IslandMaterial.INSTANCE.currentGlassParams(ctx),
                    IslandMaterial.INSTANCE.currentBlendColors(ctx),
                    small, big, 100, 0f,
                    IslandMaterial.INSTANCE.isLightWallpaper(),
                    IslandMaterial.INSTANCE.isFullAod());
            if (!worn) {
                HyperLightBridge.INSTANCE.clearView(glass, button);
                IslandMaterial.INSTANCE.replay(glass, sLoader);
            }
            return true;
        } catch (Throwable t) {
            Xp.log(TAG + "glass not ready: " + t);
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(0x9E1F2324);
            glass.setImageDrawable(fill);
            return false;
        }
    }

    /**
     * What MiniPlayerRuntime.material() does to an island's container before dressing the island
     * itself: blur mode 1 and the notification container's radius through the window, then the
     * window blur type - without that last one the glass has no backdrop to blur and only shows
     * when something else, the control centre, has opened the window's blur.
     */
    private static void applyContainerBlur(Context ctx, View container, int small, int big) {
        try {
            Class<?> util = Class.forName(
                    "com.android.systemui.statusbar.notification.utils.NotificationUtil",
                    false, sLoader);
            util.getMethod("applyContainerViewBlur", Context.class, View.class,
                    int.class, int.class, boolean.class)
                    .invoke(null, ctx, container, 0, 0, false);
        } catch (Throwable t) {
            Xp.log(TAG + "applyContainerViewBlur unavailable: " + t);
        }
        try {
            View.class.getMethod("setMiGlassBlurRadius", int.class, int.class)
                    .invoke(container, small, big);
        } catch (Throwable t) {
            Xp.log(TAG + "container setMiGlassBlurRadius unavailable: " + t);
        }
        try {
            Class.forName("miuix.core.util.MiuiBlurUtils", false, sLoader)
                    .getMethod("setMiBlurWinType", View.class)
                    .invoke(null, container);
        } catch (Throwable t) {
            Xp.log(TAG + "setMiBlurWinType unavailable: " + t);
        }
    }

    /** One of SystemUI's dimensions, or the fallback the islands use when it is not there. */
    private static int dimen(Context ctx, String name, int fallback) {
        try {
            int id = ctx.getResources().getIdentifier(name, "dimen", "com.android.systemui");
            return id == 0 ? fallback : ctx.getResources().getDimensionPixelSize(id);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static void fire(Context ctx, int action) {
        try {
            if (action == CornerButton.CAMERA) {
                Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } else if (action == CornerButton.TORCH) {
                toggleTorch(ctx);
            }
        } catch (Throwable t) {
            Xp.w(TAG + "action " + action + " failed: " + t);
        }
    }

    private static void toggleTorch(Context ctx) throws CameraAccessException {
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) return;
        String id = null;
        for (String candidate : cm.getCameraIdList()) {
            Boolean flash = cm.getCameraCharacteristics(candidate)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (flash != null && flash) {
                id = candidate;
                break;
            }
        }
        if (id == null) {
            Xp.w(TAG + "no camera with a flash on this device");
            return;
        }
        sTorchOn = !sTorchOn;
        cm.setTorchMode(id, sTorchOn);
    }

    private static FrameLayout overlay(ViewGroup host) {
        FrameLayout o = sOverlay;
        if (o != null && o.getParent() == host) return o;
        drop(host);
        o = new FrameLayout(host.getContext());
        // Not clickable: a touch that misses both buttons has to reach the lock screen under it.
        o.setClickable(false);
        o.setFocusable(false);
        host.addView(o, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sOverlay = o;
        return o;
    }

    private static void drop(ViewGroup host) {
        FrameLayout o = sOverlay;
        sOverlay = null;
        sLeft = null;
        sRight = null;
        if (o != null && o.getParent() == host) host.removeView(o);
    }

    /** The hot reload's teardown: nothing of ours is left in the tree it inherited. */
    public static void retire() {
        FrameLayout o = sOverlay;
        sOverlay = null;
        sLeft = null;
        sRight = null;
        sBottom = null;
        sSyncedWanted = -1;
        sRetrying.clear();
        if (o == null) return;
        ViewGroup parent = o.getParent() instanceof ViewGroup ? (ViewGroup) o.getParent() : null;
        if (parent != null) parent.removeView(o);
    }
}
