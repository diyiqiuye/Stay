package com.stay.group

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.HeaderViewListAdapter
import android.widget.ListView
import com.stay.core.Log2
import com.stay.dex.Symbols
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

object ConversationGroupHook {

    private class AdapterMethods(val getView: Method, val getCount: Method, val getItem: Method)

    private class Cache(val visible: IntArray, val rawToVisible: IntArray)

    private val caches = Collections.synchronizedMap(WeakHashMap<Any, Cache>())
    private val bindingAdapter = ThreadLocal<Any?>()
    private var adapterMethods: List<AdapterMethods> = emptyList()

    private var latestAdapter: WeakReference<Any>? = null
    private var latestList: WeakReference<ListView>? = null

    @Volatile
    private var bypassing = false

    @Volatile
    var activeFilter: GroupFilter = GroupFilter(GroupStore.all(), emptySet())
        private set

    @Volatile
    var onTabsDirty: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var lastUnreadAt = 0L

    fun install() {
        val targets = listOfNotNull(Symbols.convGetViewLegacy, Symbols.convGetViewMvvm)
            .distinctBy { it.declaringClass.name + "#" + it.name }
        if (targets.isEmpty()) {
            Log2.w("未解析到会话列表适配器，对话分组不可用")
            return
        }

        val resolved = ArrayList<AdapterMethods>(targets.size)
        for (getView in targets) {
            val getCount = findMethod(getView.declaringClass, "getCount", 0, Int::class.javaPrimitiveType)
            val getItem = findMethod(getView.declaringClass, "getItem", 1, Any::class.java)
            if (getCount == null || getItem == null) continue
            resolved += AdapterMethods(getView, getCount, getItem)
        }
        if (resolved.isEmpty()) {
            Log2.w("会话适配器方法不完整，对话分组不可用")
            return
        }
        adapterMethods = resolved

        for (methods in resolved) {
            runCatching {
                XposedBridge.hookMethod(methods.getCount, hookGetCount(methods))
                XposedBridge.hookMethod(methods.getView, hookGetView())
            }.onFailure { Log2.w("hook 会话适配器失败：${it.message}") }
        }
        Log2.i("对话分组过滤已安装：${resolved.map { it.getView.declaringClass.simpleName }}")
    }

    fun adapterUsernames(): Set<String> {
        val adapter = latestAdapter?.get() ?: return emptySet()
        val methods = adapterMethods.firstOrNull { it.getView.declaringClass.isInstance(adapter) }
            ?: return emptySet()
        bypassing = true
        try {
            val count = runCatching { methods.getCount.invoke(adapter) as? Int }.getOrNull() ?: return emptySet()
            if (count <= 0) return emptySet()
            val out = HashSet<String>(count * 2)
            for (i in 0 until count) {
                val item = runCatching { methods.getItem.invoke(adapter, i) }.getOrNull() ?: continue
                ConversationItem.usernameOf(item)?.let { out.add(it) }
            }
            return out
        } finally {
            bypassing = false
        }
    }

    private fun hookGetCount(methods: AdapterMethods) = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                val adapter = param.thisObject ?: return
                if (bypassing) return
                if (activeFilter.group.isAll) return

                if (!methods.getView.declaringClass.isInstance(adapter)) return
                val raw = param.result as? Int ?: return
                if (raw <= 0) return

