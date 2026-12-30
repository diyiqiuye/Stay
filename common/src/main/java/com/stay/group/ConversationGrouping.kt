package com.stay.group

import com.stay.core.Prefs

object ConversationGrouping {

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        ConversationGroupHook.install(loader)
        if (Prefs.groupingEnabled()) {
            ConversationGroupHook.select(ConversationGroupHook.activeFilter.group.id)
        } else {
        }
    }
}
