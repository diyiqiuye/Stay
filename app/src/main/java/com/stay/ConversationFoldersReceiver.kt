package com.stay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.stay.core.ConversationFolderStore
import com.stay.core.Core

class ConversationFoldersReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Core.ACTION_UPDATE_CONVERSATION_FOLDERS) return
        val raw = intent.getStringExtra(Core.EXTRA_FOLDERS_JSON) ?: return
        runCatching {
            val prefs = StayApp.modulePreferences(context.applicationContext)
            prefs.edit().putString(Core.CONVERSATION_FOLDERS_KEY, raw).apply()
            ConversationFolderStore.invalidate()
        }
    }
}
