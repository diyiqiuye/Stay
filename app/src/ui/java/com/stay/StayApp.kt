package com.stay

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.Coui
import com.stay.core.BridgedPreferences
import com.stay.core.Core

class StayApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Coui.initialize(defaultStyle = CouiMaterial3Style())
    }

    companion object {
        fun remotePreferences(): SharedPreferences? = null

        fun setActivationListener(listener: (() -> Unit)?) {}

        fun modulePreferences(context: Context): SharedPreferences =
            BridgedPreferences(context.applicationContext.getSharedPreferences(Core.MODULE_PREFS_NAME, Context.MODE_PRIVATE))
    }
}
