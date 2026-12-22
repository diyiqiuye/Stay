package com.stay.liquidglass.compat

import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookLog
import com.stay.core.HookParam
import com.stay.core.Hooks
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** Java-style callback matching the upstream compat contract, backed by Stay's Hooks. */
abstract class XC_MethodHook {
    open fun beforeHookedMethod(param: MethodHookParam) {}
    open fun afterHookedMethod(param: MethodHookParam) {}

    class MethodHookParam {
        @JvmField var thisObject: Any? = null
        @JvmField var args: Array<Any?> = emptyArray()
        @JvmField var result: Any? = null
        @JvmField var throwable: Throwable? = null
        @JvmField var returnEarly: Boolean = false

        fun getResult(): Any? = result

        fun setResult(value: Any?) {
            result = value
            throwable = null
            returnEarly = true
        }

        fun getThrowable(): Throwable? = throwable

        fun hasThrowable(): Boolean = throwable != null

        fun setThrowable(value: Throwable?) {
            throwable = value
            result = null
            returnEarly = true
        }

        fun outcome(value: Any?, error: Throwable?) {
            result = value
            throwable = error
        }
    }

    class Unhook(private val action: Runnable) {
        fun unhook() = action.run()
    }
}

object XposedBridge {

    @JvmStatic
    fun log(message: String) {
        runCatching { android.util.Log.i("StayLiquidGlass", message) }
        HookLog.write(android.util.Log.INFO, "LiquidGlass", message)
    }

    @JvmStatic
    fun log(t: Throwable) {
        HookLog.write(android.util.Log.ERROR, "LiquidGlass", t.toString(), t)
    }

    @JvmStatic
    fun hookAllMethods(className: String, classLoader: ClassLoader?, methodName: String, hook: XC_MethodHook): Set<XC_MethodHook.Unhook> {
        val clazz = XposedHelpers.findClass(className, classLoader)
        return hookAllMethods(clazz, methodName, hook)
    }

    @JvmStatic
    fun hookAllMethods(clazz: Class<*>, methodName: String, hook: XC_MethodHook): Set<XC_MethodHook.Unhook> {
        val handles = LinkedHashSet<XC_MethodHook.Unhook>()
        for (method in clazz.declaredMethods) {
            if (method.name == methodName) handles.add(hookOne(method, hook))
        }
        return handles
    }

    @JvmStatic
    fun hookAllConstructors(clazz: Class<*>, hook: XC_MethodHook): Set<XC_MethodHook.Unhook> {
        val handles = LinkedHashSet<XC_MethodHook.Unhook>()
        for (constructor in clazz.declaredConstructors) handles.add(hookOne(constructor, hook))
        return handles
    }

    @JvmStatic
    fun hookMethod(member: Member, hook: XC_MethodHook): XC_MethodHook.Unhook {
        val executable = member as? Executable
            ?: throw IllegalArgumentException("Only methods and constructors can be hooked")
        return hookOne(executable, hook)
    }

    private fun hookOne(method: Executable, hook: XC_MethodHook): XC_MethodHook.Unhook {
        val active = AtomicBoolean(true)
        val callback = object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!active.get()) return
                val compat = XC_MethodHook.MethodHookParam()
                compat.thisObject = param.thisObject
                compat.args = param.args
                try {
                    hook.beforeHookedMethod(compat)
                } catch (t: Throwable) {
                    HookLog.write(android.util.Log.ERROR, "LiquidGlass", "before hook failed: $method", t)
                    compat.returnEarly = false
                    compat.outcome(null, null)
                }
                if (compat.hasThrowable()) {
                    HookLog.write(android.util.Log.ERROR, "LiquidGlass", "throwable result from before hook: $method", compat.throwable)
                }
                if (compat.returnEarly) {
                    param.result = compat.result
                } else if (compat.args !== param.args) {
                    param.args = compat.args
                }
            }

            override fun afterHookedMethod(param: HookParam) {
                if (!active.get()) return
                val compat = XC_MethodHook.MethodHookParam()
                compat.thisObject = param.thisObject
                compat.args = param.args
                compat.result = param.result
                compat.outcome(param.result, null)
                try {
                    hook.afterHookedMethod(compat)
                } catch (t: Throwable) {
                    HookLog.write(android.util.Log.ERROR, "LiquidGlass", "after hook failed: $method", t)
                }
                if (compat.returnEarly) {
                    param.result = compat.result
                }
            }
        }
        try {
            method.isAccessible = true
            Hooks.hookMethod(method, callback)
        } catch (t: Throwable) {
            HookLog.write(android.util.Log.ERROR, "LiquidGlass", "hook failed: $method", t)
        }
        return XC_MethodHook.Unhook(Runnable { active.set(false) })
    }

    class FrameworkHandle {
        val moduleApplicationInfo: android.content.pm.ApplicationInfo?
            get() = Core.app?.applicationInfo

        fun deoptimize(member: Member) {
            runCatching { Hooks.deoptimize(member) }
        }
    }

    private val frameworkHandle = FrameworkHandle()

    @JvmStatic
    fun framework(): FrameworkHandle = frameworkHandle

    @JvmStatic
    fun initialize(framework: Any?) {
        // Stay manages its framework backend through Hooks.
    }
}

