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

    /** Clearance above a bottom navigation bar or cutout inset, in dp. */
    static final float INSET_CLEARANCE_DP = 12f;

    /** A button's place: left, top, right and bottom, in pixels. */
    public static final class Rect {
        public final int left, top, right, bottom;

        public Rect(int left, int top, int right, int bottom) {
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

        public float centerX() {
            return (left + right) * 0.5f;
        }

        public float centerY() {
            return (top + bottom) * 0.5f;
        }
    }

    private static int bottomMarginPx(float density, int bottomInset) {
        int margin = Math.round(MARGIN_DP * density);
        return Math.max(margin, Math.max(0, bottomInset) + Math.round(INSET_CLEARANCE_DP * density));
    }

    /**
     * Vertical centre of the corner shortcut band (and the Pad lock screen island), in pixels.
     */
    public static int rowCenterY(int screenH, float density, int bottomInset) {
        if (screenH <= 0 || !Float.isFinite(density) || density <= 0f) {
            return 0;
        }
        int size = Math.round(BUTTON_DP * density);
        return screenH - bottomMarginPx(density, bottomInset) - size / 2;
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
        return place(screenW, screenH, density, split, clockOnRight ? 0f : 1f, 0);
    }

    /**
     * The two buttons with bottom safe-area inset handling, left one first.
     */
    public static Rect[] place(int screenW, int screenH, float density,
                               boolean split, boolean clockOnRight, int bottomInset) {
        return place(screenW, screenH, density, split, clockOnRight ? 0f : 1f, bottomInset);
    }

    /**
     * The two buttons with continuous side-swap position and bottom safe-area inset handling.
     *
     * @param sidePos {@code 0f} when the clock/notifications occupy the right half, {@code 1f}
     *                when they occupy the left half.
     */
    public static Rect[] place(int screenW, int screenH, float density,
                               boolean split, float sidePos, int bottomInset) {
        return place(screenW, screenH, density, split ? 1f : 0f, sidePos, bottomInset);
    }

    /**
     * The two buttons with continuous split progress and side-swap position plus bottom safe-area
     * inset handling.
     *
     * @param splitProgress {@code 0f} at full-display corners, {@code 1f} inside the split clock
     *                      half.
     * @param sidePos       {@code 0f} when the clock/notifications occupy the right half,
     *                      {@code 1f} when they occupy the left half.
     */
    public static Rect[] place(int screenW, int screenH, float density,
                               float splitProgress, float sidePos, int bottomInset) {
        if (screenW <= 0 || screenH <= 0 || !Float.isFinite(density) || density <= 0f) {
            return new Rect[0];
        }
        int size = Math.round(BUTTON_DP * density);
        int margin = Math.round(MARGIN_DP * density);
        float k = Float.isFinite(splitProgress) ? Math.max(0f, Math.min(1f, splitProgress)) : 0f;
        float p = Float.isFinite(sidePos) ? Math.max(0f, Math.min(1f, sidePos)) : 0f;
        float halfW = screenW * 0.5f;
        float splitLeft = halfW * (1f - p);
        float splitRight = splitLeft + halfW;
        int leftEdge = Math.round(splitLeft * k);
        int rightEdge = Math.round(screenW + (splitRight - screenW) * k);
        int bottom = screenH - bottomMarginPx(density, bottomInset);
        int top = bottom - size;
        return new Rect[]{
                new Rect(leftEdge + margin, top, leftEdge + margin + size, bottom),
                new Rect(rightEdge - margin - size, top, rightEdge - margin, bottom),
        };
    }
}
