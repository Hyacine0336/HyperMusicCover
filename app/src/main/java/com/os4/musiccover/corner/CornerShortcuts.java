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

    private static volatile ClassLoader sLoader;
    private static volatile WeakReference<View> sBottom;
    private static volatile FrameLayout sOverlay;
    private static volatile boolean sTorchOn;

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
        CornerLayout.Rect[] rects = CornerLayout.place(
                dm.widthPixels, dm.heightPixels, dm.density,
                ClockCollapse.padSplit(), !ClockCollapse.padLyricsOnRight());
        if (rects.length < 2) return;

        FrameLayout overlay = overlay(host);
        overlay.removeAllViews();
        add(overlay, ctx, rects[0], left);
        add(overlay, ctx, rects[1], right);
    }

    private static void add(FrameLayout overlay, Context ctx, CornerLayout.Rect rect, int action) {
        if (action == CornerButton.NONE) return;
        CornerButton button = new CornerButton(ctx);
        button.setAction(action);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(rect.width(), rect.height());
        lp.leftMargin = rect.left;
        lp.topMargin = rect.top;
        overlay.addView(button, lp);
        button.setOnClickListener(v -> fire(ctx, action));
        dress(button.glass(), ctx);
    }

    /**
     * HyperLight's SFG soft glass when it is there, the OEM's own material when it is not, and a
     * plain fill when neither can be read - the same order the islands fall back in.
     */
    private static void dress(ImageView glass, Context ctx) {
        try {
            boolean worn = HyperLightBridge.INSTANCE.applyIsland(
                    glass, null,
                    IslandMaterial.INSTANCE.currentGlassParams(ctx),
                    IslandMaterial.INSTANCE.currentBlendColors(ctx),
                    0, 0, -1, 0f,
                    IslandMaterial.INSTANCE.isLightWallpaper(),
                    IslandMaterial.INSTANCE.isFullAod());
            if (worn) return;
            HyperLightBridge.INSTANCE.clearView(glass, null);
            IslandMaterial.INSTANCE.replay(glass, sLoader);
        } catch (Throwable t) {
            Xp.w(TAG + "glass unavailable, plain fill instead: " + t);
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(0x9E1F2324);
            glass.setImageDrawable(fill);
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
        if (o != null && o.getParent() == host) host.removeView(o);
    }

    /** The hot reload's teardown: nothing of ours is left in the tree it inherited. */
    public static void retire() {
        FrameLayout o = sOverlay;
        sOverlay = null;
        sBottom = null;
        if (o == null) return;
        ViewGroup parent = o.getParent() instanceof ViewGroup ? (ViewGroup) o.getParent() : null;
        if (parent != null) parent.removeView(o);
    }
}
