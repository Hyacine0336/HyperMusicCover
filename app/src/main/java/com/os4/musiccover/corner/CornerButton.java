package com.os4.musiccover.corner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * One corner shortcut: a glass surface with its glyph over it.
 *
 * The glass is an ImageView because that is what the module's two material paths dress - the
 * HyperLight SFG one and the OEM recipe {@code IslandMaterial} replays. Neither draws an icon and
 * the SFG path clears the ImageView's own drawable, so the glyph is a second view on top.
 *
 * The glyph is SystemUI's own picture where there is one - the same one the phone's lock screen
 * puts on its shortcut - and a drawn outline only where that resource is not there.
 */
final class CornerButton extends FrameLayout {

    /** What a tap does; the values Settings.CORNER_LEFT and CORNER_RIGHT hold. */
    static final int NONE = 0, CAMERA = 1, TORCH = 2;

    /** SystemUI's drawables, best first; the first one that resolves is worn. */
    private static final String[] CAMERA_ICONS = {
            "miui_keyguard_right_view_camera",
            "miui_keyguard_right_view_camera_light",
            "ic_keyguard_camera",
            "ic_camera",
    };
    private static final String[] TORCH_ICONS = {
            "miui_keyguard_left_view_torchlight",
            "flash_light_icon",
    };

    private final ImageView glass;
    private final ImageView icon;

    CornerButton(Context context) {
        super(context);
        setClipChildren(false);
        glass = new ImageView(context);
        glass.setScaleType(ImageView.ScaleType.FIT_XY);
        addView(glass, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(10 * context.getResources().getDisplayMetrics().density);
        icon.setPadding(pad, pad, pad, pad);
        addView(icon, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    /** The view the material paths dress. */
    ImageView glass() {
        return glass;
    }

    /**
     * What a tap does; the values Settings.CORNER_LEFT and CORNER_RIGHT hold.
     *
     * @param oemIcon the lock screen's own picture for this action when this device has one;
     *                null otherwise, and the glyph is then looked up by name
     */
    void setAction(int action, Drawable oemIcon) {
        setClickable(action != NONE);
        if (action == NONE) {
            icon.setImageDrawable(null);
            return;
        }
        if (oemIcon != null) {
            icon.setImageDrawable(oemIcon);
            return;
        }
        Drawable glyph = systemGlyph(getContext(), action == CAMERA ? CAMERA_ICONS : TORCH_ICONS);
        icon.setImageDrawable(glyph != null ? glyph : new Outline(action));
    }

    /**
     * One of SystemUI's own glyphs, tinted white - they are drawn in one colour to be tinted, the
     * same way FingerprintQuick puts the lock screen's torch on its chip.
     */
    private static Drawable systemGlyph(Context ctx, String[] names) {
        for (String name : names) {
            try {
                int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
                if (id == 0) continue;
                Drawable d = ctx.getDrawable(id).mutate();
                d.setTint(Color.WHITE);
                return d;
            } catch (Throwable ignored) {
                // Try the next name; a resource that will not load is the same as one not there.
            }
        }
        return null;
    }

    /** Which of the names answered, for the log; null when none did. */
    static String resolvedIconName(Context ctx, int action) {
        for (String name : action == CAMERA ? CAMERA_ICONS : TORCH_ICONS) {
            try {
                if (ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName()) != 0) {
                    return name;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** The fallback: a drawn outline, for a system that has none of the glyphs above. */
    private static final class Outline extends Drawable {

        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int action;

        Outline(int action) {
            this.action = action;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(Color.WHITE);
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float unit = Math.min(w, h);
            c.save();
            c.translate(b.left, b.top);
            stroke.setStrokeWidth(unit * 0.085f);
            if (action == CAMERA) {
                drawCamera(c, w, h, unit);
            } else {
                drawTorch(c, w, h, unit);
            }
            c.restore();
        }

        private void drawCamera(Canvas c, float w, float h, float unit) {
            float bw = unit * 0.62f, bh = unit * 0.44f;
            float left = (w - bw) / 2f;
            float top = (h - bh) / 2f + unit * 0.06f;
            float r = unit * 0.10f;
            c.drawRoundRect(new RectF(left, top, left + bw, top + bh), r, r, stroke);
            float hump = unit * 0.24f;
            c.drawLine(w / 2f - hump / 2f, top, w / 2f + hump / 2f, top, stroke);
            float cy = top + bh / 2f;
            c.drawCircle(w / 2f, cy, unit * 0.125f, stroke);
            c.drawCircle(left + bw - unit * 0.12f, top + unit * 0.12f, unit * 0.02f, stroke);
        }

        private void drawTorch(Canvas c, float w, float h, float unit) {
            float headW = unit * 0.32f, bodyW = unit * 0.17f;
            float cx = w / 2f;
            float top = h / 2f - unit * 0.27f;
            float mid = top + unit * 0.17f;
            float bottom = h / 2f + unit * 0.29f;
            Path p = new Path();
            p.moveTo(cx - headW / 2f, top);
            p.lineTo(cx + headW / 2f, top);
            p.lineTo(cx + bodyW / 2f, mid);
            p.lineTo(cx + bodyW / 2f, bottom);
            p.lineTo(cx - bodyW / 2f, bottom);
            p.lineTo(cx - bodyW / 2f, mid);
            p.close();
            c.drawPath(p, stroke);
            c.drawLine(cx, mid + unit * 0.05f, cx, mid + unit * 0.13f, stroke);
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
