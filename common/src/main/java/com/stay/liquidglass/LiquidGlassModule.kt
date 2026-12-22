package com.stay.liquidglass

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.liquidglass.compat.XC_MethodHook
import com.stay.liquidglass.compat.XposedBridge
import com.stay.liquidglass.compat.callbacks.XC_LoadPackage
import com.stay.liquidglass.hook.GlassInstaller
import com.stay.liquidglass.hook.HookConfigReader
import com.stay.liquidglass.hook.HookCoordinator
import com.stay.liquidglass.hook.adapters.TargetAdapterRegistry
import com.stay.liquidglass.hook.adapters.wechat.WeChatAdapter
import com.stay.liquidglass.hook.adapters.wechat.targetSpec
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Entry point for the LiquidTab 3.x port. The master switch is read once at
 * process start; toggling it requires restarting WeChat. Appearance parameters
 * are polled live by the glass host and the WeChat page treatments.
 */
object LiquidGlassModule {
    private const val TAG = "LiquidGlass"
    private const val PACKAGE = "com.tencent.mm"
    private val installed = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var foreground: WeakReference<Activity>? = null

    @JvmStatic
    fun install(loader: ClassLoader) {
        if (!Prefs.liquidGlassEnabled()) {
            Log2.i("[$TAG] disabled at process start; no hooks installed")
            return
        }
        if (!installed.compareAndSet(false, true)) return
        val spec = targetSpec
        val lpparam = XC_LoadPackage.LoadPackageParam().apply {
            packageName = PACKAGE
            processName = PACKAGE
            classLoader = loader
        }
        try {
            Core.app?.let { runCatching { HookConfigReader.readFresh(it, PACKAGE) } }
            WeChatAdapter.installBootstrapHooks(lpparam)
            WeChatAdapter.onConfigurationReady(Core.app ?: return, lpparam)
            WeChatAdapter.installHooks(lpparam, spec)
            installEnabledHooks(lpparam, spec)
            Log2.i("[$TAG] hooks installed")
            main.post {
                currentLauncherActivity()?.let { activity ->
                    foreground = WeakReference(activity)
                    WeChatAdapter.onConfigurationReady(activity, lpparam)
                    HookCoordinator.onActivityResumed(activity, spec)
                    Log2.i("[$TAG] scheduled scan on existing LauncherUI")
                }
            }
        } catch (t: Throwable) {
            Log2.e("[$TAG] install failed", t)
        }
    }

    private fun installEnabledHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        spec: com.stay.liquidglass.targets.TargetSpec,
    ) {
        runCatching {
            val adapter = TargetAdapterRegistry.forSpec(spec)
            XposedBridge.hookAllMethods(Activity::class.java, "onPostResume", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (!spec.covers(activity.packageName)) return
                    foreground = WeakReference(activity)
                    WeChatAdapter.onConfigurationReady(activity, lpparam)
                    if (adapter?.isBlockingOverlayActivity(activity) == true) {
                        GlassInstaller.setAdapterBlockingOverlayVisible(activity.packageName, true)
                    }
                    HookCoordinator.onActivityResumed(activity, spec)
                }
            })
            XposedBridge.hookAllMethods(Activity::class.java, "onStop", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (foreground?.get() === param.thisObject) foreground = null
                    val activity = param.thisObject as? Activity ?: return
                    if (adapter?.isBlockingOverlayActivity(activity) == true) {
                        GlassInstaller.setAdapterBlockingOverlayVisible(activity.packageName, false)
                    }
                }
            })
            XposedBridge.hookAllMethods(Activity::class.java, "onDestroy", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    (param.thisObject as? Activity)?.let { activity ->
                        if (adapter?.isBlockingOverlayActivity(activity) == true) {
                            GlassInstaller.setAdapterBlockingOverlayVisible(activity.packageName, false)
                        }
                        HookCoordinator.onActivityDestroyed(activity)
                    }
                }
            })
            if (adapter?.observeWindowTouches == true) {
                XposedBridge.hookAllMethods(Activity::class.java, "dispatchTouchEvent", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        val event = param.args.firstOrNull() as? android.view.MotionEvent ?: return
                        GlassInstaller.notifyWindowTouch(activity, event)
                    }
                })
            }
            XposedBridge.hookAllMethods(Activity::class.java, "finish", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.isNotEmpty()) return
                    val activity = param.thisObject as? Activity ?: return
                    if (TargetAdapterRegistry.forPackage(activity.packageName)?.isBackPeekActivity(activity) == true) {
                        if (GlassInstaller.isAdapterBackPeekTabActive(activity)) {
                            HookCoordinator.onActivityBackPressed(activity)
                            param.setResult(null)
                        }
                    }
                }
            })
            XposedBridge.hookAllMethods(Activity::class.java, "moveTaskToBack", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (TargetAdapterRegistry.forPackage(activity.packageName)?.isBackPeekActivity(activity) == true) {
                        if (GlassInstaller.isAdapterBackPeekTabActive(activity)) {
                            HookCoordinator.onActivityBackPressed(activity)
                            param.setResult(false)
                        }
                    }
                }
            })
        }.onFailure {
            XposedBridge.log("[OfflineGlass] hook install failed for ${spec.packageName}: $it")
        }
    }

    private fun currentLauncherActivity(): Activity? {
        return try {
            val cls = Class.forName("android.app.ActivityThread")
            val activityThread = cls.getMethod("currentActivityThread").invoke(null) ?: return null
            val field = cls.getDeclaredField("mActivities")
            field.isAccessible = true
            val activities = field.get(activityThread) as? Map<*, *> ?: return null
            for (record in activities.values) {
                if (record == null) continue
                val activityField = record.javaClass.getDeclaredField("activity")
                activityField.isAccessible = true
                val activity = activityField.get(record) as? Activity ?: continue
                if (!activity.isFinishing && !activity.isDestroyed &&
                    targetSpec.activityHints.any { it == activity.javaClass.name }
                ) {
                    return activity
                }
            }
            null
        } catch (t: Throwable) {
            null
        }
    }
}
