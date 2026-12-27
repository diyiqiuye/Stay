package com.stay.hook

import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols

object TypingStatusHook {

    private const val TAG = "TypingStatus"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        val method = Symbols.typingSendDoScene ?: run {
            Log2.w("[$TAG] MMTypingSend doScene not resolved")
            return
        }
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.disableTypingStatusUploadingEnabled()) return
                    param.result = -1
                }
            })
            Log2.i("[$TAG] installed ${method.declaringClass.name}.${method.name}")
        }.onFailure { Log2.w("[$TAG] hook failed: ${it.message}", it) }
    }
}
