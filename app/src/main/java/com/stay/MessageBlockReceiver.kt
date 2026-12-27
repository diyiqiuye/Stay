package com.stay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.stay.core.Core
import com.stay.core.Prefs
import org.json.JSONArray

class MessageBlockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Core.ACTION_UPDATE_MESSAGE_BLOCK_TALKERS) return
        val raw = intent.getStringExtra(Core.EXTRA_MESSAGE_BLOCK_TALKERS) ?: return
        val talkers = runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrNull() ?: return
        runCatching {
            val prefs = StayApp.modulePreferences(context.applicationContext)
            prefs.edit().putStringSet(Prefs.MESSAGE_BLOCK_TALKERS, talkers).apply()
        }
    }
}
