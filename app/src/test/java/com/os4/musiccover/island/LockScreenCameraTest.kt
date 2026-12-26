package com.os4.musiccover.island

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LockScreenCameraTest {

    private class FakeBackend(
        var secureLocked: Boolean,
        var target: LockScreenCamera.CameraTarget?,
        var atmResult: Int? = 0,
        var ctx3Result: Boolean = true,
        var ctx2Result: Boolean = true,
        var ctx1Result: Boolean = true,
        var starterResult: String? = "starter.startActivity/2",
        var dismissResult: Boolean = true,
    ) : LockScreenCamera.Backend {
        val calls = mutableListOf<String>()
        var lastPlan: LockScreenCamera.CameraLaunchPlan? = null

        override fun isSecureLocked(): Boolean = secureLocked

        override fun resolveTarget(action: String): LockScreenCamera.CameraTarget? {
            calls += "resolve:$action"
            return target
        }

        override fun startViaAtm(plan: LockScreenCamera.CameraLaunchPlan): Int? {
            calls += "atm"
            lastPlan = plan
            return atmResult
        }

        override fun startViaContext3(plan: LockScreenCamera.CameraLaunchPlan): Boolean {
            calls += "ctx3"
            lastPlan = plan
            return ctx3Result
        }

        override fun startViaContext2(plan: LockScreenCamera.CameraLaunchPlan): Boolean {
            calls += "ctx2"
            lastPlan = plan
            return ctx2Result
        }

        override fun startViaContext1(plan: LockScreenCamera.CameraLaunchPlan): Boolean {
            calls += "ctx1"
            lastPlan = plan
            return ctx1Result
        }

        override fun startViaActivityStarter(plan: LockScreenCamera.CameraLaunchPlan): String? {
            calls += "starter"
            lastPlan = plan
            return starterResult
        }

        override fun dismissKeyguardViaWm(): Boolean {
            calls += "wmDismiss"
            return dismissResult
        }
    }

    private val miuiCamera = LockScreenCamera.CameraTarget(
        packageName = "com.android.camera",
        className = "com.android.camera.Camera",
        isResolver = false,
    )

    private val resolver = LockScreenCamera.CameraTarget(
        packageName = "android",
        className = "com.android.internal.app.ResolverActivity",
        isResolver = true,
    )

    @Before
    fun setUp() {
        LockScreenCamera.reset()
    }

    @Test
    fun secureLockedConcreteCameraOccludesViaAtmWithMiuiExtras() {
        val backend = FakeBackend(secureLocked = true, target = miuiCamera, atmResult = 0)
        val result = LockScreenCamera.planAndLaunch(backend, nowMs = 1_000L)

        assertEquals("secure:atm(0)->com.android.camera", result)
        assertEquals(listOf("resolve:${LockScreenCamera.ACTION_CAMERA_SECURE}", "atm"), backend.calls)

        val plan = backend.lastPlan!!
        assertEquals(LockScreenCamera.Mode.SECURE_OCCLUDE, plan.mode)
        assertEquals(LockScreenCamera.ACTION_CAMERA_SECURE, plan.action)
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            plan.flags,
        )
        assertEquals("com.android.camera", plan.componentPkg)
        assertEquals("com.android.camera.Camera", plan.componentCls)
        assertEquals(true, plan.extras[LockScreenCamera.EXTRA_SHOW_WHEN_LOCKED])
        assertEquals(true, plan.extras[LockScreenCamera.EXTRA_START_WHEN_LOCKED])
        assertEquals(true, plan.extras[LockScreenCamera.EXTRA_IS_SECURE])
        assertEquals(
            LockScreenCamera.CAMERA_LAUNCH_SOURCE_AFFORDANCE,
            plan.extras[LockScreenCamera.EXTRA_LAUNCH_SOURCE],
        )
    }

    @Test
    fun secureLockedAtmErrorFallsBackToContext3() {
        val backend = FakeBackend(secureLocked = true, target = miuiCamera, atmResult = -96)
        val result = LockScreenCamera.planAndLaunch(backend, nowMs = 2_000L)

        assertEquals("secure:ctx3->com.android.camera", result)
        assertEquals(
            listOf("resolve:${LockScreenCamera.ACTION_CAMERA_SECURE}", "atm", "ctx3"),
            backend.calls,
        )
    }

    @Test
    fun secureLockedResolverDelegatesToActivityStarterWithoutComponent() {
        val backend = FakeBackend(secureLocked = true, target = resolver)
        val result = LockScreenCamera.planAndLaunch(backend, nowMs = 3_000L)

        assertEquals("secureResolver:starter.startActivity/2", result)
        assertEquals(
            listOf("resolve:${LockScreenCamera.ACTION_CAMERA_SECURE}", "starter"),
            backend.calls,
        )

        val plan = backend.lastPlan!!
        assertEquals(LockScreenCamera.Mode.SECURE_RESOLVER_DISMISS, plan.mode)
        assertNull(plan.componentPkg)
        assertNull(plan.componentCls)
    }

    @Test
    fun secureButDismissibleTreatedAsInsecure() {
        val ksc = object {
            @Suppress("unused")
            fun isMethodSecure(): Boolean = true
            @Suppress("unused")
            fun canDismissLockScreen(): Boolean = true
        }
        assertFalse(LockScreenCamera.isSecureLocked(ksc, null))

        val plan = LockScreenCamera.buildPlan(secureLocked = false, target = miuiCamera)
        assertEquals(LockScreenCamera.Mode.INSECURE_DISMISS, plan.mode)
        assertEquals(LockScreenCamera.ACTION_CAMERA, plan.action)
        assertEquals(0, plan.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        assertFalse(plan.extras.containsKey(LockScreenCamera.EXTRA_SHOW_WHEN_LOCKED))
    }

    @Test
    fun insecureUsesActivityStarter() {
        val backend = FakeBackend(secureLocked = false, target = miuiCamera)
        val result = LockScreenCamera.planAndLaunch(backend, nowMs = 4_000L)

        assertEquals("insecure:starter.startActivity/2->com.android.camera", result)
        assertEquals(listOf("resolve:${LockScreenCamera.ACTION_CAMERA}", "starter"), backend.calls)
    }

    @Test
    fun insecureWithoutStarterDismissesKeyguardThenStartsDirect() {
        val backend = FakeBackend(
            secureLocked = false,
            target = miuiCamera,
            starterResult = null,
            dismissResult = true,
            atmResult = 0,
        )
        val result = LockScreenCamera.planAndLaunch(backend, nowMs = 5_000L)

        assertEquals("insecure:wmDismiss+atm(0)->com.android.camera", result)
        assertEquals(
            listOf("resolve:${LockScreenCamera.ACTION_CAMERA}", "starter", "wmDismiss", "atm"),
            backend.calls,
        )
    }

    @Test
    fun rapidDoubleTapIsDebounced() {
        val backend = FakeBackend(secureLocked = false, target = miuiCamera)
        val first = LockScreenCamera.planAndLaunch(backend, nowMs = 10_000L)
        val second = LockScreenCamera.planAndLaunch(backend, nowMs = 10_200L)
        val third = LockScreenCamera.planAndLaunch(backend, nowMs = 10_600L)

        assertTrue(first.startsWith("insecure:"))
        assertEquals("debounced", second)
        assertTrue(third.startsWith("insecure:"))
        assertEquals(4, backend.calls.size)
    }
}
