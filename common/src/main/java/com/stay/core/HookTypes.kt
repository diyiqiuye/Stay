package com.stay.core

import android.util.Log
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

    internal var proceedHandler: ((Array<Any?>) -> Any?)? = null

    var proceeded: Boolean = false
        private set

    internal fun resetAfterBeforeFailure() {
        value = null
        resultSet = false
        proceeded = false
    }

    fun proceed(): Any? = proceed(args)

    fun proceed(newArgs: Array<Any?>): Any? {
        val handler = proceedHandler ?: error("proceed is not available")
        args = newArgs
        proceeded = true
        val r = handler(newArgs)
        result = r
        return r
    }
}

open class HookCallback(val priority: Int = PRIORITY_DEFAULT) {
    open fun beforeHookedMethod(param: HookParam) {
    }

    open fun afterHookedMethod(param: HookParam) {
    }

    companion object {
        const val PRIORITY_DEFAULT = 50
        const val PRIORITY_HIGHEST = Int.MAX_VALUE
    }
}

object HookLog {
    fun write(priority: Int, tag: String, msg: String, tr: Throwable? = null) {
        runCatching { Hooks.log(priority, tag, msg, tr) }
    }
}
