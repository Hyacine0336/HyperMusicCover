package com.os4.musiccover.island

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.MediaStore
import com.os4.musiccover.Xp
import java.lang.reflect.Method

/**
 * Dual-path lock-screen camera launcher aligned with AOSP Android 15+ and HyperOS 4:
 *
 * - Secure & not dismissible (`isMethodSecure && !canDismissLockScreen`):
 *   launch `INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE` with HyperOS lock-screen camera extras
 *   over the keyguard without dismissing it (via `ActivityTaskManager.startActivityAsUser`,
 *   falling back to `Context.startActivityAsUser` / `Context.startActivity`). If resolution
 *   hits a chooser/resolver (multiple cameras, no default), hand off to `ActivityStarter` so
 *   the user unlocks before selecting an app.
 * - Insecure or trust-dismissible:
 *   launch `INTENT_ACTION_STILL_IMAGE_CAMERA` while dismissing the keyguard via
 *   `ActivityStarter.startActivity(intent, false)` (or `postStartActivityDismissingKeyguard` /
 *   `IWindowManager.dismissKeyguard` + direct start).
 *
 * All host/hidden class names are assembled at runtime so R8 never rewrites them in release.
 */
internal object LockScreenCamera {

    private const val TAG = "MCCorner: "

    internal const val ACTION_CAMERA = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
    internal const val ACTION_CAMERA_SECURE = MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
    internal const val EXTRA_LAUNCH_SOURCE = "com.android.systemui.camera_launch_source"
    internal const val EXTRA_SHOW_WHEN_LOCKED = "ShowCameraWhenLocked"
    internal const val EXTRA_START_WHEN_LOCKED = "StartActivityWhenLocked"
    internal const val EXTRA_IS_SECURE = "isSecure"
    internal const val CAMERA_LAUNCH_SOURCE_AFFORDANCE = 1
    internal const val DEBOUNCE_MS = 600L

    private const val ROTATION_ANIMATION_SEAMLESS = 3

    internal enum class Mode {
        SECURE_OCCLUDE,
        INSECURE_DISMISS,
        SECURE_RESOLVER_DISMISS,
    }

    internal data class CameraTarget(
        val packageName: String,
        val className: String,
        val isResolver: Boolean,
    )

    internal data class CameraLaunchPlan(
        val action: String,
        val flags: Int,
        val extras: Map<String, Any>,
        val componentPkg: String?,
        val componentCls: String?,
        val mode: Mode,
    )

    internal interface Backend {
        fun isSecureLocked(): Boolean
        fun resolveTarget(action: String): CameraTarget?
        fun startViaAtm(plan: CameraLaunchPlan): Int?
        fun startViaContext3(plan: CameraLaunchPlan): Boolean
        fun startViaContext2(plan: CameraLaunchPlan): Boolean
        fun startViaContext1(plan: CameraLaunchPlan): Boolean
        fun startViaActivityStarter(plan: CameraLaunchPlan): String?
        fun dismissKeyguardViaWm(): Boolean
    }

    @Volatile
    private var lastLaunchUptimeMs = 0L

    fun reset() {
        lastLaunchUptimeMs = 0L
    }

    private fun hostClass(vararg parts: String): String = parts.joinToString(".")

    internal fun buildPlan(secureLocked: Boolean, target: CameraTarget?): CameraLaunchPlan {
        if (secureLocked) {
            val isResolver = target?.isResolver == true
            val extras = linkedMapOf<String, Any>(
                EXTRA_LAUNCH_SOURCE to CAMERA_LAUNCH_SOURCE_AFFORDANCE,
                EXTRA_SHOW_WHEN_LOCKED to true,
                EXTRA_START_WHEN_LOCKED to true,
                EXTRA_IS_SECURE to true,
            )
            return CameraLaunchPlan(
                action = ACTION_CAMERA_SECURE,
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                extras = extras,
                componentPkg = if (isResolver) null else target?.packageName,
                componentCls = if (isResolver) null else target?.className,
                mode = if (isResolver) Mode.SECURE_RESOLVER_DISMISS else Mode.SECURE_OCCLUDE,
            )
        }
        val useComponent = target != null && !target.isResolver
        return CameraLaunchPlan(
            action = ACTION_CAMERA,
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            extras = linkedMapOf(EXTRA_LAUNCH_SOURCE to CAMERA_LAUNCH_SOURCE_AFFORDANCE),
            componentPkg = if (useComponent) target?.packageName else null,
            componentCls = if (useComponent) target?.className else null,
            mode = Mode.INSECURE_DISMISS,
        )
    }

