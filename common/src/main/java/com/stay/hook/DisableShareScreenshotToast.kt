package com.stay.hook

import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols

object DisableShareScreenshotToast {

    private const val TAG = "ScreenshotToast"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true

        val overlay = Symbols.screenshotActionOverlay
        if (overlay != null) {
            runCatching {
                overlay.isAccessible = true
                Hooks.hookMethod(overlay, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.disableShareScreenshotToast()) return
                        param.result = null
                    }
                })
            }.onFailure { Log2.w("[$TAG] overlay hook failed: ${it.message}", it) }
        } else {
            Log2.w("[$TAG] ScreenShotActionOverlay not resolved")
        }

        val sheet = Symbols.screenshotBottomSheet
        if (sheet != null) {
            runCatching {
                sheet.isAccessible = true
                Hooks.hookMethod(sheet, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.disableShareScreenshotToast()) return
                        when (sheet.returnType) {
                            java.lang.Boolean.TYPE -> param.result = false
                            java.lang.Void.TYPE -> param.result = null
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] sheet hook failed: ${it.message}", it) }
        } else {
            Log2.w("[$TAG] ScreenShotShareService initImageBottomSheet not resolved")
        }
    }
}
