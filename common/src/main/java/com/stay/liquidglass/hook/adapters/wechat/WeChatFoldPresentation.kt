package com.stay.liquidglass.hook.adapters.wechat

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AbsListView
import com.stay.liquidglass.compat.XC_MethodHook
import java.util.WeakHashMap

internal object WeChatFoldPresentation {
    private val roots = WeakHashMap<View, Boolean>()
    private val banners = WeakHashMap<View, Boolean>()
    private val owners = WeakHashMap<View, java.lang.ref.WeakReference<View>>()
    private val actions = WeakHashMap<View, WeChatNativeFoldAction>()
    private val savedAlpha = WeakHashMap<View, Float>()
    private val preDrawListeners = WeakHashMap<View, ViewTreeObserver.OnPreDrawListener>()

    fun manage(root: View) {
        roots[root] = true
    }

    fun install(loader: ClassLoader) {
        val list = WeChatUiHooks.findClass("com.tencent.mm.ui.conversation.ConversationListView", loader)
        check(AbsListView::class.java.isAssignableFrom(list))
        installOwner(list)
        val recycler = runCatching { WeChatUiHooks.findClass("com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView", loader) }.getOrNull()
        if (recycler != null && ViewGroup::class.java.isAssignableFrom(recycler)) installOwner(recycler)
    }

    private fun installOwner(list: Class<*>) {
        val helperSetter = list.declaredMethods.singleOrNull {
            it.name == "setFoldHelper" && it.returnType == Void.TYPE &&
                it.parameterTypes.singleOrNull()?.isInterface == true
        }
        if (helperSetter != null) {
            WeChatUiHooks.hookMethod(helperSetter, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val owner = param.thisObject as? View ?: return
                    val helper = param.args.singleOrNull()
                    if (helper == null) actions.remove(owner)
                    else actions[owner] = WeChatNativeFoldAction(owner, helper)
                }
            })
        }
        val writer = list.getDeclaredMethod("setFoldBanner", View::class.java)
        check(writer.returnType == Void.TYPE)
        WeChatUiHooks.hookMethod(writer, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val owner = param.thisObject as? View ?: return
                val banner = param.args.firstOrNull() as? View
                if (banner == null) {
                    owners.remove(owner)?.get()?.let { previous ->
                        banners.remove(previous)
                        unsuppressBanner(previous)
                        previous.invalidate()
                    }
                    return
                }
                owners.put(owner, java.lang.ref.WeakReference(banner))?.get()?.let { previous ->
                    if (previous !== banner) {
                        banners.remove(previous)
                        unsuppressBanner(previous)
                        previous.invalidate()
                    }
                }
                banners[banner] = true
                suppressBanner(banner)
                banner.invalidate()
            }
        })
    }

    private fun suppressBanner(banner: View) {
        if (preDrawListeners.containsKey(banner)) {
            applyBannerSuppression(banner)
            return
        }
        val listener = object : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
            private var observer: ViewTreeObserver? = null

            fun bind() {
                val next = banner.viewTreeObserver
                if (observer === next) return
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
                observer = next
                next.addOnPreDrawListener(this)
            }

            override fun onPreDraw(): Boolean {
                applyBannerSuppression(banner)
                return true
            }

            override fun onViewAttachedToWindow(view: View) {
                bind()
                applyBannerSuppression(banner)
            }

            override fun onViewDetachedFromWindow(view: View) {
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
                observer = null
            }
        }
        preDrawListeners[banner] = listener
        banner.addOnAttachStateChangeListener(listener)
        listener.bind()
        applyBannerSuppression(banner)
    }

    private fun applyBannerSuppression(banner: View) {
        if (banners[banner] != true || roots[banner.rootView] != true || !isFloating(banner)) return
        if (!savedAlpha.containsKey(banner)) savedAlpha[banner] = banner.alpha
        if (banner.alpha != 0f) banner.alpha = 0f
    }

    private fun unsuppressBanner(banner: View) {
        preDrawListeners.remove(banner)?.let { listener ->
            banner.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
            if (listener is View.OnAttachStateChangeListener) {
                banner.removeOnAttachStateChangeListener(listener)
            }
        }
        savedAlpha.remove(banner)?.let { alpha ->
            if (banner.alpha != alpha) banner.alpha = alpha
        }
    }

    fun release(root: View) {
        roots.remove(root)
        owners.entries.removeAll { (owner, reference) ->
            val banner = reference.get()
            if (owner.rootView === root || banner?.rootView === root) {
                if (banner != null) {
                    banners.remove(banner)
                    unsuppressBanner(banner)
                }
                true
            } else {
                false
            }
        }
        actions.keys.removeAll { owner -> owner.rootView === root }
        root.invalidate()
    }

    fun nativeBanner(root: View): ViewGroup? {
        var banner: View? = null
        for ((owner, reference) in owners) {
            val candidate = reference.get() ?: continue
            if (owner.rootView !== root || candidate.rootView !== root || !candidate.isAttachedToWindow) continue
            if (banner != null && banner !== candidate) return null
            banner = candidate
        }
        return banner as? ViewGroup
    }

    fun nativeAction(root: View): WeChatNativeFoldAction? {
        var result: WeChatNativeFoldAction? = null
        for ((owner, action) in actions) {
            if (!owner.isAttachedToWindow || owner.rootView !== root || !owner.isShown) continue
            if (result != null) return null
            result = action
        }
        return result
    }

    fun nativeFeed(root: View): View? {
        var feed: View? = null
        for (owner in actions.keys) {
            if (!owner.isAttachedToWindow || owner.rootView !== root || !owner.isShown) continue
            if (feed != null) return null
            feed = owner
        }
        for (owner in owners.keys) {
            if (owner === feed || !owner.isAttachedToWindow || owner.rootView !== root || !owner.isShown) continue
            if (feed != null) return null
            feed = owner
        }
        return feed
    }

    fun isFloating(view: View): Boolean {
        var current: View? = view
        var wrapper = false
        while (current != null) {
            if (current is AbsListView || owners.containsKey(current) ||
                current.javaClass.name == "com.tencent.mm.ui.conversation.ConversationFolderItemView") return false
            if (banners[current] == true) wrapper = true
            current = current.parent as? View
        }
        return wrapper
    }
}