                val cache = if (bindingAdapter.get() === adapter) caches[adapter]
                else rebuild(methods, adapter, raw)
                if (cache != null) param.result = cache.visible.size
                notifyDataChanged()
            } catch (t: Throwable) {
                Log2.d { "getCount 过滤异常：${t.message}" }
            }
        }
    }

    private fun hookGetView() = object : XC_MethodHook(XC_MethodHook.PRIORITY_HIGHEST) {
        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                val adapter = param.thisObject ?: return
                if (bypassing) return
                (param.args.getOrNull(2) as? ListView)?.let { listView ->
                    latestList = WeakReference(listView)
                    GroupTabsHost.installOnList(listView)
                }
                latestAdapter = WeakReference(adapter)
                if (activeFilter.group.isAll) return
                val position = param.args.getOrNull(0) as? Int ?: return
                val cache = caches[adapter] ?: return
                bindingAdapter.set(adapter)
                if (position in cache.visible.indices) {
                    param.args[0] = cache.visible[position]
                }
            } catch (t: Throwable) {
                Log2.d { "getView 过滤异常：${t.message}" }
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            if (bindingAdapter.get() === param.thisObject) bindingAdapter.remove()
        }
    }

    private fun rebuild(methods: AdapterMethods, adapter: Any, rawCount: Int): Cache? = synchronized(caches) {
        caches.remove(adapter)
        val filter = activeFilter
        val visible = ArrayList<Int>(rawCount)
        for (i in 0 until rawCount) {
            val item = runCatching { methods.getItem.invoke(adapter, i) }.getOrNull()
            if (filter.matches(item)) visible.add(i)
        }
        val arr = visible.toIntArray()
        val rawToVisible = IntArray(rawCount) { -1 }
        arr.forEachIndexed { visiblePos, rawPos -> if (rawPos in rawToVisible.indices) rawToVisible[rawPos] = visiblePos }
        Cache(arr, rawToVisible).also { caches[adapter] = it }
    }

    private fun clearCaches() = synchronized(caches) { caches.clear() }

    fun select(groupId: String?) {
        activeFilter = GroupFilter.of(groupId)
        clearCaches()
        refresh()
        Log2.i("对话分组切换到 ${activeFilter.group.id}（成员 ${activeFilter.members.size}）")
    }

    fun refresh() {
        val adapter = latestAdapter?.get()
        main.post {
            runCatching {
                (adapter as? BaseAdapter)?.notifyDataSetChanged()
                latestList?.get()?.let { list ->
                    if (list.adapter is HeaderViewListAdapter || list.adapter === adapter) {
                        list.setSelection(0)
                    }
                }
            }.onFailure { Log2.d { "刷新会话列表失败：${it.message}" } }
        }
    }

    fun onGroupsChanged() {
        GroupStore.invalidate()
        activeFilter = GroupFilter.of(activeFilter.group.id)
        clearCaches()
        refresh()
        onTabsDirty?.invoke()
    }

    private fun notifyDataChanged() {
        val now = SystemClock.uptimeMillis()
        if (now - lastUnreadAt < 1200) return
        lastUnreadAt = now
        onTabsDirty?.invoke()
    }

    private fun findMethod(clazz: Class<*>, name: String, params: Int, ret: Class<*>?): Method? {
        var c: Class<*>? = clazz
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            c.declaredMethods.firstOrNull { m ->
                m.name == name && m.parameterTypes.size == params &&
                    (ret == null || ret.isAssignableFrom(m.returnType))
            }?.let { return it }
            c = c.superclass
            depth++
        }
        return null
    }

    fun installFooterGuard(listView: ListView) {
        val listener = listView.onItemClickListener ?: return
        val click = findMethod(listener.javaClass, "onItemClick", 4, null) ?: return
        runCatching {
            XposedBridge.hookMethod(click, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val lv = param.args.getOrNull(0) as? ListView ?: return
                        val adapter = lv.adapter as? HeaderViewListAdapter ?: return
                        if (activeFilter.group.isAll) return
                        val position = lv.getPositionForView(param.args.getOrNull(1) as? View ?: return)
                        if (position >= adapter.headersCount &&
                            adapter.getItemViewType(position) == AdapterView.ITEM_VIEW_TYPE_HEADER_OR_FOOTER
                        ) {
                            param.result = null
                        }
                    } catch (t: Throwable) {
                        Log2.d { "页脚点击守卫异常：${t.message}" }
                    }
                }
            })
        }.onFailure { Log2.d { "hook 列表点击失败：${it.message}" } }
    }
}
