package com.stay.core

import android.util.Log
import java.io.File

object ModuleLibs {

    private const val TAG = "StayZygisk"

    @Volatile
    var stayHookLoaded: Boolean = false
        private set

    @Volatile
    var dexKitLoaded: Boolean = false
        private set

    fun preload(moduleDir: String?) {
        if (moduleDir.isNullOrBlank()) return
        val libDir = File(moduleDir, "lib/arm64-v8a")
        stayHookLoaded = load(File(libDir, "libstay_hook.so"), "libstay_hook.so")
        dexKitLoaded = load(File(libDir, "libdexkit.so"), "libdexkit.so")
    }

    private fun load(file: File, name: String): Boolean = runCatching {
        if (!file.isFile) error("missing $name")
        System.load(file.absolutePath)
        Log.i(TAG, "preloaded $name")
        true
    }.getOrElse {
        Log.w(TAG, "preload $name failed", it)
        false
    }
}
