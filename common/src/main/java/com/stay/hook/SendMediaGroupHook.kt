package com.stay.hook

import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.CheckBox
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

object SendMediaGroupHook {

    private const val TAG = "SendMediaGroup"
    private const val ALBUM = "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI"
    private const val IMAGE = "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI"
    private const val KEY_SEND_AS_MEDIA_GROUP = "key_send_as_media_group"
    private const val PICKER_BAR = "com.tencent.mm.plugin.picker.chrome.LocalMediaPickerMediaGroupBarView"
    private const val PICKER_SOURCE = "y14.x2"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var callbackRef: WeakReference<Any>? = null
    private var sourceRef: WeakReference<Any>? = null
    private var lastAutoKey: Any? = null
    private var pendingKey: Any? = null

    fun install(loader: ClassLoader) {
        val pickerBar = runCatching { Class.forName(PICKER_BAR, false, loader) }.getOrNull()
        val pickerSource = runCatching { Class.forName(PICKER_SOURCE, false, loader) }.getOrNull()
        var count = 0
        if (pickerBar != null) {
            val setClick = findMethod(pickerBar, "setOnMediaGroupClicked", 1)
            if (setClick != null) {
                count += hook(setClick, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val callback = param.args.getOrNull(0) ?: return
                        if (callbackRef?.get() !== callback) {
                            callbackRef = WeakReference(callback)
                            lastAutoKey = null
                            pendingKey = null
                        }
                    }
                })
            }
        }
        if (pickerSource != null) {
            val onState = findMethod(pickerSource, "q", 1) { m ->
                m.parameterTypes[0].name == "y14.s2"
            }
            if (onState != null) {
                count += hook(onState, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        val source = param.thisObject
                        if (sourceRef?.get() !== source) {
                            sourceRef = WeakReference(source)
                            lastAutoKey = null
                            pendingKey = null
                        }
                        val root = param.args.getOrNull(0) ?: return
                        val selection = runCatching {
                            findField(root.javaClass, "e")?.get(root) as? List<*>
                        }.getOrNull() ?: return
                        if (selection.size < 3) {
                            lastAutoKey = null
                            pendingKey = null
                            return
                        }
                        val visible = runCatching {
                            findField(root.javaClass, "i")?.getBoolean(root) == true
                        }.getOrDefault(false)
                        val key = runCatching {
                            findField(root.javaClass, "f")?.get(root)
                        }.getOrNull() ?: return
                        if (key == lastAutoKey || key == pendingKey) return
                        val merged = runCatching {
                            findField(root.javaClass, "m")?.getBoolean(root) == true
                        }.getOrDefault(false)
                        if (!visible) return
                        if (merged) {
                            lastAutoKey = key
                            return
                        }
                        if (callbackRef?.get() == null) return
                        pendingKey = key
                        mainHandler.post { autoCheck(key) }
                    }
                })
            }
        }
        val album = runCatching { Class.forName(ALBUM, false, loader) }.getOrNull()
        val image = runCatching { Class.forName(IMAGE, false, loader) }.getOrNull()
        if (album != null) {
            val d8 = findMethod(album, "d8", 3) { m ->
                val p = m.parameterTypes
                Modifier.isStatic(m.modifiers) && p[0] == album &&
                    p[1] == Int::class.javaPrimitiveType && p[2] == Int::class.javaPrimitiveType
            }
            if (d8 != null) {
                count += hook(d8, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        val selected = param.args.getOrNull(2) as? Int ?: return
                        if (selected < 3) return
                        val activity = param.args.getOrNull(0) ?: return
                        runCatching { applyAlbum(activity, true) }
                            .onFailure { Log2.w("[$TAG] album d8 failed: ${it.message}") }
                    }
                })
            }
            val initView = findMethod(album, "initView", 0)
            if (initView != null) {
                count += hook(initView, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        val receiver = param.thisObject ?: return
                        runCatching { applyAlbum(receiver, false) }
                            .onFailure { Log2.w("[$TAG] album init failed: ${it.message}") }
                    }
                })
            }
        }
        if (image != null) {
            val initView = findMethod(image, "initView", 0)
            if (initView != null) {
                count += hook(initView, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        val activity = param.thisObject as? android.app.Activity ?: return
                        runCatching { activity.intent?.putExtra(KEY_SEND_AS_MEDIA_GROUP, true) }
                    }
                })
            }
            val e8 = findMethod(image, "E8", 1) { m ->
                m.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }
            if (e8 != null) {
                count += hook(e8, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        if (param.args.getOrNull(0) != true) return
                        val receiver = param.thisObject ?: return
                        runCatching { applyImage(receiver) }
                            .onFailure { Log2.w("[$TAG] image E8 failed: ${it.message}") }
                    }
                })
            }
            val u8 = findMethod(image, "U8", 0)
            if (u8 != null) {
                count += hook(u8, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.sendMediaGroup()) return
                        val receiver = param.thisObject ?: return
                        val bar = runCatching {
                            findField(image, "W1")?.get(receiver) as? View
                        }.getOrNull() ?: return
                        if (bar.visibility != View.VISIBLE) return
                        runCatching { applyImage(receiver) }
                            .onFailure { Log2.w("[$TAG] image U8 failed: ${it.message}") }
                    }
                })
            }
        }
    }

    private fun autoCheck(key: Any) {
        if (pendingKey === key) pendingKey = null
        if (!Prefs.sendMediaGroup()) return
        if (key == lastAutoKey) return
        val callback = callbackRef?.get() ?: return
        val guard = runCatching { findField(callback.javaClass, "e")?.get(callback) }.getOrNull()
        val current = runCatching {
            guard?.let { findField(it.javaClass, "d")?.getBoolean(it) } == true
        }.getOrDefault(false)
        if (current) {
            lastAutoKey = key
            return
        }
        runCatching {
            val invoke = findMethod(callback.javaClass, "invoke", 0)
            if (invoke == null) {
                Log2.w("[$TAG] auto check failed: invoke not found")
                return
            }
            invoke.isAccessible = true
            invoke.invoke(callback)
            lastAutoKey = key
        }.onFailure { Log2.w("[$TAG] auto check failed: ${it.message}") }
    }

    private fun applyAlbum(activity: Any, showBar: Boolean) {
        val cls = activity.javaClass
        findField(cls, "l2")?.setBoolean(activity, true)
        (findField(cls, "n2")?.get(activity) as? CheckBox)?.isChecked = true
        if (showBar) {
            (findField(cls, "m2")?.get(activity) as? View)?.let { bar ->
                if (bar.visibility != View.VISIBLE) bar.visibility = View.VISIBLE
            }
        }
    }

    private fun applyImage(activity: Any) {
        val cls = activity.javaClass
        findField(cls, "V1")?.setBoolean(activity, true)
        (findField(cls, "X1")?.get(activity) as? CheckBox)?.isChecked = true
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            val field = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                runCatching { field.isAccessible = true }
                return field
            }
            c = c.superclass
        }
        return null
    }

    private fun findMethod(
        cls: Class<*>,
        name: String,
        paramCount: Int,
        predicate: (Method) -> Boolean = { true },
    ): Method? = cls.declaredMethods.firstOrNull { m ->
        m.name == name && m.parameterTypes.size == paramCount && predicate(m)
    }

    private fun hook(method: Method, callback: HookCallback): Int = runCatching {
        method.isAccessible = true
        Hooks.hookMethod(method, callback)
        1
    }.getOrDefault(0)
}
