package com.stay

import android.app.Application
import android.os.Build
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.RecallStore
import com.stay.dex.Resolver
import com.stay.dex.Symbols
import com.stay.hook.BizMessageListHook
import com.stay.hook.ChatNotice
import com.stay.hook.CustomAvatars
import com.stay.hook.Db
import com.stay.hook.FakeLikes
import com.stay.hook.MomentsCommentsHook
import com.stay.hook.MomentsEnhancements
import com.stay.hook.MomentsHook
import com.stay.hook.ShanhaiHook
import com.stay.hook.VoiceForwardHook
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import java.util.concurrent.atomic.AtomicBoolean

class XposedEntry : XposedModule() {

    private val bootstrapped = AtomicBoolean(false)

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        if (param.processName != Core.HOST_PACKAGE) {
            return
        }
        Hooks.module = this
        Core.modulePath = runCatching { moduleApplicationInfo.sourceDir }.getOrNull()
        Log2.i("模块已加载到微信主进程")
    }

    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (param.packageName != Core.HOST_PACKAGE || !param.isFirstPackage) return
        if (!Hooks.isAttached()) return
        val loader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) param.defaultClassLoader else return
        Core.attachClassLoader(loader)
        var hooked = 0
        runCatching {
            val loadedApk = Class.forName("android.app.LoadedApk", false, loader)
            for (m in loadedApk.declaredMethods) {
                if (m.name != "makeApplication") continue
                runCatching {
                    Hooks.hookMethod(m, object : HookCallback() {
                        override fun afterHookedMethod(param: HookParam) {
                            (param.result as? Application)?.let { onApplicationReady(it) }
                        }
                    })
                    hooked++
                }
            }
        }.onFailure { Log2.w("hook makeApplication 失败：${it.message}") }
        Log2.i("注入微信主进程：makeApplication hook=$hooked")
        startWatchdog(loader)
    }

    private fun onApplicationReady(app: Application) {
        if (!bootstrapped.compareAndSet(false, true)) return
        Core.attachApplication(app)
        val loader = runCatching { app.baseContext.classLoader }.getOrNull() ?: Core.hostClassLoader
        loader?.let { Core.attachClassLoader(it) }
        Thread({ bootstrap(loader) }, "ShanhaiBootstrap").apply {
            isDaemon = true
            start()
        }
    }

    private fun bootstrap(loader: ClassLoader?) {
        try {
            if (loader == null) {
                Log2.e("没有 classLoader，放弃初始化")
                return
            }
            Prefs.initModulePrefs()
            Log2.verbose = Prefs.verbose()
            RecallStore.init()
            Log2.i("开始初始化，微信 ${Core.readHostVersion()}")
            Resolver.resolve(loader)
            ShanhaiHook.install()
            MomentsHook.install(loader)
            MomentsEnhancements.install(loader)
            MomentsCommentsHook.install(loader)
            BizMessageListHook.install(loader)
            VoiceForwardHook.install(loader)
            if (Prefs.momentsFakeLikes()) {
                FakeLikes.install(loader)
            } else {
                Log2.i("伪集赞已关闭")
            }
            ChatNotice.install()
            Db.install()
            CustomAvatars.install(loader)
            com.stay.group.ConversationGrouping.install()
            if (Prefs.liquidGlassEnabled()) {
                com.stay.liquidglass.LiquidGlassModule.install(loader)
            } else {
                Log2.i("液态玻璃已关闭")
            }
            Core.markBootstrapped()
            Log2.i("初始化完成：${Symbols.summary()}")
        } catch (t: Throwable) {
            Log2.e("bootstrap 异常", t)
        }
    }

    private fun startWatchdog(cl: ClassLoader) {
        Thread({
            var waited = 0
            while (waited < 15_000 && !bootstrapped.get()) {
                val app = runCatching {
                    Class.forName("android.app.ActivityThread", false, cl)
                        .getMethod("currentApplication")
                        .invoke(null) as? Application
                }.getOrNull()
                if (app != null) {
                    onApplicationReady(app)
                    break
                }
                runCatching { Thread.sleep(500) }
                waited += 500
            }
            if (!bootstrapped.get()) Log2.w("15 秒内未获取 Application，放弃等待")
        }, "ShanhaiWatchdog").apply {
            isDaemon = true
            start()
        }
    }
}
