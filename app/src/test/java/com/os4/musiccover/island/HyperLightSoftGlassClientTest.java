package com.os4.musiccover.island;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class HyperLightSoftGlassClientTest {

    @Test
    public void tunes42SlotsLockscreenAodAndNotificationTintExactly() {
        float[] offsets = new float[HyperLightSoftGlassClient.GLASS_PARAMS_SIZE];
        offsets[5] = 5f;   // saturation: base 1.4 -> 1.4 * 1.5 = 2.1
        offsets[35] = 0.8f; // burn: base 0.0 -> direct assign 0.8
        offsets[8] = 10f;  // unmasked slot (bit 8 is 0 in DEFAULT_SLOT_MASK) -> untouched

        HyperLightSoftGlassClient.Snapshot snap = new HyperLightSoftGlassClient.Snapshot(
                true, 1, 7L, 125,
                true, true, false,
                true, "built_in_balanced", true,
                HyperLightSoftGlassClient.DEFAULT_SLOT_MASK,
                offsets,
                HyperLightSoftGlassClient.defaultUnifiedBase(),
                150, 80, 0xFF0D8000,
                0.1f, 0.2f, -0.4f, 0f, 0f, 0f, 0f, 0f, 0f, -0.5f,
                true, 0.3f, 0.48f, 0.2f, 0.3f, 0.6f, 1.0f,
                new HyperLightSoftGlassClient.TintSpec(true, 0xFF336699, 0.5f),
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                null
        );

        float[] out = new float[HyperLightSoftGlassClient.GLASS_PARAMS_SIZE];
        HyperLightSoftGlassClient.tuneIntoSnapshot(
                snap, null, out,
                HyperLightSoftGlassClient.Scene.LOCKSCREEN,
                HyperLightSoftGlassClient.Tint.NOTIFICATION,
                0.5f, false, true);

        // Multiplicative slot [5], direct-assign slot [35], unmasked slot [8].
        assertEquals(1.4f * 1.5f, out[5], 1e-4f);
        assertEquals(0.8f, out[35], 1e-4f);
        assertEquals(0.6f, out[8], 1e-4f);

        // Lockscreen<->AOD lerp at doze=0.5: mix(0.2, -0.4, 0.5) = -0.1, plus unify offset +0.48 = 0.38.
        assertEquals(0.38f, out[34], 1e-4f);

        // Notification tint (0x336699, strength 0.5) blended over default [11..13]=1, [15]=0.2, [16]=0.3.
        assertEquals(1f + ((0x33 / 255f) - 1f) * 0.5f, out[11], 1e-4f);
        assertEquals(1f + ((0x66 / 255f) - 1f) * 0.5f, out[12], 1e-4f);
        assertEquals(1f + ((0x99 / 255f) - 1f) * 0.5f, out[13], 1e-4f);
        assertEquals(0.1f, out[15], 1e-4f);
        assertEquals(0.65f, out[16], 1e-4f);

        // Blur radius scaling (150% glass, 80% background).
        assertArrayEquals(new int[]{54, 750},
                HyperLightSoftGlassClient.tuneGlassBlurRadius(snap, 36, 500));
        assertEquals(80, HyperLightSoftGlassClient.tuneBackgroundBlurRadius(snap, 100));

        // Blend colors tuned with Notification tint.
        int[] tunedBlend = HyperLightSoftGlassClient.tuneBlendColors(
                snap, new int[]{0x80000000}, HyperLightSoftGlassClient.Tint.NOTIFICATION);
        assertEquals(1, tunedBlend.length);
        int a = (tunedBlend[0] >>> 24) & 0xFF;
        int r = (tunedBlend[0] >>> 16) & 0xFF;
        assertEquals(Math.round(128f + (255f - 128f) * 0.5f), a);
        assertEquals(Math.round(0x33 * 0.5f), r);
    }

    @Test
    public void zeroGlassBlurPercentDisablesGlassBlurCleanly() {
        HyperLightSoftGlassClient.Snapshot snap = new HyperLightSoftGlassClient.Snapshot(
                true, 1, 1L, 125,
                false, true, false,
                false, "", false,
                HyperLightSoftGlassClient.DEFAULT_SLOT_MASK,
                new float[HyperLightSoftGlassClient.GLASS_PARAMS_SIZE],
                HyperLightSoftGlassClient.defaultUnifiedBase(),
                0, 0, 0xFF0D8000,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -0.5f,
                false, 0.3f, 0.48f, 0.2f, 0.3f, 0.6f, 1.0f,
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                null
        );
        assertArrayEquals(new int[]{0, 0},
                HyperLightSoftGlassClient.tuneGlassBlurRadius(snap, 36, 500));
        assertEquals(0, HyperLightSoftGlassClient.tuneBackgroundBlurRadius(snap, 100));
    }

    @Test
    public void theZeroAllocationBlendPathMatchesTheCloningOne() {
        HyperLightSoftGlassClient.Snapshot snap = new HyperLightSoftGlassClient.Snapshot(
                true, 1, 7L, 125,
                true, true, false,
                true, "built_in_balanced", true,
                HyperLightSoftGlassClient.DEFAULT_SLOT_MASK,
                new float[HyperLightSoftGlassClient.GLASS_PARAMS_SIZE],
                HyperLightSoftGlassClient.defaultUnifiedBase(),
                150, 80, 0xFF0D8000,
                0.1f, 0.2f, -0.4f, 0f, 0f, 0f, 0f, 0f, 0f, -0.5f,
                true, 0.3f, 0.48f, 0.2f, 0.3f, 0.6f, 1.0f,
                new HyperLightSoftGlassClient.TintSpec(true, 0xFF336699, 0.5f),
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                null
        );
        int[] colors = {0x80000000, 0xFF102030, 0x00000000};

        int[] cloned = HyperLightSoftGlassClient.tuneBlendColors(
                snap, colors, HyperLightSoftGlassClient.Tint.NOTIFICATION);
        int[] out = new int[colors.length];
        int[] into = HyperLightSoftGlassClient.tuneBlendInto(
                snap, colors, out, HyperLightSoftGlassClient.Tint.NOTIFICATION);

        assertArrayEquals(cloned, into);
        assertSame(out, into);
        // The caller's array is left alone either way.
        assertArrayEquals(new int[]{0x80000000, 0xFF102030, 0x00000000}, colors);

        // An inactive tint hands the caller's array straight back, as the cloning one does.
        HyperLightSoftGlassClient.Snapshot off = new HyperLightSoftGlassClient.Snapshot(
                true, 1, 7L, 125,
                true, true, false,
                true, "", false,
                HyperLightSoftGlassClient.DEFAULT_SLOT_MASK,
                new float[HyperLightSoftGlassClient.GLASS_PARAMS_SIZE],
                HyperLightSoftGlassClient.defaultUnifiedBase(),
                100, 100, 0xFF0D8000,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -0.5f,
                false, 0.3f, 0.48f, 0.2f, 0.3f, 0.6f, 1.0f,
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                new HyperLightSoftGlassClient.TintSpec(false, 0xFFFFFFFF, 0f),
                null
        );
        assertSame(colors, HyperLightSoftGlassClient.tuneBlendInto(
                off, colors, out, HyperLightSoftGlassClient.Tint.NOTIFICATION));
    }
}
