package com.stay.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.File

object Core {

    const val HOST_PACKAGE = "com.tencent.mm"
    const val MODULE_PACKAGE = "com.stay"

    const val PREFS_NAME = "anti_recall"

    const val MODULE_PREFS_NAME = "anti_recall_config"

    const val CUSTOM_AVATARS = "custom_avatars"
    const val CUSTOM_AVATAR_NAMES = "custom_avatar_names"
    const val CUSTOM_AVATAR_REVISION = "custom_avatar_revision"

    const val ACTION_REQUEST_CONTACTS = "com.stay.action.REQUEST_CONTACTS"
    const val ACTION_CONTACTS_RESULT = "com.stay.action.CONTACTS_RESULT"
    const val EXTRA_REQUEST_ID = "request_id"
    const val EXTRA_CONTACTS = "contacts"

    const val ACTIVATION_MARKER = "lsp_active"

    @Volatile
    var app: Application? = null
        private set

    @Volatile
    var hostClassLoader: ClassLoader? = null
        private set

    @Volatile
    var modulePath: String? = null

    @Volatile
    var hostVersion: String = "unknown"
        private set

    @Volatile
    var bootstrapped: Boolean = false
        private set

    fun attachApplication(application: Application) {
        app = application
    }

    fun attachClassLoader(loader: ClassLoader) {
        hostClassLoader = loader
    }

    fun markBootstrapped() {
        bootstrapped = true
    }

    fun prefs(): SharedPreferences? =
        app?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readHostVersion(): String {
        val a = app ?: return "unknown"
        return runCatching {
            val pi = a.packageManager.getPackageInfo(HOST_PACKAGE, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            "${pi.versionName}($code)"
        }.getOrDefault("unknown").also { hostVersion = it }
    }

    fun markModuleActive(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching {
            val dir = File(lpparam.appInfo.dataDir, "files")
            dir.mkdirs()
            val marker = File(dir, ACTIVATION_MARKER)
            val recorded = marker.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
            if (recorded == null) {
                marker.writeText(System.currentTimeMillis().toString())
            }
        }
    }
}
