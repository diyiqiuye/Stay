package com.stay.core

import android.app.Application
import android.content.Context
import android.content.SharedPreferences

object Core {

    const val HOST_PACKAGE = "com.tencent.mm"
    const val HOST_PUSH_PROCESS = "com.tencent.mm:push"
    const val MODULE_PACKAGE = "com.stay"

    const val PREFS_NAME = "anti_recall"
    const val MODULE_PREFS_NAME = "anti_recall_config"
    const val WALLPAPER_PREFS_NAME = "anti_recall_wallpaper"
    const val WALLPAPER_PREF_DATA = "data"
    const val WALLPAPER_PREF_VERSION = "version"

    const val CUSTOM_AVATARS = "custom_avatars"
    const val CUSTOM_AVATAR_NAMES = "custom_avatar_names"
    const val CUSTOM_AVATAR_REVISION = "custom_avatar_revision"

    const val ACTION_REQUEST_CONTACTS = "com.stay.action.REQUEST_CONTACTS"
    const val ACTION_CONTACTS_RESULT = "com.stay.action.CONTACTS_RESULT"
    const val EXTRA_REQUEST_ID = "request_id"
    const val EXTRA_CONTACTS = "contacts"
    const val EXTRA_CONTACTS_INCLUDE_GROUPS = "include_groups"

    const val ACTION_REMOVE_CUSTOM_AVATAR = "com.stay.action.REMOVE_CUSTOM_AVATAR"
    const val EXTRA_AVATAR_USERNAME = "avatar_username"
    const val EXTRA_AVATAR_DISPLAY = "avatar_display"
    const val AVATAR_PICKER_ACTIVITY = "com.stay.ui.AvatarPickerActivity"

    const val ACTION_REQUEST_CONVERSATIONS = "com.stay.action.REQUEST_CONVERSATIONS"
    const val ACTION_CONVERSATIONS_RESULT = "com.stay.action.CONVERSATIONS_RESULT"
    const val EXTRA_CONVERSATIONS = "conversations"
    const val ACTION_RELOAD_CONVERSATION_FOLDERS = "com.stay.action.RELOAD_CONVERSATION_FOLDERS"
    const val ACTION_CONFIG_CHANGED = "com.stay.action.CONFIG_CHANGED"
    const val ACTION_UPDATE_CONVERSATION_FOLDERS = "com.stay.action.UPDATE_CONVERSATION_FOLDERS"
    const val EXTRA_FOLDERS_JSON = "folders_json"
    const val CONVERSATION_FOLDERS_KEY = "conversation_folders"

    const val ACTION_UPDATE_MESSAGE_BLOCK_TALKERS = "com.stay.action.UPDATE_MESSAGE_BLOCK_TALKERS"
    const val EXTRA_MESSAGE_BLOCK_TALKERS = "message_block_talkers"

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
    var moduleDir: String? = null

    @Volatile
    var hostVersion: String = "unknown"
        private set

    @Volatile
    var bootstrapped: Boolean = false
        private set

    @Volatile
    var processName: String = HOST_PACKAGE
        private set

    fun setProcessName(name: String) {
        processName = name
    }

    fun isMainProcess(): Boolean = processName == HOST_PACKAGE

    fun isPushProcess(): Boolean = processName == HOST_PUSH_PROCESS

    fun isAppbrandProcess(): Boolean = processName.contains(":appbrand")

    fun isSupportedProcess(name: String): Boolean =
        name == HOST_PACKAGE || name == HOST_PUSH_PROCESS || name.contains(":appbrand")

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
