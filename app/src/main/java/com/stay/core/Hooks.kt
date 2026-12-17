package com.stay.core

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Executable
import java.lang.reflect.Member

class HookParam(
    val thisObject: Any?,
    val method: Member,
    var args: Array<Any?>,
) {
    private var value: Any? = null
    var resultSet: Boolean = false
        private set
    var result: Any?
        get() = value
        set(v) {
            value = v
            resultSet = true
        }
}

open class HookCallback(val priority: Int = PRIORITY_DEFAULT) {
    open fun beforeHookedMethod(param: HookParam) {
    }

    open fun afterHookedMethod(param: HookParam) {
    }

    companion object {
        const val PRIORITY_DEFAULT = XposedInterface.PRIORITY_DEFAULT
        const val PRIORITY_HIGHEST = XposedInterface.PRIORITY_HIGHEST
    }
}

object Hooks {
    @Volatile
    private var moduleRef: XposedModule? = null

    var module: XposedModule
        get() = moduleRef ?: error("Xposed module not attached")
        set(value) {
            moduleRef = value
        }

    fun isAttached(): Boolean = moduleRef != null

    fun hookMethod(member: Member, callback: HookCallback): XposedInterface.HookHandle {
        val executable = member as? Executable ?: error("not an executable member: $member")
        val mod = moduleRef ?: error("Xposed module not attached")
        return mod.hook(executable)
            .setPriority(callback.priority)
            .intercept { chain ->
                val param = HookParam(chain.thisObject, executable, chain.args.toTypedArray())
                callback.beforeHookedMethod(param)
                if (!param.resultSet) {
                    param.result = chain.proceed(param.args)
                }
                callback.afterHookedMethod(param)
                param.result
            }
    }

    fun log(priority: Int, tag: String, msg: String, tr: Throwable? = null) {
        val mod = moduleRef ?: return
        runCatching {
            if (tr == null) mod.log(priority, tag, msg) else mod.log(priority, tag, msg, tr)
        }
    }
}
