package com.stay.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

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

    const val ACTION_REQUEST_CONVERSATIONS = "com.stay.action.REQUEST_CONVERSATIONS"
    const val ACTION_CONVERSATIONS_RESULT = "com.stay.action.CONVERSATIONS_RESULT"
    const val EXTRA_CONVERSATIONS = "conversations"
    const val ACTION_RELOAD_CONVERSATION_FOLDERS = "com.stay.action.RELOAD_CONVERSATION_FOLDERS"
    const val ACTION_UPDATE_CONVERSATION_FOLDERS = "com.stay.action.UPDATE_CONVERSATION_FOLDERS"
    const val EXTRA_FOLDERS_JSON = "folders_json"
    const val CONVERSATION_FOLDERS_KEY = "conversation_folders"

    const val ACTION_FAKE_LOCATION_RESULT = "com.stay.action.FAKE_LOCATION_RESULT"
    const val EXTRA_FAKE_LOCATION_LAT = "lat"
    const val EXTRA_FAKE_LOCATION_LNG = "lng"
    const val EXTRA_FAKE_LOCATION_CANCELLED = "cancelled"
    const val EXTRA_OPEN_FAKE_LOCATION = "open_fake_location"

    const val ACTIVATION_MARKER = "stay_active"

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
}