    internal fun planAndLaunch(
        backend: Backend,
        nowMs: Long,
        ignoreDebounce: Boolean = false,
    ): String {
        if (!ignoreDebounce && lastLaunchUptimeMs != 0L && nowMs - lastLaunchUptimeMs < DEBOUNCE_MS) {
            return "debounced"
        }
        lastLaunchUptimeMs = nowMs

        val secureLocked = backend.isSecureLocked()
        val action = if (secureLocked) ACTION_CAMERA_SECURE else ACTION_CAMERA
        val target = backend.resolveTarget(action)
        val plan = buildPlan(secureLocked, target)
        val pkgSuffix = if (plan.componentPkg != null) "->${plan.componentPkg}" else ""

        return when (plan.mode) {
            Mode.SECURE_OCCLUDE -> {
                startDirect(backend, plan)?.let { "secure:$it$pkgSuffix" }
                    ?: "secure:failed$pkgSuffix"
            }
            Mode.SECURE_RESOLVER_DISMISS -> {
                backend.startViaActivityStarter(plan)?.let { "secureResolver:$it" }
                    ?: run {
                        val dismissed = backend.dismissKeyguardViaWm()
                        val prefix = if (dismissed) "wmDismiss+" else ""
                        startDirect(backend, plan)?.let { "secureResolver:$prefix$it" }
                            ?: "secureResolver:failed"
                    }
            }
            Mode.INSECURE_DISMISS -> {
                backend.startViaActivityStarter(plan)?.let { "insecure:$it$pkgSuffix" }
                    ?: run {
                        val dismissed = backend.dismissKeyguardViaWm()
                        val prefix = if (dismissed) "wmDismiss+" else ""
                        startDirect(backend, plan)?.let { "insecure:$prefix$it$pkgSuffix" }
                            ?: "insecure:failed$pkgSuffix"
                    }
            }
        }
    }

    private fun startDirect(backend: Backend, plan: CameraLaunchPlan): String? {
        val atmCode = backend.startViaAtm(plan)
        if (atmCode != null && atmCode >= 0) return "atm($atmCode)"
        if (backend.startViaContext3(plan)) return "ctx3"
        if (backend.startViaContext2(plan)) return "ctx2"
        if (backend.startViaContext1(plan)) return "ctx1"
        return null
    }

