package com.os4.musiccover.corner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * One corner shortcut: a glass surface with its glyph drawn over it.
 *
 * The glass is an ImageView because that is what the module's two material paths dress - the
 * HyperLight SFG one and the OEM recipe {@code IslandMaterial} replays. Neither draws an icon and
 * the SFG path clears the ImageView's own drawable, so the glyph is a second view on top rather
 * than something the glass view carries.
 */
final class CornerButton extends FrameLayout {

    /** What a tap does; the values Settings.CORNER_LEFT and CORNER_RIGHT hold. */
    static final int NONE = 0, CAMERA = 1, TORCH = 2;

    private final ImageView glass;
    private final Glyph glyph;

    CornerButton(Context context) {
        super(context);
        setClipChildren(false);
        glass = new ImageView(context);
        glass.setScaleType(ImageView.ScaleType.FIT_XY);
        addView(glass, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        glyph = new Glyph(context);
        addView(glyph, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    /** The view the material paths dress. */
    ImageView glass() {
        return glass;
    }

    void setAction(int action) {
        glyph.action = action;
        glyph.invalidate();
        setClickable(action != NONE);
    }

    /** The glyph over the glass, drawn rather than loaded so no OEM resource has to be there. */
    private static final class Glyph extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int action = NONE;

        Glyph(Context context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Color.WHITE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (action == NONE) return;
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float unit = Math.min(w, h);
            paint.setStrokeWidth(unit * 0.07f);
            if (action == CAMERA) {
                drawCamera(canvas, w, h, unit);
            } else {
                drawTorch(canvas, w, h, unit);
            }
        }

        private void drawCamera(Canvas c, float w, float h, float unit) {
            float bw = unit * 0.56f, bh = unit * 0.40f;
            float left = (w - bw) / 2f;
            float top = (h - bh) / 2f + unit * 0.04f;
            c.drawRoundRect(new RectF(left, top, left + bw, top + bh),
                    unit * 0.08f, unit * 0.08f, paint);
            c.drawCircle(w / 2f, top + bh / 2f, unit * 0.11f, paint);
            // The hump the body carries on top.
            float hump = unit * 0.20f;
            c.drawLine(w / 2f - hump / 2f, top, w / 2f + hump / 2f, top, paint);
        }

        private void drawTorch(Canvas c, float w, float h, float unit) {
            float headW = unit * 0.26f, bodyW = unit * 0.14f;
            float cx = w / 2f;
            float top = h / 2f - unit * 0.24f;
            float mid = top + unit * 0.16f;
            float bottom = h / 2f + unit * 0.26f;
            Path p = new Path();
            p.moveTo(cx - headW / 2f, top);
            p.lineTo(cx + headW / 2f, top);
            p.lineTo(cx + bodyW / 2f, mid);
            p.lineTo(cx + bodyW / 2f, bottom);
            p.lineTo(cx - bodyW / 2f, bottom);
            p.lineTo(cx - bodyW / 2f, mid);
            p.close();
            c.drawPath(p, paint);
        }
    }
}
