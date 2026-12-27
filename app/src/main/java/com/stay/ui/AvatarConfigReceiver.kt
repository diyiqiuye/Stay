package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.stay.core.Core

class AvatarConfigReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Core.ACTION_REMOVE_CUSTOM_AVATAR) return
        val username = intent.getStringExtra(Core.EXTRA_AVATAR_USERNAME).orEmpty()
        if (username.isBlank()) return
        runCatching { uiRemoveCustomAvatar(context, username) }
    }
}