    fun launch(ctx: Context, cl: ClassLoader?, candidates: List<Any?>): String {
        val userId = currentUserId()
        val userHandle = userHandleFor(userId)
        val starter = findActivityStarter(cl, candidates)
        val ksc = findKeyguardStateController(cl, candidates)
        val optionsBundle = buildLaunchOptions(ctx)
        val km = ctx.getSystemService(KeyguardManager::class.java)

        val backend = object : Backend {
            override fun isSecureLocked(): Boolean =
                isSecureLocked(ksc, km)

            override fun resolveTarget(action: String): CameraTarget? =
                resolveTarget(ctx.packageManager, action, userId)

            override fun startViaAtm(plan: CameraLaunchPlan): Int? =
                startViaActivityTaskManager(ctx, toIntent(plan), optionsBundle, userId)

            override fun startViaContext3(plan: CameraLaunchPlan): Boolean = runCatching {
                val m = Context::class.java.getMethod(
                    "startActivityAsUser",
                    Intent::class.java,
                    Bundle::class.java,
                    UserHandle::class.java,
                )
                m.invoke(ctx, toIntent(plan), optionsBundle, userHandle)
                true
            }.onFailure {
                Xp.w(TAG + "startActivityAsUser/3 failed: " + it)
            }.getOrDefault(false)

            override fun startViaContext2(plan: CameraLaunchPlan): Boolean = runCatching {
                val m = Context::class.java.getMethod(
                    "startActivityAsUser",
                    Intent::class.java,
                    UserHandle::class.java,
                )
                m.invoke(ctx, toIntent(plan), userHandle)
                true
            }.onFailure {
                Xp.w(TAG + "startActivityAsUser/2 failed: " + it)
            }.getOrDefault(false)

            override fun startViaContext1(plan: CameraLaunchPlan): Boolean = runCatching {
                ctx.startActivity(toIntent(plan), optionsBundle)
                true
            }.onFailure {
                Xp.w(TAG + "startActivity failed: " + it)
            }.getOrDefault(false)

            override fun startViaActivityStarter(plan: CameraLaunchPlan): String? =
                startViaActivityStarter(starter, toIntent(plan))

            override fun dismissKeyguardViaWm(): Boolean =
                dismissKeyguardViaWm()
        }

        return planAndLaunch(backend, SystemClock.uptimeMillis())
    }

    fun describe(cl: ClassLoader?, candidates: List<Any?>): String {
        val starter = findActivityStarter(cl, candidates)
        val ksc = findKeyguardStateController(cl, candidates)
        val kscDetail = if (ksc != null) {
            val sec = callBool(ksc, "isMethodSecure")
            val dismiss = callBool(ksc, "canDismissLockScreen")
            "y(sec=$sec,dismiss=$dismiss)"
        } else {
            "n"
        }
        val atm = runCatching {
            val cls = Class.forName(hostClass("android", "app", "ActivityTaskManager"))
            cls.getMethod("getService").invoke(null) != null
        }.getOrDefault(false)
        return "starter=${if (starter != null) "y" else "n"},ksc=$kscDetail,atm=${if (atm) "y" else "n"}"
    }

    internal fun isSecureLocked(ksc: Any?, km: KeyguardManager?): Boolean {
        if (ksc != null) {
            val secure = callBool(ksc, "isMethodSecure")
            val canDismiss = callBool(ksc, "canDismissLockScreen")
            if (secure != null && canDismiss != null) {
                return secure && !canDismiss
            }
        }
        if (km == null) return false
        return runCatching {
            km.isDeviceLocked
        }.getOrElse {
            km.isKeyguardLocked && km.isKeyguardSecure
        }
    }

    private fun callBool(target: Any, methodName: String): Boolean? = runCatching {
        val m = target.javaClass.getMethod(methodName)
        m.isAccessible = true
        m.invoke(target) as? Boolean
    }.getOrNull()

    private fun toIntent(plan: CameraLaunchPlan): Intent = Intent(plan.action).apply {
        addFlags(plan.flags)
        for ((k, v) in plan.extras) {
            when (v) {
                is Boolean -> putExtra(k, v)
                is Int -> putExtra(k, v)
                is String -> putExtra(k, v)
            }
        }
        if (plan.componentPkg != null && plan.componentCls != null) {
            component = ComponentName(plan.componentPkg, plan.componentCls)
        }
    }

    private fun resolveTarget(pm: PackageManager, action: String, userId: Int): CameraTarget? {
        val probe = Intent(action)
        val ri = resolveActivityAsUser(pm, probe, userId)
        val ai = ri?.activityInfo
        if (ai != null && !isResolverActivity(ai.packageName, ai.name)) {
            return CameraTarget(ai.packageName, ai.name, isResolver = false)
        }
        val list = queryActivitiesAsUser(pm, probe, userId)
            .mapNotNull { it.activityInfo }
            .filter { !isResolverActivity(it.packageName, it.name) }
        return when {
            list.size == 1 -> CameraTarget(list[0].packageName, list[0].name, isResolver = false)
            list.size > 1 -> CameraTarget(
                ai?.packageName ?: "android",
                ai?.name ?: "ResolverActivity",
                isResolver = true,
            )
            ai != null -> CameraTarget(ai.packageName, ai.name, isResolver = true)
            else -> null
        }
    }

