package com.stay.hook

import android.app.Activity
import android.content.Intent
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs

object AutoRawImageHook {

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        var count = 0

        val chatFooter = runCatching {
            Class.forName("com.tencent.mm.ui.chatting.h4", false, loader)
        }.getOrNull()
        if (chatFooter != null) {
            val zMethod = chatFooter.declaredMethods.firstOrNull { m ->
                m.name == "Z" && m.parameterTypes.size == 8 &&
                    m.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                    m.parameterTypes[5] == String::class.java &&
                    m.parameterTypes[6] == String::class.java &&
                    m.parameterTypes[7] == Intent::class.java
            }
            if (zMethod != null) {
                runCatching {
                    zMethod.isAccessible = true
                    Hooks.hookMethod(zMethod, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            if (!Prefs.autoRawImage()) return
                            val intent = param.args.getOrNull(7) as? Intent ?: return
                            intent.putExtra("send_raw_img", true)
                            intent.putExtra("key_send_raw_image", true)
                        }
                    })
                    count++
                }.onFailure { Log2.w("自动勾选原图 hook 聊天页失败：${it.message}") }
            }
        }

        listOf(
            "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI",
            "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI",
        ).forEach { name ->
            val cls = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: return@forEach
            val initView = cls.declaredMethods.firstOrNull {
                it.name == "initView" && it.parameterTypes.isEmpty()
            } ?: return@forEach
            runCatching {
                initView.isAccessible = true
                Hooks.hookMethod(initView, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.autoRawImage()) return
                        val activity = param.thisObject as? Activity ?: return
                        activity.intent?.putExtra("send_raw_img", true)
                    }
                })
                count++
            }.onFailure { Log2.w("自动勾选原图 hook 预览页失败：${it.message}") }
        }

        Log2.i("自动勾选原图 hook：$count 处")
    }
}
