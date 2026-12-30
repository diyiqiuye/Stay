package com.stay.hook

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Prefs
import java.lang.reflect.Constructor
import java.lang.reflect.Method

object BizMessageListHook {

    private const val FLUTTER_UI = "com.tencent.mm.plugin.brandservice.ui.flutter.BizFlutterTLFlutterViewActivity"
    private const val LEGACY_FLUTTER_UI = "com.tencent.mm.plugin.brandservice.ui.timeline.BizTimeLineUI"
    private const val NATIVE_LIST_UI = "com.tencent.mm.ui.brandservice.BrandServiceNotifyUI"
    private const val ADAPTER_CLASS = "com.tencent.mm.ui.brandservice.l"
    private const val SERVICE_PARENT = "service_officialaccounts"
    private const val SUBSCRIPTION_PARENT = "officialaccounts"

    fun install(loader: ClassLoader) {
        hookStartActivity(loader, "android.app.Activity")
        hookStartActivity(loader, "android.content.ContextWrapper")
        hookAdapter(loader)
        hookListPage(loader)
    }

    private fun hookStartActivity(loader: ClassLoader, className: String): Int {
        val cls = runCatching { Class.forName(className, false, loader) }.getOrNull() ?: return 0
        var count = 0
        for (m in cls.declaredMethods) {
            if (!m.name.startsWith("startActivity")) continue
            if (m.parameterTypes.firstOrNull() != Intent::class.java) continue
            count += hook(m) { param ->
                if (!Prefs.bizMessageList()) return@hook
                val intent = param.args.getOrNull(0) as? Intent ?: return@hook
                val target = intent.component?.className ?: return@hook
                if (target == FLUTTER_UI || target == LEGACY_FLUTTER_UI) {
                    intent.component = ComponentName("com.tencent.mm", NATIVE_LIST_UI)
                }
            }
        }
        return count
    }

    private fun hookAdapter(loader: ClassLoader) {
        val adapterClass = runCatching { Class.forName(ADAPTER_CLASS, false, loader) }.getOrNull() ?: return
        for (ctor in adapterClass.declaredConstructors) {
            if (ctor.parameterTypes.getOrNull(1) != String::class.java) continue
            hookCtor(ctor) { param ->
                if (!Prefs.bizMessageList()) return@hookCtor
                if (param.args.getOrNull(1) != SUBSCRIPTION_PARENT) return@hookCtor
                param.args[1] = SERVICE_PARENT
            }
        }
    }

    private fun hookListPage(loader: ClassLoader) {
        val listClass = runCatching { Class.forName(NATIVE_LIST_UI, false, loader) }.getOrNull() ?: return
        for (m in listClass.declaredMethods) {
            when {
                m.name == "onCreate" && m.parameterTypes.size == 1 &&
                    m.parameterTypes[0] == Bundle::class.java -> {
                    hookAfter(m) { param ->
                        if (!Prefs.bizMessageList()) return@hookAfter
                        val activity = param.thisObject as? Activity ?: return@hookAfter
                        StayOfficialPageController.attach(activity)
                    }
                }
                m.name == "onResume" && m.parameterTypes.isEmpty() -> {
                    hookAfter(m) { param ->
                        if (!Prefs.bizMessageList()) return@hookAfter
                        val activity = param.thisObject as? Activity ?: return@hookAfter
                        StayOfficialPageController.onResume(activity)
                    }
                }
                m.name == "onPause" && m.parameterTypes.isEmpty() -> {
                    hookBefore(m) { param ->
                        val activity = param.thisObject as? Activity ?: return@hookBefore
                        StayOfficialPageController.onPause(activity)
                    }
                }
                m.name == "onDestroy" && m.parameterTypes.isEmpty() -> {
                    hookBefore(m) { param ->
                        val activity = param.thisObject as? Activity ?: return@hookBefore
                        StayOfficialPageController.onDestroy(activity)
                    }
                }
            }
        }
    }

    private fun hook(m: Method, before: (HookParam) -> Unit): Int = runCatching {
        Hooks.hookMethod(m, object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) = before(param)
        })
        1
    }.getOrDefault(0)

    private fun hookCtor(ctor: Constructor<*>, before: (HookParam) -> Unit): Int = runCatching {
        Hooks.hookMethod(ctor, object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) = before(param)
        })
        1
    }.getOrDefault(0)

    private fun hookBefore(m: Method, before: (HookParam) -> Unit): Int = hook(m, before)

    private fun hookAfter(m: Method, after: (HookParam) -> Unit): Int = runCatching {
        Hooks.hookMethod(m, object : HookCallback() {
            override fun afterHookedMethod(param: HookParam) = after(param)
        })
        1
    }.getOrDefault(0)
}