    private fun isResolverActivity(pkg: String, cls: String): Boolean =
        pkg == "android" || cls.contains("ResolverActivity") || cls.contains("ChooserActivity")

    private fun resolveActivityAsUser(pm: PackageManager, intent: Intent, userId: Int): ResolveInfo? =
        runCatching {
            val m = PackageManager::class.java.getMethod(
                "resolveActivityAsUser",
                Intent::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            m.invoke(pm, intent, PackageManager.MATCH_DEFAULT_ONLY, userId) as? ResolveInfo
        }.getOrElse {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    @Suppress("UNCHECKED_CAST")
    private fun queryActivitiesAsUser(
        pm: PackageManager,
        intent: Intent,
        userId: Int,
    ): List<ResolveInfo> = runCatching {
        val m = PackageManager::class.java.getMethod(
            "queryIntentActivitiesAsUser",
            Intent::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
        m.invoke(pm, intent, PackageManager.MATCH_DEFAULT_ONLY, userId) as? List<ResolveInfo>
            ?: emptyList()
    }.getOrElse {
        pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }

    private fun currentUserId(): Int = runCatching {
        ActivityManager::class.java.getMethod("getCurrentUser").invoke(null) as? Int
    }.getOrNull() ?: runCatching {
        UserHandle::class.java.getMethod("myUserId").invoke(null) as? Int
    }.getOrNull() ?: 0

    private fun userHandleFor(userId: Int): UserHandle = runCatching {
        UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType)
            .invoke(null, userId) as UserHandle
    }.getOrElse {
        Process.myUserHandle()
    }

    @Suppress("DEPRECATION")
    private fun buildLaunchOptions(ctx: Context): Bundle {
        val opts = ActivityOptions.makeBasic()
        runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                opts.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
                )
            } else {
                opts.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
            }
        }
        runCatching {
            val m = opts.javaClass.getMethod(
                "setDisallowEnterPictureInPictureWhileLaunching",
                Boolean::class.javaPrimitiveType,
            )
            m.invoke(opts, true)
        }
        runCatching {
            val m = opts.javaClass.getMethod(
                "setRotationAnimationHint",
                Int::class.javaPrimitiveType,
            )
            m.invoke(opts, ROTATION_ANIMATION_SEAMLESS)
        }
        runCatching {
            ctx.display?.displayId?.let { opts.launchDisplayId = it }
        }
        return opts.toBundle()
    }

    private fun findActivityStarter(cl: ClassLoader?, candidates: List<Any?>): Any? =
        findByType(
            cl,
            hostClass("com", "android", "systemui", "plugins", "ActivityStarter"),
            candidates,
        )

    private fun findKeyguardStateController(cl: ClassLoader?, candidates: List<Any?>): Any? {
        MiniPlayerScene.keyguardStateController()?.let { return it }
        return findByType(
            cl,
            hostClass("com", "android", "systemui", "statusbar", "policy", "KeyguardStateController"),
            candidates,
        )
    }

    private fun findByType(cl: ClassLoader?, hostClassName: String, candidates: List<Any?>): Any? {
        val targetCls = runCatching {
            if (cl != null) Xp.findClass(hostClassName, cl) else Class.forName(hostClassName)
        }.getOrNull() ?: return null

        resolveDependency(cl, targetCls)?.let { return it }

        for (candidate in candidates) {
            if (candidate == null) continue
            var c: Class<*>? = candidate.javaClass
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    val value = runCatching {
                        f.isAccessible = true
                        f.get(candidate)
                    }.getOrNull() ?: continue
                    if (targetCls.isInstance(value)) return value
                }
                c = c.superclass
            }
        }
        return null
    }

    private fun resolveDependency(cl: ClassLoader?, targetCls: Class<*>): Any? {
        val depNames = arrayOf(
            hostClass("com", "android", "systemui", "Dependency"),
            hostClass("com", "miui", "systemui", "Dependency"),
        )
        for (name in depNames) {
            val found = runCatching {
                val depCls = if (cl != null) Xp.findClass(name, cl) else Class.forName(name)
                val get = depCls.getMethod("get", Class::class.java)
                get.invoke(null, targetCls)
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun startViaActivityTaskManager(
        ctx: Context,
        intent: Intent,
        optionsBundle: Bundle,
        userId: Int,
    ): Int? = runCatching {
        val atmCls = Class.forName(hostClass("android", "app", "ActivityTaskManager"))
        val atm = atmCls.getMethod("getService").invoke(null) ?: return null
        val callingPkg = runCatching {
            Context::class.java.getMethod("getBasePackageName").invoke(ctx) as? String
        }.getOrNull() ?: ctx.packageName
        val resolvedType = intent.resolveTypeIfNeeded(ctx.contentResolver)
        val method = findStartActivityAsUser(atm.javaClass) ?: return null
        val ret = if (method.parameterCount == 12) {
            method.invoke(
                atm,
                null,
                callingPkg,
                ctx.attributionTag,
                intent,
                resolvedType,
                null,
                null,
                0,
                0,
                null,
                optionsBundle,
                userId,
            )
        } else {
            method.invoke(
                atm,
                null,
                callingPkg,
                intent,
                resolvedType,
                null,
                null,
                0,
                0,
                null,
                optionsBundle,
                userId,
            )
        }
        val code = ret as? Int
        if (code != null && code < 0) {
            Xp.w(TAG + "ATM.startActivityAsUser returned $code")
        }
        code
    }.onFailure {
        Xp.w(TAG + "ATM.startActivityAsUser failed: " + it)
    }.getOrNull()

    private fun findStartActivityAsUser(cls: Class<*>): Method? {
        var c: Class<*>? = cls
        while (c != null) {
            for (m in c.declaredMethods) {
                if (m.name != "startActivityAsUser") continue
                val p = m.parameterTypes
                if (p.size == 12 && p[3] == Intent::class.java && p[10] == Bundle::class.java &&
                    p[11] == Int::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    return m
                }
                if (p.size == 11 && p[2] == Intent::class.java && p[9] == Bundle::class.java &&
                    p[10] == Int::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    return m
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun startViaActivityStarter(starter: Any?, intent: Intent): String? {
        if (starter == null) return null
        runCatching {
            val m = starter.javaClass.getMethod(
                "startActivity",
                Intent::class.java,
                Boolean::class.javaPrimitiveType,
            )
            m.invoke(starter, intent, false)
            return "starter.startActivity/2"
        }
        runCatching {
            val m = starter.javaClass.getMethod(
                "postStartActivityDismissingKeyguard",
                Intent::class.java,
                Int::class.javaPrimitiveType,
            )
            m.invoke(starter, intent, 0)
            return "starter.postDismiss/2"
        }
        runCatching {
            val m = starter.javaClass.getMethod(
                "startActivity",
                Intent::class.java,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
            m.invoke(starter, intent, false, false)
            return "starter.startActivity/3"
        }
        return null
    }

    private fun dismissKeyguardViaWm(): Boolean = runCatching {
        val wmgCls = Class.forName(hostClass("android", "view", "WindowManagerGlobal"))
        val wm = wmgCls.getMethod("getWindowManagerService").invoke(null) ?: return false
        val method = wm.javaClass.methods.firstOrNull {
            it.name == "dismissKeyguard" && it.parameterCount == 2
        } ?: return false
        method.invoke(wm, null, null)
        true
    }.onFailure {
        Xp.w(TAG + "wm.dismissKeyguard failed: " + it)
    }.getOrDefault(false)
}
