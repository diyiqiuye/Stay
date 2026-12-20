package com.stay.core

import android.util.Log

object Log2 {

    const val TAG = "Shanhai"

    @Volatile
    var verbose: Boolean = false

    fun i(msg: String) {
        Log.i(TAG, msg)
        HookLog.write(Log.INFO, TAG, msg)
    }

    fun w(msg: String, t: Throwable? = null) {
        Log.w(TAG, msg, t)
        HookLog.write(Log.WARN, TAG, msg + (t?.let { " ${it.javaClass.simpleName}: ${it.message}" } ?: ""), t)
    }

    fun e(msg: String, t: Throwable? = null) {
        Log.e(TAG, msg, t)
        HookLog.write(Log.ERROR, TAG, msg + (t?.let { " ${it.javaClass.simpleName}: ${it.message}" } ?: ""), t)
    }

    fun d(msg: () -> String) {
        if (!verbose) return
        val s = runCatching(msg).getOrElse { return }
        Log.d(TAG, s)
        HookLog.write(Log.DEBUG, TAG, s)
    }
}
