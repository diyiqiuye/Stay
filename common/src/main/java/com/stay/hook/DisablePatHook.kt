package com.stay.hook

import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols

object DisablePatHook {

    private const val TAG = "DisablePat"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val method = Symbols.disablePatMethod
        if (method == null) {
            Log2.w("[$TAG] AvatarDoubleClickListener.onDoubleClick not resolved")
            return
        }
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(
                method,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (Prefs.disablePat()) param.result = true
                    }
                },
            )
            Log2.i("[$TAG] installed ${method.declaringClass.name}.${method.name}")
        }.onFailure {
            Log2.w("[$TAG] hook failed: ${it.message}")
        }
    }
}
