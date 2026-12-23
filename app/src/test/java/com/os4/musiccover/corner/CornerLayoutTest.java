package com.os4.musiccover.corner;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CornerLayoutTest {

    private static final int W = 2560, H = 1600;
    private static final float D = 2f;
    private static final int SIZE = 96;   // 48dp at density 2
    private static final int MARGIN = 48; // 24dp at density 2

    @Test
    public void withoutTheSplitTheButtonsStandAtTheDisplayCorners() {
        CornerLayout.Rect[] r = CornerLayout.place(W, H, D, false, false);
        assertEquals(2, r.length);
        assertEquals(MARGIN, r[0].left);
        assertEquals(MARGIN + SIZE, r[0].right);
        assertEquals(W - MARGIN - SIZE, r[1].left);
        assertEquals(W - MARGIN, r[1].right);
        assertEquals(H - MARGIN - SIZE, r[0].top);
        assertEquals(H - MARGIN, r[0].bottom);
        assertEquals(SIZE, r[0].width());
        assertEquals(SIZE, r[1].height());
    }

    @Test
    public void withTheSplitTheyFollowTheClockHalf() {
        // Clock and notifications on the right: both buttons inside the right half.
        CornerLayout.Rect[] right = CornerLayout.place(W, H, D, true, true);
        assertEquals(W / 2 + MARGIN, right[0].left);
        assertEquals(W - MARGIN, right[1].right);

        // On the left: both inside the left half.
        CornerLayout.Rect[] left = CornerLayout.place(W, H, D, true, false);
        assertEquals(MARGIN, left[0].left);
        assertEquals(W / 2 - MARGIN, left[1].right);
    }

    @Test
    public void bothButtonsShareTheSameBand() {
        CornerLayout.Rect[] r = CornerLayout.place(W, H, D, true, true);
        assertEquals(r[0].top, r[1].top);
        assertEquals(r[0].bottom, r[1].bottom);
    }

    @Test
    public void anUnusableDisplayPlacesNothing() {
        assertEquals(0, CornerLayout.place(0, H, D, false, false).length);
        assertEquals(0, CornerLayout.place(W, 0, D, false, false).length);
        assertEquals(0, CornerLayout.place(W, H, 0f, false, false).length);
        assertEquals(0, CornerLayout.place(W, H, Float.NaN, false, false).length);
    }

    @Test
    public void portraitPlacesButtonsAtDisplayCornersAndRespectsBottomInset() {
        int inset = 80; // taller than 24dp margin at density 2
        int expectedBottom = H - (inset + Math.round(CornerLayout.INSET_CLEARANCE_DP * D));
        CornerLayout.Rect[] r = CornerLayout.place(1600, H, D, false, false, inset);
        assertEquals(2, r.length);
        assertEquals(MARGIN, r[0].left);
        assertEquals(1600 - MARGIN, r[1].right);
        assertEquals(expectedBottom, r[0].bottom);
        assertEquals(expectedBottom - SIZE, r[0].top);
        assertEquals(expectedBottom - SIZE / 2, CornerLayout.rowCenterY(H, D, inset));
    }

    @Test
    public void sidePosInterpolatesSmoothlyBetweenClockHalves() {
        CornerLayout.Rect[] right = CornerLayout.place(W, H, D, true, 0f, 0);
        CornerLayout.Rect[] mid = CornerLayout.place(W, H, D, true, 0.5f, 0);
        CornerLayout.Rect[] left = CornerLayout.place(W, H, D, true, 1f, 0);
        assertEquals(W / 2 + MARGIN, right[0].left);
        assertEquals(W / 4 + MARGIN, mid[0].left);
        assertEquals(MARGIN, left[0].left);
        assertEquals(W - MARGIN, right[1].right);
        assertEquals(W / 2 - MARGIN, left[1].right);
    }
}
