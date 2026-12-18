package com.os4.musiccover.corner;

/**
 * Where the two lock screen corner shortcuts sit, in pixels.
 *
 * Pure pixel/dp maths with no Android or Xposed dependencies, so the JVM unit tests share one
 * source of truth with the view that places them.
 *
 * On a Pad in landscape the split puts lyrics on one half and the clock with the notifications
 * on the other, and the buttons follow the clock half - the "small screen" - standing at that
 * half's own bottom corners. Without the split they stand at the display's.
 */
public final class CornerLayout {

    private CornerLayout() {}

    /** A button's edge, in dp. */
    public static final float BUTTON_DP = 48f;

    /** The gap between a button and the corner it sits in, in dp. */
    public static final float MARGIN_DP = 24f;

    /** A button's place: left, top, right and bottom, in pixels. */
    public static final class Rect {
        public final int left, top, right, bottom;

        Rect(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }
    }

    /**
     * The two buttons, left one first.
     *
     * @param screenW      the display's width in pixels
     * @param screenH      the display's height in pixels
     * @param density      pixels per dp
     * @param split        whether the Pad landscape split is up
     * @param clockOnRight whether the clock and the notifications are on the right half
     */
    public static Rect[] place(int screenW, int screenH, float density,
                               boolean split, boolean clockOnRight) {
        if (screenW <= 0 || screenH <= 0 || !Float.isFinite(density) || density <= 0f) {
            return new Rect[0];
        }
        int size = Math.round(BUTTON_DP * density);
        int margin = Math.round(MARGIN_DP * density);
        int leftEdge = 0;
        int rightEdge = screenW;
        if (split) {
            int halfW = screenW / 2;
            leftEdge = clockOnRight ? halfW : 0;
            rightEdge = clockOnRight ? screenW : halfW;
        }
        int bottom = screenH - margin;
        int top = bottom - size;
        return new Rect[]{
                new Rect(leftEdge + margin, top, leftEdge + margin + size, bottom),
                new Rect(rightEdge - margin - size, top, rightEdge - margin, bottom),
        };
    }
}
