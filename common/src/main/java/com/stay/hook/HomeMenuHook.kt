package com.stay.hook

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.widget.BaseAdapter
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.dex.Symbols
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Modifier

object HomeMenuHook {

    private const val MENU_TEXT = "Stay"
    private const val MENU_ID = 0x53544159
    private const val MENU_ICON = android.R.drawable.ic_menu_manage
    private const val MAIN_ACTIVITY = "com.stay.ui.MainActivity"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val add = Symbols.plusMenuAdd
        val click = Symbols.plusMenuClick
        if (add == null || click == null) {
            Log2.w("首页菜单入口：未找到 PlusSubMenuHelper 符号")
            return
        }
        runCatching {
            add.isAccessible = true
            click.isAccessible = true
            Hooks.hookMethod(add, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    runCatching { onAdded(param) }
                        .onFailure { Log2.w("首页菜单添加异常：${it.message}", it) }
                }
            })
            Hooks.hookMethod(click, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    runCatching { onClick(param) }
                        .onFailure { Log2.w("首页菜单点击异常：${it.message}", it) }
                }
            })
            Log2.i("首页菜单入口 hook 已安装")
        }.onFailure { Log2.w("首页菜单入口 hook 安装失败：${it.message}") }
    }

    private fun onAdded(param: HookParam) {
        val helper = resolveHelper(param.thisObject) ?: return
        val items = findFieldValue(helper) { SparseArray::class.java.isAssignableFrom(it) } as? SparseArray<*> ?: return
        if (containsOurItem(items)) return
        val dataClass = Symbols.plusMenuItemDataClass ?: inferDataClass(items) ?: return
        val data = createData(dataClass) ?: return
        val wrapperClass = Symbols.plusMenuItemWrapperClass ?: inferWrapperClass(items, dataClass)
        val entry = wrap(wrapperClass, dataClass, data) ?: data
        val key = items.size()
        @Suppress("UNCHECKED_CAST")
        (items as SparseArray<Any?>).put(key, entry)
        val adapter = findFieldValue(helper) { BaseAdapter::class.java.isAssignableFrom(it) } as? BaseAdapter
        if (adapter != null) {
            val notify = Runnable { runCatching { adapter.notifyDataSetChanged() } }
            if (Looper.myLooper() == Looper.getMainLooper()) notify.run()
            else Handler(Looper.getMainLooper()).post(notify)
        }
        Log2.i("首页菜单入口已注入：${dataClass.name}")
    }

    private fun onClick(param: HookParam) {
        val helper = resolveHelper(param.thisObject) ?: return
        val items = findFieldValue(helper) { SparseArray::class.java.isAssignableFrom(it) } as? SparseArray<*> ?: return
        val position = (param.args.getOrNull(2) as? Int) ?: return
        val entry = items.get(position) ?: return
        if (!hasMarker(entry, 1)) return
        param.result = null
        launchStay()
    }

    private fun launchStay() {
        val app = Core.app ?: return
        val intent = Intent(Intent.ACTION_MAIN).apply {
            setClassName(Core.MODULE_PACKAGE, MAIN_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { app.startActivity(intent) }
            .onFailure { Log2.w("打开 Stay 失败：${it.message}", it) }
    }

    private fun resolveHelper(thisObj: Any?): Any? {
        if (thisObj == null) return null
        val clickClass = Symbols.plusMenuClick?.declaringClass
        if (clickClass != null && clickClass.isAssignableFrom(thisObj.javaClass)) return thisObj
        val byClickType = if (clickClass != null) {
            findFieldValue(thisObj) { clickClass.isAssignableFrom(it) }
        } else {
            null
        }
        if (byClickType != null) return byClickType
        if (hasSparseArrayField(thisObj.javaClass)) return thisObj
        return findFieldValue(thisObj) { type ->
            !type.isPrimitive && !type.name.startsWith("android.") &&
                !type.name.startsWith("java.") && hasSparseArrayField(type)
        }
    }

    private fun containsOurItem(items: SparseArray<*>): Boolean {
        for (i in 0 until items.size()) {
            if (hasMarker(items.valueAt(i), 1)) return true
        }
        return false
    }

    private fun hasMarker(obj: Any?, depth: Int): Boolean {
        if (obj == null) return false
        if (obj is String) return obj == MENU_TEXT
        if (obj is Int) return obj == MENU_ID
        var type: Class<*>? = obj.javaClass
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                val ft = field.type
                field.isAccessible = true
                if (ft == Int::class.javaPrimitiveType || ft == Int::class.javaObjectType) {
                    val v = runCatching { field.get(obj) }.getOrNull()
                    if (v == MENU_ID) return true
                } else if (ft == String::class.java) {
                    if (runCatching { field.get(obj) }.getOrNull() == MENU_TEXT) return true
                } else if (depth > 0 && !ft.isPrimitive &&
                    !ft.name.startsWith("android.") && !ft.name.startsWith("java.")
                ) {
                    val nested = runCatching { field.get(obj) }.getOrNull()
                    if (nested != null && hasMarker(nested, depth - 1)) return true
                }
            }
            type = type.superclass
        }
        return false
    }

    private fun createData(dataClass: Class<*>): Any? {
        val ctors = dataClass.declaredConstructors
        val ctor = ctors.firstOrNull { c ->
            val p = c.parameterTypes
            p.size == 5 &&
                p[0] == Int::class.javaPrimitiveType &&
                p[1] == String::class.java &&
                p[2] == String::class.java &&
                p[3] == Int::class.javaPrimitiveType &&
                p[4] == Int::class.javaPrimitiveType
        } ?: ctors.firstOrNull { c ->
            val p = c.parameterTypes
            p.size == 5 &&
                p.count { it == Int::class.javaPrimitiveType || it == Int::class.javaObjectType } == 3 &&
                p.count { it == String::class.java } == 2
        } ?: return null
        val args = Array<Any?>(5) { index ->
            when (index) {
                0 -> MENU_ID
                1 -> MENU_TEXT
                2 -> ""
                3 -> MENU_ICON
                else -> 0
            }
        }
        return runCatching {
            ctor.isAccessible = true
            buildArgs(ctor, args).let { ctor.newInstance(*it) }
        }.getOrElse {
            Log2.w("首页菜单项构造失败：${it.message}", it)
            null
        }
    }

    private fun buildArgs(ctor: Constructor<*>, defaults: Array<Any?>): Array<Any?> {
        val params = ctor.parameterTypes
        val exact = params[0] == Int::class.javaPrimitiveType &&
            params[1] == String::class.java &&
            params[2] == String::class.java &&
            params[3] == Int::class.javaPrimitiveType &&
            params[4] == Int::class.javaPrimitiveType
        if (exact) return defaults
        var intIndex = 0
        var strIndex = 0
        return Array(params.size) { i ->
            val t = params[i]
            when {
                t == Int::class.javaPrimitiveType || t == Int::class.javaObjectType -> {
                    val v = when (intIndex++) {
                        0 -> MENU_ID
                        1 -> MENU_ICON
                        else -> 0
                    }
                    v
                }
                t == String::class.java -> if (strIndex++ == 0) MENU_TEXT else ""
                else -> defaults[i]
            }
        }
    }

    private fun wrap(wrapperClass: Class<*>?, dataClass: Class<*>, data: Any): Any? {
        if (wrapperClass == null) return null
        val ctor = wrapperClass.declaredConstructors.firstOrNull { c ->
            c.parameterTypes.size == 1 && c.parameterTypes[0].isAssignableFrom(dataClass)
        } ?: return null
        return runCatching {
            ctor.isAccessible = true
            ctor.newInstance(data)
        }.getOrNull()
    }

    private fun inferDataClass(items: SparseArray<*>): Class<*>? {
        for (i in 0 until items.size()) {
            val entry = items.valueAt(i) ?: continue
            if (dataShape(entry.javaClass)) return entry.javaClass
            val nested = fieldValues(entry).firstOrNull { dataShape(it.javaClass) }
            if (nested != null) return nested.javaClass
        }
        return null
    }

    private fun inferWrapperClass(items: SparseArray<*>, dataClass: Class<*>): Class<*>? {
        for (i in 0 until items.size()) {
            val entry = items.valueAt(i) ?: continue
            if (fieldValues(entry).any { dataClass.isInstance(it) }) return entry.javaClass
        }
        return null
    }

    private fun dataShape(type: Class<*>): Boolean {
        val fields = allFields(type)
        return fields.count { it.type == String::class.java } == 2 &&
            fields.count { it.type == Int::class.javaPrimitiveType || it.type == Int::class.javaObjectType } == 3
    }

    private fun allFields(type: Class<*>): List<Field> {
        val out = ArrayList<Field>()
        var t: Class<*>? = type
        while (t != null && t != Any::class.java) {
            out.addAll(t.declaredFields)
            t = t.superclass
        }
        return out
    }

    private fun fieldValues(obj: Any): List<Any> {
        val out = ArrayList<Any>()
        var t: Class<*>? = obj.javaClass
        while (t != null && t != Any::class.java) {
            for (field in t.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                field.isAccessible = true
                runCatching { field.get(obj) }.getOrNull()?.let { out.add(it) }
            }
            t = t.superclass
        }
        return out
    }

    private fun hasSparseArrayField(type: Class<*>): Boolean {
        var t: Class<*>? = type
        while (t != null && t != Any::class.java) {
            if (t.declaredFields.any { SparseArray::class.java.isAssignableFrom(it.type) }) return true
            t = t.superclass
        }
        return false
    }

    private fun findFieldValue(target: Any, predicate: (Class<*>) -> Boolean): Any? {
        var t: Class<*>? = target.javaClass
        while (t != null && t != Any::class.java) {
            for (field in t.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                if (predicate(field.type)) {
                    field.isAccessible = true
                    return runCatching { field.get(target) }.getOrNull()
                }
            }
            t = t.superclass
        }
        return null
    }
}
