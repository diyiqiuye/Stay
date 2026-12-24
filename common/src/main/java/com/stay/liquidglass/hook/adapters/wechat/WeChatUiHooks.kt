package com.stay.liquidglass.hook.adapters.wechat

import com.stay.liquidglass.compat.XC_MethodHook
import com.stay.liquidglass.compat.XposedBridge
import java.lang.reflect.Member

internal object WeChatUiHooks {
    private class Binding(var loader: ClassLoader) {
        val types = LinkedHashMap<String, Class<*>?>()
        val handles = ArrayList<XC_MethodHook.Unhook>()
        var failed = false
        var retried = false

        fun matches(loader: ClassLoader): Boolean = types.all { (name, old) ->
            (old != null && this.loader === loader) ||
                runCatching { Class.forName(name, false, loader) }.getOrNull() === old
        }

        fun release() {
            for (handle in handles.asReversed()) runCatching { handle.unhook() }.onFailure {
                XposedBridge.log("[LiquidTab][WeChat] retiring UI registration failed: $it")
            }
        }
    }

    private val bindings = HashMap<String, Binding>()
    private var registering: Binding? = null
    private var liveOwner: Class<*>? = null
    private var lastMissCheck: Long? = null

    fun hasRecoveredType(loader: ClassLoader): Boolean {
        val now = System.nanoTime()
        lastMissCheck?.let { if (now - it < 2_000_000_000L) return false }
        lastMissCheck = now
        return bindings.values.any { binding ->
            binding.loader === loader && binding.types.any { (name, type) ->
                type == null && runCatching { Class.forName(name, false, loader) }.isSuccess
            }
        }
    }

    fun withLiveOwner(type: Class<*>, repair: () -> Unit) {
        if (registering != null || liveOwner != null) return
        if (bindings.values.none { it.needsOwner(type) }) return
        liveOwner = type
        try { repair() } finally { liveOwner = null }
    }

    private fun Binding.needsOwner(type: Class<*>): Boolean =
        types.containsKey(type.name) && types[type.name] !== type

    fun bind(name: String, loader: ClassLoader, install: () -> Unit): Boolean {
        check(registering == null)
        val previous = bindings[name]
        liveOwner?.let { if (previous?.needsOwner(it) != true) return false }
        if (previous != null && previous.matches(loader)) {
            previous.loader = loader
            if (!previous.failed || previous.retried) return false
            previous.retried = true
        }
        val next = Binding(loader)
        registering = next
        try {
            install()
        } catch (error: Throwable) {
            if (previous == null) {
                next.failed = true
                bindings[name] = next
            } else next.release()
            throw error
        } finally {
            registering = null
        }
        bindings[name] = next
        previous?.release()
        return true
    }

    fun findClass(name: String, loader: ClassLoader): Class<*> {
        val types = checkNotNull(registering).types
        types[name] = null
        return Class.forName(name, false, loader).also { types[name] = it }
    }

    fun hookMethod(member: Member, callback: XC_MethodHook) {
        checkNotNull(registering).handles.add(XposedBridge.hookMethod(member, callback))
    }

    fun hookAllMethods(type: Class<*>, name: String, callback: XC_MethodHook) {
        for (method in type.declaredMethods) if (method.name == name) hookMethod(method, callback)
    }

    fun hookAllConstructors(type: Class<*>, callback: XC_MethodHook) {
        for (constructor in type.declaredConstructors) hookMethod(constructor, callback)
    }
}
