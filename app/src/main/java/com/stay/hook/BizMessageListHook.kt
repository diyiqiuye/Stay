package com.stay.hook

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import com.stay.core.Log2
import com.stay.core.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

object BizMessageListHook {

    private const val TAG = "BizMessageList"
    private const val FLUTTER_UI = "com.tencent.mm.plugin.brandservice.ui.flutter.BizFlutterTLFlutterViewActivity"
    private const val LEGACY_FLUTTER_UI = "com.tencent.mm.plugin.brandservice.ui.timeline.BizTimeLineUI"
    private const val NATIVE_LIST_UI = "com.tencent.mm.ui.brandservice.BrandServiceNotifyUI"

    fun install(loader: ClassLoader) {
        var count = 0
        val activityClass = runCatching { Class.forName("android.app.Activity", false, loader) }.getOrNull()
        if (activityClass != null) {
            for (m in activityClass.declaredMethods) {
                if (!m.name.startsWith("startActivity")) continue
                if (m.parameterTypes.firstOrNull() != Intent::class.java) continue
                count += runCatching {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!Prefs.bizMessageList()) return
                            val intent = param.args.getOrNull(0) as? Intent ?: return
                            val target = intent.component?.className ?: return
                            if (target == FLUTTER_UI || target == LEGACY_FLUTTER_UI) {
                                intent.component = ComponentName(
                                    "com.tencent.mm",
                                    NATIVE_LIST_UI,
                                )
                                Log2.i("订阅号消息列表：$target -> $NATIVE_LIST_UI")
                            }
                        }
                    })
                    1
                }.getOrDefault(0)
            }
        }
        Log2.i("订阅号消息列表 hook：$count 处（原生页面重定向）")

        val listClass = runCatching { Class.forName(NATIVE_LIST_UI, false, loader) }.getOrNull()
        if (listClass != null) {
            for (m in listClass.declaredMethods) {
                if (m.name == "onCreate" && m.parameterTypes.size == 1 &&
                    m.parameterTypes[0] == android.os.Bundle::class.java
                ) {
                    runCatching {
                        XposedBridge.hookMethod(m, object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                if (!Prefs.bizMessageList()) return
                                val activity = param.thisObject as? Activity ?: return
                                runCatching {
                                    activity.javaClass.getMethod("setMMTitle", String::class.java)
                                        .invoke(activity, "订阅号消息")
                                }
                            }
                        })
                    }.onFailure { Log2.d { "订阅号标题 hook 失败：${it.message}" } }
                }
            }
        }
    }
}
