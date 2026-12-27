package com.stay.ui

import android.content.Context

enum class UiStyle(val storageValue: String, val displayName: String) {
    MIUIX("miuix", "Miuix"),
    GLASMIO("glasmio", "Glasmio");

    companion object {
        fun fromStored(value: String?): UiStyle =
            entries.firstOrNull { it.storageValue == value } ?: GLASMIO
    }
}

object UiStyleStore {
    private const val PREFS_NAME = "shanhai_ui"
    private const val KEY_STYLE = "ui_style"
    private const val KEY_DEFAULT_COUI = "default_coui_v1"

    fun read(context: Context): UiStyle = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_DEFAULT_COUI, false)) {
            prefs.edit()
                .putString(KEY_STYLE, UiStyle.GLASMIO.storageValue)
                .putBoolean(KEY_DEFAULT_COUI, true)
                .apply()
            return@runCatching UiStyle.GLASMIO
        }
        UiStyle.fromStored(prefs.getString(KEY_STYLE, null))
    }.getOrDefault(UiStyle.GLASMIO)

    fun write(context: Context, style: UiStyle) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STYLE, style.storageValue)
                .putBoolean(KEY_DEFAULT_COUI, true)
                .apply()
        }
    }
}
