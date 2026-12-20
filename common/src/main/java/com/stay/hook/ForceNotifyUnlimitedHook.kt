package com.stay.hook

import android.content.ContentValues
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import java.lang.reflect.Field

object ForceNotifyUnlimitedHook {

    private const val EXPIRE_MS = 24L * 60 * 60 * 1000 * 365 * 20

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        var count = 0

        val itemCls = runCatching { Class.forName("tm.g5", false, loader) }.getOrNull()
        if (itemCls != null) {
            for (m in itemCls.declaredMethods) {
                if (m.name == "convertTo" && m.parameterTypes.isEmpty()) {
                    runCatching {
                        m.isAccessible = true
                        Hooks.hookMethod(m, object : HookCallback() {
                            override fun afterHookedMethod(param: HookParam) {
                                if (!Prefs.forceNotifyUnlimited()) return
                                runCatching { extendContentValues(param, itemCls) }
                                    .onFailure { Log2.d { "提醒无限制：改写 DB 失败 ${it.message}" } }
                            }
                        })
                        count++
                    }.onFailure { Log2.w("提醒无限制 hook convertTo 失败：${it.message}") }
                }
            }
        } else {
            Log2.w("提醒无限制：未找到 tm.g5")
        }

        val l0 = runCatching { Class.forName("wc3.l0", false, loader) }.getOrNull()
        if (l0 != null) {
            for (m in l0.declaredMethods) {
                if (m.name == "jk" && m.parameterTypes.size == 1 && m.parameterTypes[0] == String::class.java) {
                    runCatching {
                        m.isAccessible = true
                        Hooks.hookMethod(m, object : HookCallback() {
                            override fun afterHookedMethod(param: HookParam) {
                                if (!Prefs.forceNotifyUnlimited()) return
                                runCatching { extendMemory(l0) }
                                    .onFailure { Log2.d { "提醒无限制：延长内存失败 ${it.message}" } }
                            }
                        })
                        count++
                    }.onFailure { Log2.w("提醒无限制 hook jk 失败：${it.message}") }
                }
            }
        } else {
            Log2.w("提醒无限制：未找到 wc3.l0")
        }

        val info = runCatching { Class.forName("com.tencent.mm.ui.SingleChatInfoUI", false, loader) }.getOrNull()
        if (info != null) {
            val h8 = info.declaredMethods.firstOrNull { it.name == "h8" && it.parameterTypes.isEmpty() }
            if (h8 != null) {
                runCatching {
                    h8.isAccessible = true
                    Hooks.hookMethod(h8, object : HookCallback() {
                        override fun afterHookedMethod(param: HookParam) {
                            if (!Prefs.forceNotifyUnlimited()) return
                            runCatching { setUnlimitedSummary(param.thisObject, info) }
                                .onFailure { Log2.d { "提醒无限制：改文案失败 ${it.message}" } }
                        }
                    })
                    count++
                }.onFailure { Log2.w("提醒无限制 hook h8 失败：${it.message}") }
            }
        } else {
            Log2.w("提醒无限制：未找到 SingleChatInfoUI")
        }

        Log2.i("提醒无限制 hook：$count 处")
    }

    private fun extendContentValues(param: HookParam, itemCls: Class<*>) {
        val result = param.result as? ContentValues ?: return
        val item = param.thisObject ?: return
        val expireField = findField(itemCls, "field_ExpiredTime") ?: return
        expireField.isAccessible = true
        val createField = findField(itemCls, "field_CreateTime") ?: return
        createField.isAccessible = true
        val create = createField.getLong(item)
        val target = maxOf(create, System.currentTimeMillis()) + EXPIRE_MS
        if (expireField.getLong(item) < target) {
            expireField.setLong(item, target)
            result.put("ExpiredTime", target)
        }
    }

    private fun extendMemory(l0: Class<*>) {
        val mapField = findField(l0, "f") ?: return
        mapField.isAccessible = true
        val map = mapField.get(null) as? Map<*, *> ?: return
        for (v in map.values) {
            val item = v ?: continue
            val cls = item.javaClass
            val expireField = findField(cls, "field_ExpiredTime") ?: continue
            val createField = findField(cls, "field_CreateTime") ?: continue
            expireField.isAccessible = true
            createField.isAccessible = true
            val create = createField.getLong(item)
            val target = maxOf(create, System.currentTimeMillis()) + EXPIRE_MS
            if (expireField.getLong(item) < target) {
                expireField.setLong(item, target)
            }
        }
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            runCatching { c.getDeclaredField(name) }.getOrNull()?.let { return it }
            c = c.superclass
        }
        return null
    }

    private fun setUnlimitedSummary(ui: Any?, info: Class<*>) {
        if (ui == null) return
        val prefListField = findField(info, "d") ?: return
        prefListField.isAccessible = true
        val prefList = prefListField.get(ui) ?: return
        val getPreference = prefList.javaClass.methods.firstOrNull {
            it.name == "h" && it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java
        } ?: return
        val pref = getPreference.invoke(prefList, "force_notify") ?: return
        val setSummary = pref.javaClass.methods.firstOrNull {
            it.name == "L" && it.parameterTypes.size == 1 && it.parameterTypes[0] == CharSequence::class.java
        } ?: return
        setSummary.invoke(pref, "无限制")
    }
}
