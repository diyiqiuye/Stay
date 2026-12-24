package com.stay.liquidglass.hook.adapters.wechat

import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import com.stay.liquidglass.compat.XC_MethodHook
import java.util.WeakHashMap

internal object WeChatHeaderDivider {
    private val savedAlpha = WeakHashMap<View, Pair<Paint, Int>>()

    fun install(loader: ClassLoader) {
        val list = WeChatUiHooks.findClass("com.tencent.mm.ui.conversation.ConversationListView", loader)
        val paintField = list.declaredFields.firstOrNull { it.type == Paint::class.java && it.name == "q" }
            ?: list.declaredFields.firstOrNull { it.type == Paint::class.java }
        paintField?.let { runCatching { it.isAccessible = true } }
        WeChatUiHooks.hookAllMethods(list, "dispatchDraw", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val view = param.thisObject as? View ?: return
                if (!WeChatChatToolbarGradient.nativeMainHeaderVisible(view.rootView)) return
                val field = paintField ?: return
                val paint = runCatching { field.get(view) as? Paint }.getOrNull() ?: return
                if (savedAlpha.containsKey(view)) return
                savedAlpha[view] = paint to paint.alpha
                if (paint.alpha != 0) paint.alpha = 0
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                val view = param.thisObject as? View ?: return
                savedAlpha.remove(view)?.let { (paint, alpha) ->
                    if (paint.alpha != alpha) paint.alpha = alpha
                }
            }
        })

        val overlay = WeChatUiHooks.findClass("androidx.appcompat.widget.ActionBarOverlayLayout", loader)
        val field = overlay.declaredFields.singleOrNull {
            !java.lang.reflect.Modifier.isStatic(it.modifiers) && Drawable::class.java.isAssignableFrom(it.type)
        }?.apply { isAccessible = true } ?: error("Ambiguous AppCompat header overlay contract")
        WeChatUiHooks.hookAllMethods(overlay, "draw", object : XC_MethodHook() {
            private val saved = ThreadLocal.withInitial { ArrayDeque<Pair<ViewGroup, Drawable?>>() }
            override fun beforeHookedMethod(param: MethodHookParam) {
                val root = param.thisObject as? ViewGroup ?: return
                if (!WeChatChatToolbarGradient.managesHeader(root) &&
                    !WeChatChatConversationHeader.managesOverlay(root)) return
                saved.get().addLast(root to (field.get(root) as? Drawable))
                field.set(root, null)
            }
            override fun afterHookedMethod(param: MethodHookParam) {
                val stack = saved.get()
                val entry = stack.lastOrNull()?.takeIf { it.first === param.thisObject } ?: return
                stack.removeLast()
                field.set(param.thisObject, entry.second)
                if (stack.isEmpty()) saved.remove()
            }
        })
    }
}
