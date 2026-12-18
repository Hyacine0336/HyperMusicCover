package com.os4.musiccover.corner;

import android.content.Context;
import android.content.Intent;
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
import com.os4.musiccover.Settings;
import com.os4.musiccover.Xp;
import com.os4.musiccover.clock.ClockCollapse;
import com.os4.musiccover.island.HyperLightBridge;
import com.os4.musiccover.island.IslandMaterial;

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

        int left = Settings.CORNER_LEFT.get();
        int right = Settings.CORNER_RIGHT.get();
        if (left == CornerButton.NONE && right == CornerButton.NONE) {
            drop(host);
            return;
        }

        android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        boolean split = ClockCollapse.padSplit();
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
        if (!sGlyphsLogged) {
            sGlyphsLogged = true;
            Xp.log(TAG + "glyphs: camera="
                    + CornerButton.resolvedIconName(ctx, CornerButton.CAMERA)
                    + " torch=" + CornerButton.resolvedIconName(ctx, CornerButton.TORCH));
        }
        place(overlay, button(overlay, 0), rects[0], left, ctx);
        place(overlay, button(overlay, 1), rects[1], right, ctx);
        poll();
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
                              int action, Context ctx) {
        button.setAction(action);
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
     * HyperLight's SFG soft glass when it is there, the OEM's own material when it is not, and a
     * plain fill when neither can be read yet - the same order the islands fall back in.
     *
     * A miss is not final: the attempt that failed has just asked SystemUI to apply its effect
     * once more, and the recipe that comes back is what the next try wears. Without the retries
     * the buttons would sit on a plain fill until the OEM happened to call updateIcons() again.
     */
    private static void dress(CornerButton button, Context ctx) {
        ImageView glass = button.glass();
        if (tryDress(glass, ctx)) return;
        if (Boolean.TRUE.equals(sRetrying.get(glass))) return;
        sRetrying.put(glass, Boolean.TRUE);
        retryDress(glass, ctx, 1);
    }

    private static void retryDress(ImageView glass, Context ctx, int attempt) {
        if (attempt > RETRIES) {
            sRetrying.remove(glass);
            return;
        }
        Gen.postDelayed(() -> {
            if (!glass.isAttachedToWindow() || tryDress(glass, ctx)) {
                sRetrying.remove(glass);
                return;
            }
            retryDress(glass, ctx, attempt + 1);
        }, RETRY_MS);
    }

    private static boolean tryDress(ImageView glass, Context ctx) {
        try {
            // A plain fill left by an earlier attempt would be drawn over the glass.
            glass.setImageDrawable(null);
            boolean worn = HyperLightBridge.INSTANCE.applyIsland(
                    glass, null,
                    IslandMaterial.INSTANCE.currentGlassParams(ctx),
                    IslandMaterial.INSTANCE.currentBlendColors(ctx),
                    0, 0, -1, 0f,
                    IslandMaterial.INSTANCE.isLightWallpaper(),
                    IslandMaterial.INSTANCE.isFullAod());
            if (!worn) {
                HyperLightBridge.INSTANCE.clearView(glass, null);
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
        sRetrying.clear();
        if (o == null) return;
        ViewGroup parent = o.getParent() instanceof ViewGroup ? (ViewGroup) o.getParent() : null;
        if (parent != null) parent.removeView(o);
    }
}
