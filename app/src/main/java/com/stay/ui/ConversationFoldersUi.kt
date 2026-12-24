package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.stay.R
import com.stay.core.ConversationFolder
import com.stay.core.ConversationFolderStore
import com.stay.core.ConversationFolderType
import com.stay.core.Core
import org.json.JSONArray
import java.util.UUID

internal fun uiBindConversationFolders(context: Context) {
    val prefs = uiModulePreferences(context.applicationContext)
    ConversationFolderStore.bind(object : ConversationFolderStore.Backend {
        override fun read(): String? = prefs.getString(Core.CONVERSATION_FOLDERS_KEY, null)

        override fun write(raw: String) {
            prefs.edit().putString(Core.CONVERSATION_FOLDERS_KEY, raw).apply()
        }
    })
}

internal fun uiConversationFolders(context: Context): List<ConversationFolder> {
    uiBindConversationFolders(context)
    return ConversationFolderStore.folders()
}

internal fun uiConversationFolderTypeLabel(context: Context, type: ConversationFolderType): String =
    context.getString(
        when (type) {
            ConversationFolderType.MANUAL -> R.string.conversation_folders_type_manual
            ConversationFolderType.PRESET_GROUPS -> R.string.conversation_folders_type_groups
            ConversationFolderType.PRESET_OFFICIALS -> R.string.conversation_folders_type_officials
            ConversationFolderType.SQL -> R.string.conversation_folders_type_sql
        },
    )

internal fun uiSaveConversationFolder(context: Context, folder: ConversationFolder) {
    uiBindConversationFolders(context)
    ConversationFolderStore.upsert(folder)
    uiReloadConversationFoldersIndex(context)
}

internal fun uiDeleteConversationFolder(context: Context, id: String) {
    uiBindConversationFolders(context)
    ConversationFolderStore.delete(id)
    uiReloadConversationFoldersIndex(context)
}

internal fun uiReloadConversationFoldersIndex(context: Context) {
    runCatching {
        context.applicationContext.sendBroadcast(
            Intent(Core.ACTION_RELOAD_CONVERSATION_FOLDERS).setPackage(Core.HOST_PACKAGE),
        )
    }
}

internal fun uiFetchConversations(
    context: Context,
    onResult: (List<Pair<String, String>>) -> Unit,
) {
    val appContext = context.applicationContext
    val handler = Handler(Looper.getMainLooper())
    val requestId = UUID.randomUUID().toString()
    var finished = false
    lateinit var receiver: BroadcastReceiver
    fun finish(list: List<Pair<String, String>>) {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        runCatching { appContext.unregisterReceiver(receiver) }
        onResult(list)
    }
    receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != Core.ACTION_CONVERSATIONS_RESULT) return
            if (intent.getStringExtra(Core.EXTRA_REQUEST_ID) != requestId) return
            val raw = intent.getStringExtra(Core.EXTRA_CONVERSATIONS).orEmpty()
            val list = runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val username = item.optString("username")
                        if (username.isBlank()) continue
                        add(username to item.optString("display").ifBlank { username })
                    }
                }
            }.getOrDefault(emptyList())
            finish(list)
        }
    }
    val filter = IntentFilter(Core.ACTION_CONVERSATIONS_RESULT)
    if (Build.VERSION.SDK_INT >= 33) {
        appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
    } else {
        @Suppress("DEPRECATION")
        appContext.registerReceiver(receiver, filter)
    }
    appContext.sendBroadcast(
        Intent(Core.ACTION_REQUEST_CONVERSATIONS)
            .setPackage(Core.HOST_PACKAGE)
            .putExtra(Core.EXTRA_REQUEST_ID, requestId),
    )
    handler.postDelayed({ finish(emptyList()) }, 5_000L)
}
