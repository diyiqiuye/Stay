package com.stay.group

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.HeaderViewListAdapter
import android.widget.ListView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

object ConversationGroupHook {

    private class AdapterMethods(val getView: Method, val getCount: Method, val getItem: Method)

    private class Cache(val rawCount: Int, val visible: IntArray, val rawToVisible: IntArray)

    private const val CONV_RECYCLER = "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView"
    private const val WX_ADAPTER = "com.tencent.mm.view.recyclerview.WxRecyclerAdapter"

    private val caches = Collections.synchronizedMap(WeakHashMap<Any, Cache>())
    private val seenRecyclers = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val mvvmLists = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    )
    private val bindingAdapter = ThreadLocal<Any?>()
    private var adapterMethods: List<AdapterMethods> = emptyList()

    private var latestAdapter: WeakReference<Any>? = null
    private var latestList: WeakReference<ListView>? = null
    private var latestRecyclerAdapter: WeakReference<Any>? = null
    private var latestRecycler: WeakReference<View>? = null

    private var recyclerInstalled = false
    private var recyclerDataField: Field? = null
    private var recyclerGetAdapter: Method? = null

    @Volatile
    private var convRowClass: Class<*>? = null

    @Volatile
    private var pendingAnchor = false

    @Volatile
    private var lastEnabled = false

    private var setSelectionWithOffsetMethod: Method? = null

    private val hookedAdapterClasses = Collections.synchronizedSet(HashSet<Class<*>>())

    @Volatile
    private var bypassing = false

    @Volatile
    var activeFilter: GroupFilter = GroupFilter(GroupStore.all(), emptySet())
        private set

    @Volatile
    var onTabsDirty: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var lastUnreadAt = 0L

    fun install(loader: ClassLoader) {
        lastEnabled = Prefs.groupingEnabled()
        Prefs.addConfigListener(Runnable { onConfigChanged() })
        val recycler = installRecycler(loader)
        val legacy = installLegacy()
        if (!recycler && !legacy) {
            Log2.w("未找到可用的会话列表适配器，对话分组不可用")
        }
    }

    private fun onConfigChanged() {
        val enabled = Prefs.groupingEnabled()
        if (enabled == lastEnabled) return
        lastEnabled = enabled
        if (enabled) {
            Log2.i("对话分组已热开启")
            main.post {
                activeFilter = GroupFilter.of(activeFilter.group.id)
                clearCaches()
                latestRecycler?.get()?.let { GroupTabsHost.installOnRecycler(it) }
                latestList?.get()?.let { GroupTabsHost.installOnList(it) }
            }
        } else {
            Log2.i("对话分组已热关闭")
            main.post {
                if (!activeFilter.group.isAll) {
                    activeFilter = GroupFilter.of(GroupStore.all().id)
                    pendingAnchor = false
                    clearCaches()
                    refresh()
                } else {
                    clearCaches()
                }
            }
        }
    }

    private fun installLegacy(): Boolean {
        val targets = listOfNotNull(Symbols.convGetViewLegacy, Symbols.convGetViewMvvm)
            .distinctBy { it.declaringClass.name + "#" + it.name }
        if (targets.isEmpty()) return false

        val resolved = ArrayList<AdapterMethods>(targets.size)
        for (getView in targets) {
            val getCount = findMethod(getView.declaringClass, "getCount", 0, Int::class.javaPrimitiveType)
            val getItem = findMethod(getView.declaringClass, "getItem", 1, Any::class.java)
            if (getCount == null || getItem == null) continue
            resolved += AdapterMethods(getView, getCount, getItem)
        }
        if (resolved.isEmpty()) return false
        adapterMethods = resolved

        for (methods in resolved) {
            runCatching {
                Hooks.hookMethod(methods.getCount, hookGetCount(methods))
                Hooks.hookMethod(methods.getView, hookGetView())
            }.onFailure { Log2.w("hook 会话适配器失败：${it.message}") }
        }
        Log2.i("对话分组过滤已安装：${resolved.map { it.getView.declaringClass.simpleName }}")
        return true
    }

    private fun installRecycler(loader: ClassLoader): Boolean {
        if (recyclerInstalled) return true
        val recycler = runCatching { Class.forName(CONV_RECYCLER, false, loader) }.getOrNull()
            ?: return false
        val wxAdapter = runCatching { Class.forName(WX_ADAPTER, false, loader) }.getOrNull()
            ?: return false
        val dataField = runCatching {
            wxAdapter.getDeclaredField("data").apply { isAccessible = true }
        }.getOrNull() ?: return false
        val getAdapter = recycler.methods.firstOrNull {
            it.name == "getAdapter" && it.parameterTypes.isEmpty()
        } ?: return false
        recyclerDataField = dataField
        recyclerGetAdapter = getAdapter

        var hooked = 0
        val setAdapter = findDeclared(recycler, "setAdapter") { it.parameterTypes.size == 1 }
        val onDraw = findDeclared(recycler, "onDraw") { it.parameterTypes.size == 1 }

        if (setAdapter != null) {
            Hooks.hookMethod(setAdapter, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val rv = param.thisObject as? View ?: return
                    val adapter = param.args.getOrNull(0) ?: recyclerAdapterOf(rv)
                    markRecycler(rv, adapter)
                    captureMvvmList(adapter)
                    hookAdapterUpdate(adapter)
                    GroupTabsHost.installOnRecycler(rv)
                }
            })
            hooked++
        }
        if (onDraw != null) {
            Hooks.hookMethod(onDraw, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val rv = param.thisObject as? View ?: return
                    if (seenRecyclers.put(rv, true) == null) ensureRecycler(rv)
                }
            })
            hooked++
        }

        val queryPage = Symbols.convQueryPage
        if (queryPage != null) {
            queryPage.isAccessible = true
            Hooks.hookMethod(queryPage, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    runCatching {
                        val page = param.result ?: return
                        val rows = listFieldValue(page) ?: return
                        filterRows(rows)
                    }.onFailure { Log2.d { "过滤会话分页失败：${it.message}" } }
                }
            })
            hooked++
        }

        val submitUiChange = Symbols.convSubmitUiChange
        if (submitUiChange != null) {
            submitUiChange.isAccessible = true
            Hooks.hookMethod(submitUiChange, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    runCatching {
                        val pending = param.args.getOrNull(0) ?: return
                        val rows = listFieldValue(pending) ?: return
                        filterRows(rows)
                    }.onFailure { Log2.d { "过滤会话更新失败：${it.message}" } }
                }
            })
            hooked++
        }

        val onLayout = findDeclared(recycler, "onLayout") {
            it.parameterTypes.size == 5 &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType
        }
        val adjustFooter = findDeclared(recycler, "o1") { it.parameterTypes.isEmpty() }
        val anchorMethod = findDeclared(recycler, "setSelectionWithOffset") { it.parameterTypes.size == 1 }
        if (anchorMethod != null) {
            runCatching { anchorMethod.isAccessible = true }
            setSelectionWithOffsetMethod = anchorMethod
        }
        if (onLayout != null && adjustFooter != null) {
            runCatching { adjustFooter.isAccessible = true }
            Hooks.hookMethod(onLayout, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.groupingEnabled()) return
                    val rv = param.thisObject ?: return
                    runCatching { adjustFooter.invoke(rv) }
                        .onFailure { Log2.d { "预调整空 footer 失败：${it.message}" } }
                    val anchor = setSelectionWithOffsetMethod
                    if (pendingAnchor && anchor != null) {
                        pendingAnchor = false
                        runCatching { anchor.invoke(rv, 1) }
                            .onFailure { Log2.d { "预锚定会话列表失败：${it.message}" } }
                    }
                }
            })
            hooked++
        }
        if (hooked < 2) return false
        recyclerInstalled = true
        Log2.i("对话分组 RecyclerView 数据源 hook 已安装：$hooked 处")
        return true
    }

    private fun hookAdapterUpdate(adapter: Any?) {
        if (adapter == null) return
        val cls = adapter.javaClass
        if (!hookedAdapterClasses.add(cls)) return
        val update = findDeclared(cls, "o") {
            it.parameterTypes.size == 1 && it.parameterTypes[0].name == "cy3.s1"
        } ?: return
        runCatching {
            update.isAccessible = true
            Hooks.hookMethod(update, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.groupingEnabled()) return
                    if (!pendingAnchor) return
                    pendingAnchor = false
                    val target = latestRecycler?.get() ?: return
                    val anchor = setSelectionWithOffsetMethod ?: return
                    runCatching { anchor.invoke(target, 1) }
                        .onFailure { Log2.d { "预锚定会话列表失败：${it.message}" } }
                }
            })
        }.onFailure { Log2.d { "hook 会话适配器更新失败：${it.message}" } }
    }

    private fun findDeclared(clazz: Class<*>, name: String, predicate: (Method) -> Boolean): Method? {
        var c: Class<*>? = clazz
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            c.declaredMethods.firstOrNull { it.name == name && predicate(it) }?.let { return it }
            c = c.superclass
            depth++
        }
        return null
    }

    private fun dataOf(adapter: Any): ArrayList<*>? {
        val field = recyclerDataField ?: return null
        return runCatching { field.get(adapter) as? ArrayList<*> }.getOrNull()
    }

    private fun recyclerAdapterOf(recycler: View): Any? {
        val method = recyclerGetAdapter ?: return null
        return runCatching { method.invoke(recycler) }.getOrNull()
    }

    private fun markRecycler(recycler: View, adapter: Any?) {
        latestRecycler = WeakReference(recycler)
        if (adapter != null) {
            latestRecyclerAdapter = WeakReference(adapter)
        }
    }

    private fun ensureRecycler(recycler: View) {
        latestRecycler = WeakReference(recycler)
        val adapter = recyclerAdapterOf(recycler)
        if (adapter != null) {
            latestRecyclerAdapter = WeakReference(adapter)
            captureMvvmList(adapter)
            hookAdapterUpdate(adapter)
        }
        GroupTabsHost.installOnRecycler(recycler)
    }

    private fun captureMvvmList(adapter: Any?) {
        if (adapter == null) return
        val listClass = Symbols.convSubmitUiChange?.declaringClass ?: return
        var c: Class<*>? = adapter.javaClass
        while (c != null && c != Any::class.java) {
            for (field in c.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                if (!listClass.isAssignableFrom(field.type)) continue
                field.isAccessible = true
                val value = runCatching { field.get(adapter) }.getOrNull() ?: continue
                synchronized(mvvmLists) { mvvmLists.add(value) }
                return
            }
            c = c.superclass
        }
    }

    private fun listFieldValue(target: Any): MutableList<Any>? {
        var c: Class<*>? = target.javaClass
        var fallback: MutableList<Any>? = null
        while (c != null && c != Any::class.java) {
            for (field in c.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                val type = field.type
                if (!List::class.java.isAssignableFrom(type)) continue
                field.isAccessible = true
                val value = runCatching { field.get(target) }.getOrNull()
                    as? MutableList<Any> ?: continue
                if (type == ArrayList::class.java) return value
                if (fallback == null) fallback = value
            }
            c = c.superclass
        }
        return fallback
    }

    private fun filterRows(rows: MutableList<Any>) {
        if (!Prefs.groupingEnabled()) return
        val filter = activeFilter
        if (filter.group.isAll) return
        var rowClass = convRowClass
        if (rowClass == null) {
            for (item in rows) {
                if (ConversationItem.usernameOf(item) != null) {
                    rowClass = item.javaClass
                    convRowClass = rowClass
                    break
                }
            }
        }
        val type = rowClass
        rows.removeAll { row ->
            val username = ConversationItem.usernameOf(row)
            if (username != null) return@removeAll !filter.matches(row)
            type != null && type.isInstance(row) && !filter.matches(row)
        }
    }

    fun adapterUsernames(): Set<String> {
        val recyclerAdapter = latestRecyclerAdapter?.get()
        if (recyclerAdapter != null) {
            val list = dataOf(recyclerAdapter)
            if (list != null) {
                val out = HashSet<String>(list.size * 2)
                for (item in list) {
                    ConversationItem.usernameOf(item)?.let { out.add(it) }
                }
                return out
            }
        }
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

    private fun hookGetCount(methods: AdapterMethods) = object : HookCallback() {
        override fun afterHookedMethod(param: HookParam) {
            try {
                val adapter = param.thisObject ?: return
                if (bypassing) return
                if (!Prefs.groupingEnabled()) return
                if (activeFilter.group.isAll) return

                if (!methods.getView.declaringClass.isInstance(adapter)) return
                val raw = param.result as? Int ?: return
                if (raw <= 0) return

                val cache = if (bindingAdapter.get() === adapter) caches[adapter]
                else rebuildLegacyCache(methods, adapter, raw)
                if (cache != null) param.result = cache.visible.size
                notifyDataChanged()
            } catch (t: Throwable) {
                Log2.d { "getCount 回调异常：${t.message}" }
            }
        }
    }

    private fun hookGetView() = object : HookCallback(HookCallback.PRIORITY_HIGHEST) {
        override fun beforeHookedMethod(param: HookParam) {
            try {
                val adapter = param.thisObject ?: return
                if (bypassing) return
                (param.args.getOrNull(2) as? ListView)?.let { listView ->
                    latestList = WeakReference(listView)
                    GroupTabsHost.installOnList(listView)
                }
                latestAdapter = WeakReference(adapter)
                if (!Prefs.groupingEnabled()) return
                if (activeFilter.group.isAll) return
                val position = param.args.getOrNull(0) as? Int ?: return
                val cache = caches[adapter] ?: return
                bindingAdapter.set(adapter)
                if (position in cache.visible.indices) {
                    param.args[0] = cache.visible[position]
                }
            } catch (t: Throwable) {
                Log2.d { "getView 回调异常：${t.message}" }
            }
        }

        override fun afterHookedMethod(param: HookParam) {
            if (bindingAdapter.get() === param.thisObject) bindingAdapter.remove()
        }
    }

    private fun rebuildLegacyCache(methods: AdapterMethods, adapter: Any, rawCount: Int): Cache? = synchronized(caches) {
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
        Cache(rawCount, arr, rawToVisible).also { caches[adapter] = it }
    }

    private fun clearCaches() = synchronized(caches) { caches.clear() }

    fun select(groupId: String?) {
        if (!Prefs.groupingEnabled()) return
        activeFilter = GroupFilter.of(groupId)
        clearCaches()
        refresh()
        Log2.i("对话分组切换到 ${activeFilter.group.id}（成员 ${activeFilter.members.size}）")
    }

    fun refresh() {
        pendingAnchor = true
        val lists = synchronized(mvvmLists) { mvvmLists.toList() }
        val recyclerAdapter = latestRecyclerAdapter?.get()
        val recycler = latestRecycler?.get()
        val adapter = latestAdapter?.get()
        main.post {
            runCatching {
                val refreshAll = Symbols.convRefreshAll
                if (lists.isNotEmpty() && refreshAll != null) {
                    for (list in lists) {
                        runCatching { refreshAll.invoke(null, list, null, 1, null) }
                            .onFailure { Log2.d { "刷新会话数据源失败：${it.message}" } }
                    }
                    return@runCatching
                }
                if (recyclerAdapter != null) {
                    notifyRecyclerAdapter(recyclerAdapter)
                } else {
                    (adapter as? BaseAdapter)?.notifyDataSetChanged()
                    latestList?.get()?.let { list ->
                        if (list.adapter is HeaderViewListAdapter || list.adapter === adapter) {
                            list.setSelection(0)
                        }
                    }
                }
            }.onFailure { Log2.d { "刷新会话列表失败：${it.message}" } }
        }
    }

    private fun notifyRecyclerAdapter(adapter: Any) {
        val notify = adapter.javaClass.methods.firstOrNull {
            it.name == "notifyDataSetChanged" && it.parameterTypes.isEmpty()
        }
        runCatching { notify?.invoke(adapter) }
    }

    fun onGroupsChanged() {
        if (!Prefs.groupingEnabled()) return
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
            Hooks.hookMethod(click, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    try {
                        val lv = param.args.getOrNull(0) as? ListView ?: return
                        val adapter = lv.adapter as? HeaderViewListAdapter ?: return
                        if (!Prefs.groupingEnabled()) return
                        if (activeFilter.group.isAll) return
                        val position = lv.getPositionForView(param.args.getOrNull(1) as? View ?: return)
                        if (position >= adapter.headersCount &&
                            adapter.getItemViewType(position) == AdapterView.ITEM_VIEW_TYPE_HEADER_OR_FOOTER
                        ) {
                            param.result = null
                        }
                    } catch (t: Throwable) {
                        Log2.d { "页脚点击拦截异常：${t.message}" }
                    }
                }
            })
        }.onFailure { Log2.d { "hook 列表点击失败：${it.message}" } }
    }
}
