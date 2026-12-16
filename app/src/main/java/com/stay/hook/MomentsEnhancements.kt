package com.stay.hook

import android.app.Activity
import android.content.Intent
import com.stay.core.Log2
import com.stay.core.Prefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method

object MomentsEnhancements {

    private const val TAG = "MomentsEnhancements"

    fun install(loader: ClassLoader) {
        installAdBlock(loader)
        installOriginalUpload(loader)
    }

    private fun installAdBlock(loader: ClassLoader) {
        val cls = runCatching {
            Class.forName("com.tencent.mm.plugin.sns.storage.ADInfo", false, loader)
        }.getOrNull()
        if (cls == null) {
            Log2.w("未找到 Sns ADInfo，朋友圈去广告不可用")
            return
        }
        var count = 0
        for (ctor in cls.declaredConstructors) {
            if (ctor.parameterTypes.size == 1 && ctor.parameterTypes[0] == String::class.java) {
                count += runCatching {
                    ctor.isAccessible = true
                    XposedBridge.hookMethod(ctor, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!Prefs.momentsAds()) return
                            Log2.d { "已过滤朋友圈广告" }
                            param.result = null
                        }
                    })
                    1
                }.getOrElse {
                    Log2.w("hook ADInfo 失败：${it.message}")
                    0
                }
            }
        }
        Log2.i("朋友圈去广告 hook：$count 处")
    }

    private fun installOriginalUpload(loader: ClassLoader) {
        val imagePreview = runCatching {
            Class.forName("com.tencent.mm.plugin.gallery.ui.ImagePreviewUI", false, loader)
        }.getOrNull()
        if (imagePreview == null) {
            Log2.w("未找到 ImagePreviewUI，上传原图不可用")
        } else {
            var count = 0
            for (method in imagePreview.declaredMethods) {
                val p = method.parameterTypes
                if (p.size == 3 && p[0] == Intent::class.java &&
                    p[1] == Boolean::class.javaPrimitiveType && p[2] == Boolean::class.javaPrimitiveType
                ) {
                    count += hookSend(method)
                }
            }
            Log2.i("上传原图 send hook：$count 处")
        }

        val setResult = runCatching {
            Activity::class.java.getDeclaredMethod(
                "setResult",
                Int::class.javaPrimitiveType,
                Intent::class.java,
            )
        }.getOrNull()
        if (setResult != null) {
            runCatching {
                XposedBridge.hookMethod(setResult, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!Prefs.momentsOriginal()) return
                        val intent = param.args.getOrNull(1) as? Intent ?: return
                        if (intent.getIntExtra("query_source_type", -1) != 4) return
                        if (intent.hasExtra("CropImage_OutputPath_List") ||
                            intent.hasExtra("key_select_video_list")
                        ) {
                            intent.putExtra("CropImage_Compress_Img", false)
                            intent.putExtra("key_delete_origin_file", false)
                        }
                    }
                })
                Log2.i("上传原图 setResult hook：1 处")
            }.onFailure { Log2.w("hook setResult 失败：${it.message}") }
        }
    }

    private fun hookSend(method: Method): Int = runCatching {
        method.isAccessible = true
        XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!Prefs.momentsOriginal()) return
                val activity = param.thisObject as? Activity ?: return
                if (activity.intent?.getIntExtra("query_source_type", -1) != 4) return
                val intent = param.args.getOrNull(0) as? Intent ?: return
                intent.putExtra("CropImage_Compress_Img", false)
                intent.putExtra("key_delete_origin_file", false)
                param.args[1] = false
                param.args[2] = false
            }
        })
        1
    }.getOrElse {
        Log2.w("hook ${method.name} 失败：${it.message}")
        0
    }
}
