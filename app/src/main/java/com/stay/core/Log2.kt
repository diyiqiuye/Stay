package com.stay.core

import android.util.Log
import de.robv.android.xposed.XposedBridge

object Log2 {

    const val TAG = "Shanhai"

    @Volatile
    var verbose: Boolean = false

    fun i(msg: String) {
        Log.i(TAG, msg)
        bridge { XposedBridge.log("[$TAG] $msg") }
    }

    fun w(msg: String, t: Throwable? = null) {
        Log.w(TAG, msg, t)
        bridge { XposedBridge.log("[$TAG] W: $msg${t?.let { " ${it.javaClass.simpleName}: ${it.message}" } ?: ""}") }
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
        bridge { XposedBridge.log("[$TAG] E: $msg${t?.let { " ${it.javaClass.simpleName}: ${it.message}" } ?: ""}") }
    }

    fun d(msg: () -> String) {
        if (!verbose) return
        val s = runCatching(msg).getOrElse { return }
        Log.d(TAG, s)
        bridge { XposedBridge.log("[$TAG] D: $s") }
    }

    private inline fun bridge(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
        }
    }
}