object XposedHelpers {

    private data class Key(val type: Class<*>, val name: String, val args: List<Class<*>>)
    private data class Resolution(val method: Method?)
    private val cache = java.util.concurrent.ConcurrentHashMap<Key, Resolution>()
    private val order = java.util.ArrayDeque<Key>()
    private val MAX = 512

    @JvmStatic
    fun findClass(className: String, classLoader: ClassLoader?): Class<*> {
        val loader = classLoader ?: Core.hostClassLoader ?: XposedHelpers::class.java.classLoader
        return Class.forName(className, false, loader)
    }

    @JvmStatic
    fun findClassIfExists(className: String, classLoader: ClassLoader?): Class<*>? =
        runCatching { findClass(className, classLoader) }.getOrNull()

    @JvmStatic
    fun hasMethod(type: Class<*>, name: String, vararg args: Any?): Boolean =
        resolveCached(type, name, args) != null

    @JvmStatic
    fun hasMethod(obj: Any, name: String, vararg args: Any?): Boolean =
        resolveCached(obj.javaClass, name, args) != null

    @JvmStatic
    fun callMethod(obj: Any, methodName: String, vararg args: Any?): Any? {
        val clazz: Class<*> = if (obj is Class<*>) obj else obj.javaClass
        val method = resolveCached(clazz, methodName, args)
            ?: throw IllegalArgumentException("No matching method: ${clazz.name}.$methodName")
        method.isAccessible = true
        val receiver = if (Modifier.isStatic(method.modifiers)) null else obj
        return try {
            val normalized = normalizeArgs(method.parameterTypes, args)
            method.invoke(receiver, *normalized)
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
    }

    private fun resolveCached(type: Class<*>, name: String, args: Array<out Any?>): Method? {
        val key = Key(type, name, args.map { it?.javaClass ?: Void::class.java })
        cache[key]?.let { return it.method }
        synchronized(cache) {
            cache[key]?.let { return it.method }
            val method = resolve(type, name, args)
            if (cache.size >= MAX) { order.pollFirst()?.let { cache.remove(it) } }
            cache[key] = Resolution(method)
            order.addLast(key)
            return method
        }
    }

    private fun resolve(type: Class<*>, name: String, args: Array<out Any?>): Method? {
        var best: Method? = null
        var bestScore = Int.MAX_VALUE
        val candidates = LinkedHashSet<Method>()
        var current: Class<*>? = type
        while (current != null) {
            for (m in current.declaredMethods) if (m.name == name) candidates.add(m)
            current = current.superclass
        }
        try { for (m in type.methods) if (m.name == name) candidates.add(m) } catch (_: Throwable) {}
        for (method in candidates) {
            if (method.parameterTypes.size != args.size) continue
            var score = 0
            var ok = true
            val params = method.parameterTypes
            for (i in args.indices) {
                val arg = args[i]
                val p = params[i]
                if (arg == null) {
                    if (p.isPrimitive) { ok = false; break }
                    score += 10
                } else if (box(p).isInstance(arg)) {
                    // exact or widening; keep simple scoring by assignability depth
                    if (box(p) != arg.javaClass) score += 1
                } else {
                    ok = false; break
                }
            }
            if (ok && score < bestScore) {
                best = method
                bestScore = score
            }
        }
        best?.isAccessible = true
        return best
    }

    private fun normalizeArgs(types: Array<Class<*>>, args: Array<out Any?>): Array<Any?> =
        Array(args.size) { i ->
            val arg = args[i]
            val type = types[i]
            if (arg is Number) {
                when (type) {
                    java.lang.Boolean.TYPE -> if (arg.toInt() != 0) true else false
                    java.lang.Byte.TYPE -> arg.toByte()
                    java.lang.Short.TYPE -> arg.toShort()
                    java.lang.Integer.TYPE -> arg.toInt()
                    java.lang.Long.TYPE -> arg.toLong()
                    java.lang.Float.TYPE -> arg.toFloat()
                    java.lang.Double.TYPE -> arg.toDouble()
                    else -> arg
                }
            } else {
                arg
            }
        }

    private fun box(type: Class<*>): Class<*> = when (type) {
        java.lang.Boolean.TYPE -> java.lang.Boolean::class.java
        java.lang.Byte.TYPE -> java.lang.Byte::class.java
        java.lang.Short.TYPE -> java.lang.Short::class.java
        java.lang.Integer.TYPE -> java.lang.Integer::class.java
        java.lang.Long.TYPE -> java.lang.Long::class.java
        java.lang.Float.TYPE -> java.lang.Float::class.java
        java.lang.Double.TYPE -> java.lang.Double::class.java
        java.lang.Character.TYPE -> java.lang.Character::class.java
        else -> type
    }
}
