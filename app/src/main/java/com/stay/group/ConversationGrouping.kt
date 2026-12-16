package com.stay.group

import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols

object ConversationGrouping {

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        if (!Prefs.groupingEnabled()) {
            Log2.i("对话分组已在设置中关闭")
            return
        }
        if (!Symbols.groupingReady()) {
            Log2.w("未解析到会话列表适配器，对话分组不可用")
            return
        }
        installed = true
        ConversationGroupHook.install()
        ConversationGroupHook.select(ConversationGroupHook.activeFilter.group.id)
    }
}
