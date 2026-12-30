package com.stay.hook

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.stay.core.Log2
import com.stay.core.Prefs
import java.util.WeakHashMap

internal object StayOfficialPageController {

    private val controllers = WeakHashMap<Activity, StayOfficialPageHost>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dbListenersInstalled = false
    private var pendingDbRefresh = false

    fun attach(activity: Activity) {
        if (!Prefs.bizMessageList()) return
        if (controllers.containsKey(activity)) return
        val adapter = findAdapter(activity) ?: return
        val host = StayOfficialPageHost(activity, adapter)
        controllers[activity] = host
        runCatching {
            activity.setContentView(host.view)
            hideNativeChrome(activity, host.view)
        }.onFailure {
            controllers.remove(activity)
            host.destroy()
            Log2.w("StayOfficialPage 挂载失败：${it.message}")
            return
        }
        installDbListeners()
        host.attach()
    }

    fun onResume(activity: Activity) {
        controllers[activity]?.onResume()
    }

    fun onPause(activity: Activity) {
        controllers[activity]?.onPause()
    }

    fun onDestroy(activity: Activity) {
        controllers.remove(activity)?.destroy()
    }

    private fun findAdapter(activity: Activity): Any? {
        val fields = activity.javaClass.declaredFields
        val field = fields.firstOrNull { it.name == "f" && it.type.name.endsWith(".brandservice.l") }
            ?: fields.firstOrNull { it.type.name.endsWith(".brandservice.l") }
            ?: fields.firstOrNull { it.name == "f" }
            ?: return null
        field.isAccessible = true
        return runCatching { field.get(activity) }.getOrNull()
    }

    private fun hideNativeChrome(activity: Activity, page: View) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        var child: View = page
        var parent = page.parent as? ViewGroup
        while (parent != null) {
            for (i in 0 until parent.childCount) {
                val sibling = parent.getChildAt(i)
                if (sibling !== child && sibling.visibility != View.GONE) {
                    sibling.visibility = View.GONE
                }
            }
            if (parent === decor) break
            child = parent
            parent = parent.parent as? ViewGroup
        }
    }

    private fun installDbListeners() {
        if (dbListenersInstalled) return
        dbListenersInstalled = true
        Db.addInsertListener(object : Db.InsertListener {
            override fun onInsert(table: String, values: android.content.ContentValues) {
                if (table.equals("rconversation", ignoreCase = true)) scheduleDbRefresh()
            }
        })
        Db.addUpdateListener(object : Db.UpdateListener {
            override fun onUpdate(
                table: String,
                values: android.content.ContentValues,
                whereClause: String?,
                whereArgs: Array<String>?,
                conflictAlgorithm: Int,
            ) {
                if (table.equals("rconversation", ignoreCase = true)) scheduleDbRefresh()
            }
        })
    }

    private fun scheduleDbRefresh() {
        mainHandler.post {
            if (pendingDbRefresh) return@post
            pendingDbRefresh = true
            mainHandler.postDelayed({
                pendingDbRefresh = false
                controllers.values.toList().forEach { it.onDbChanged() }
            }, 180L)
        }
    }
}

private class StayOfficialPageHost(
    private val activity: Activity,
    private val adapter: Any,
) {

    private val owners = StayOfficialOwners()
    private val handler = Handler(Looper.getMainLooper())
    private val cardsState = mutableStateOf<List<StayOfficialCard>>(emptyList())
    private var loadedOnce = false
    private var resumed = false
    private var destroyed = false
    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (!resumed || destroyed) return
            refreshData()
            handler.postDelayed(this, 2000L)
        }
    }
    private val dbRefreshRunnable = Runnable {
        if (resumed && !destroyed) refreshData()
    }

    val view: ComposeView = ComposeView(activity).apply {
        setBackgroundColor(Color.TRANSPARENT)
        StayComposeOwners.attach(this, owners, owners, owners)
        setContent {
            StayOfficialApp(
                cards = cardsState.value,
                onBack = {
                    if (!destroyed) {
                        @Suppress("DEPRECATION")
                        activity.onBackPressed()
                    }
                },
                onOpenArticle = { card, article -> openArticle(card, article) },
                onOpenProfile = { card -> openProfile(card) },
            )
        }
    }
    init {
        applyWindowAppearance()
    }

    fun attach() {
        owners.setState(Lifecycle.State.RESUMED)
        refreshData()
    }

    fun onResume() {
        if (destroyed) return
        resumed = true
        owners.setState(Lifecycle.State.RESUMED)
        applyWindowAppearance()
        refreshData()
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, 2000L)
    }

    fun onPause() {
        resumed = false
        owners.setState(Lifecycle.State.STARTED)
        handler.removeCallbacks(refreshRunnable)
        handler.removeCallbacks(dbRefreshRunnable)
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        onPause()
        handler.removeCallbacksAndMessages(null)
        owners.setDestroyed()
        view.disposeComposition()
    }

    fun onDbChanged() {
        if (!resumed || destroyed) return
        handler.removeCallbacks(dbRefreshRunnable)
        handler.postDelayed(dbRefreshRunnable, 120L)
    }

    private fun refreshData() {
        if (destroyed) return
        val loaded = runCatching { StayOfficialData.load(adapter, activity) }.getOrNull() ?: return
        if (loadedOnce && loaded == cardsState.value) return
        loadedOnce = true
        cardsState.value = loaded
    }

    private fun openArticle(card: StayOfficialCard, article: StayOfficialArticle) {
        if (destroyed) return
        refreshData()
        val freshCard = cardsState.value.firstOrNull { it.username == card.username } ?: card
        val freshArticle = if (article.url.isNotBlank()) {
            freshCard.articles.firstOrNull { it.url == article.url }
                ?: freshCard.articles.firstOrNull { it.title == article.title }
                ?: freshCard.articles.firstOrNull()
                ?: article
        } else {
            freshCard.articles.firstOrNull() ?: article
        }
        StayOfficialData.openArticle(activity, freshCard, freshArticle)
    }

    private fun openProfile(card: StayOfficialCard) {
        if (destroyed) return
        StayOfficialData.openProfile(activity, card)
    }

    private fun applyWindowAppearance() {
        val night = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val window = activity.window
        runCatching {
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val appearance = if (night) 0 else mask
            window.insetsController?.setSystemBarsAppearance(appearance, mask)
        }
    }
}

private class StayOfficialOwners : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val registry = LifecycleRegistry(this)
    private val savedController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    init {
        savedController.performAttach()
        savedController.performRestore(Bundle())
        registry.currentState = Lifecycle.State.CREATED
    }

    fun setState(state: Lifecycle.State) {
        val current = registry.currentState
        if (current == Lifecycle.State.DESTROYED) return
        if (state == Lifecycle.State.RESUMED && current == Lifecycle.State.CREATED) {
            registry.currentState = Lifecycle.State.STARTED
        }
        registry.currentState = state
    }

    fun setDestroyed() {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }
}
