package com.stay

import android.app.Application
import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.RecallStore
import com.stay.dex.Resolver
import com.stay.dex.Symbols
import com.stay.hook.ShanhaiHook
import com.stay.hook.FakeLikes
import com.stay.hook.MomentsEnhancements
import com.stay.hook.MomentsCommentsHook
import com.stay.hook.BizMessageListHook
import com.stay.hook.VoiceForwardHook
import com.stay.hook.ChatNotice
import com.stay.hook.CustomAvatars
import com.stay.hook.Db
import com.stay.hook.MomentsHook
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

class XposedEntry : IXposedHookLoadPackage, IXposedHookZygoteInit {

    private val bootstrapped = AtomicBoolean(false)

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        Core.modulePath = startupParam.modulePath
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            Core.HOST_PACKAGE -> injectWeChat(lpparam)

            Core.MODULE_PACKAGE -> Core.markModuleActive(lpparam)
        }
    }

    private fun injectWeChat(lpparam: XC_LoadPackage.LoadPackageParam) {
        val process = runCatching { Application.getProcessName() }.getOrNull() ?: lpparam.processName
        if (process != Core.HOST_PACKAGE) {
            Log2.d { "跳过子进程 $process" }
            return
        }
        Core.attachClassLoader(lpparam.classLoader)

        var hooked = 0
        runCatching {
            val loadedApk = Class.forName("android.app.LoadedApk", false, lpparam.classLoader)
            for (m in loadedApk.declaredMethods) {
                if (m.name != "makeApplication") continue
                runCatching {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            (param.result as? Application)?.let { onApplicationReady(it) }
                        }
                    })
                    hooked++
                }
            }
        }.onFailure { Log2.w("hook makeApplication 失败：${it.message}") }
        Log2.i("注入微信主进程，makeApplication hook=$hooked")

        startWatchdog(lpparam.classLoader)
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
                Log2.e("没有 classLoader，放弃")
                return
            }
            Prefs.initModulePrefs()
            Log2.verbose = Prefs.verbose()
            RecallStore.init()

            Log2.i("开始解析符号（微信 ${Core.readHostVersion()}）")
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
                Log2.i("伪集赞已在设置中关闭")
            }
            ChatNotice.install()
            Db.install()
            CustomAvatars.install(loader)
            com.stay.group.ConversationGrouping.install()
            if (Prefs.liquidGlassEnabled()) {
                com.stay.liquidglass.LiquidGlassModule.install(loader)
            } else {
                Log2.i("液态玻璃底栏已在设置中关闭")
            }

            Core.markBootstrapped()
            Log2.i("加载完成：${Symbols.summary()}")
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
            if (!bootstrapped.get()) Log2.w("15 秒内未拿到 Application，本进程放弃")
        }, "ShanhaiWatchdog").apply {
            isDaemon = true
            start()
        }
    }
}
