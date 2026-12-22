package com.stay.hook

import android.content.ComponentName
import android.content.pm.PackageManager
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import java.io.File

/**
 * Port of WeKit's DisableHostHotUpdates.
 * Hooks ShareTinkerInternals.isTinkerEnabled* to always return false while
 * enabled, disables Tinker patch services and clears the tinker patch dir.
 */
object DisableHostHotUpdatesHook {

    private const val TAG = "DisableHotUpdate"

    private val COMPONENT_NAMES = listOf(
        "com.tencent.tinker.lib.service.TinkerPatchForeService",
        "com.tencent.tinker.lib.service.TinkerPatchService",
        "com.tencent.tinker.lib.service.TinkerPatchService\$InnerService",
        "com.tencent.tinker.lib.service.DefaultTinkerResultService",
    )

    @Volatile
    private var installed = false

    @Volatile
    private var lastEnabled: Boolean? = null

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        val tinkerClass = runCatching {
            Class.forName("com.tencent.tinker.loader.shareutil.ShareTinkerInternals", false, loader)
        }.getOrNull()
        var hooked = 0
        if (tinkerClass == null) {
            Log2.w("[$TAG] ShareTinkerInternals not found")
        } else {
            for (method in tinkerClass.declaredMethods) {
                if (!method.name.startsWith("isTinkerEnabled")) continue
                hooked += runCatching {
                    method.isAccessible = true
                    Hooks.hookMethod(
                        method,
                        object : HookCallback() {
                            override fun beforeHookedMethod(param: HookParam) {
                                if (Prefs.disableHostHotUpdates()) param.result = false
                            }
                        },
                    )
                    1
                }.getOrDefault(0)
            }
        }
        applyState(Prefs.disableHostHotUpdates(), deletePatchDir = Prefs.disableHostHotUpdates())
        Prefs.addConfigListener(
            Runnable {
                val enabled = Prefs.disableHostHotUpdates()
                if (enabled != lastEnabled) {
                    applyState(enabled, deletePatchDir = enabled)
                }
            },
        )
        Log2.i("[$TAG] installed tinkerHooks=$hooked, enabled=${Prefs.disableHostHotUpdates()}")
    }

    @Synchronized
    private fun applyState(enabled: Boolean, deletePatchDir: Boolean) {
        lastEnabled = enabled
        val app = Core.app ?: return
        if (enabled && deletePatchDir) {
            runCatching {
                val tinkerDir = File("/data/data/${Core.HOST_PACKAGE}/tinker")
                if (tinkerDir.exists()) {
                    tinkerDir.deleteRecursively()
                    Log2.i("[$TAG] deleted tinker dir ${tinkerDir.absolutePath}")
                }
            }.onFailure { Log2.w("[$TAG] delete tinker dir failed: ${it.message}") }
        }
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        for (name in COMPONENT_NAMES) {
            runCatching {
                app.packageManager.setComponentEnabledSetting(
                    ComponentName(Core.HOST_PACKAGE, name),
                    state,
                    PackageManager.DONT_KILL_APP,
                )
            }.onFailure { Log2.w("[$TAG] set $name enabled=$enabled failed: ${it.message}") }
        }
    }
}
