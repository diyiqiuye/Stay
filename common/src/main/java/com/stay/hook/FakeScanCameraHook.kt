package com.stay.hook

import android.app.Activity
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import java.lang.reflect.Method

 






object FakeScanCameraHook {

    private const val TAG = "FakeScanCamera"

    fun install(loader: ClassLoader) {
        val bridge = DexKit.get(loader) ?: run {
            Log2.w("[$TAG] DexKit 不可用")
            return
        }
        try {
            val methods = bridge.findMethod {
                matcher {
                    usingEqStrings("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips")
                }
            }.mapNotNull {
                runCatching { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }.getOrNull()
            }.filter(::isQBarStringHandlerMethod)
            if (methods.isEmpty()) {
                Log2.w("[$TAG] 未找到 QBarStringHandler 方法")
                return
            }
            for (method in methods) {
                runCatching {
                    method.isAccessible = true
                    Hooks.hookMethod(method, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            if (!Prefs.fakeScanCamera()) return
                            val args = param.args
                            val sourceIndex = if (args.size == 16) 3 else 2
                            val sceneIndex = sourceIndex + 1
                            val source = (args.getOrNull(sourceIndex) as? Number)?.toInt() ?: return
                            val scene = (args.getOrNull(sceneIndex) as? Number)?.toInt() ?: return
                            val album = source == 1 && scene == 34
                            val longPress = source == 4 && scene == 37
                            if (!album && !longPress) return
                            args[sourceIndex] = 0
                            args[sceneIndex] = 4
                        }
                    })
                }.onFailure { Log2.w("[$TAG] hook 失败：${it.message}") }
            }
        } catch (t: Throwable) {
            Log2.e("[$TAG] 安装异常", t)
        }
    }

    private fun isQBarStringHandlerMethod(method: Method): Boolean {
        val types = method.parameterTypes
        return method.returnType == Void.TYPE &&
            (types.size == 15 || types.size == 16) &&
            Activity::class.java.isAssignableFrom(types[0]) &&
            types[1] == String::class.java
    }
}
