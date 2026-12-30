package com.stay.liquidglass.hook.glasmio

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
import com.stay.core.ModuleResources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal class GlasmioWindow {
    private val scope = CoroutineScope(AndroidUiDispatcher.Main)
    val recomposer = Recomposer(scope.coroutineContext)
    private var users = 0
    private var focusedUsers = 0
    init { scope.launch { recomposer.runRecomposeAndApplyChanges() } }

    fun focusChanged(focused: Boolean) {
        if (focused) {
            if (++focusedUsers == 1) recomposer.resumeCompositionFrameClock()
        } else if (--focusedUsers == 0) recomposer.pauseCompositionFrameClock()
    }

    fun release(context: Context, active: Boolean) {
        if (active) focusChanged(false)
        if (--users != 0) return
        windows.remove(context)
        recomposer.cancel()
        scope.cancel()
    }

    companion object {
        private val windows = java.util.WeakHashMap<Context, java.lang.ref.WeakReference<GlasmioWindow>>()
        fun acquire(context: Context): GlasmioWindow {
            val scheduler = windows[context]?.get() ?: GlasmioWindow().also {
                windows[context] = java.lang.ref.WeakReference(it)
            }
            scheduler.users++
            scheduler.focusChanged(true)
            return scheduler
        }
    }
}

internal class GlasmioContext(base: Context) : ContextWrapper(base) {
    private val moduleResources = ModuleResources.resources(base)
    private val assetContext = object : ContextWrapper(base.applicationContext ?: base) {
        override fun getApplicationContext(): Context = this
        override fun getResources(): Resources = moduleResources ?: super.getResources()
        override fun getAssets() = moduleResources?.assets ?: super.getAssets()
    }
    override fun getApplicationContext(): Context = assetContext
    override fun getResources(): Resources = moduleResources ?: super.getResources()
    override fun getAssets() = moduleResources?.assets ?: super.getAssets()
    override fun getClassLoader(): ClassLoader = GlasmioContext::class.java.classLoader!!
}
