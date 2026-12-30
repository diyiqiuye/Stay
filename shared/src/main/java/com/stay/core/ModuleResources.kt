package com.stay.core

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import android.content.res.Resources
import java.io.File
import java.lang.ref.WeakReference

object ModuleResources {

    @Volatile
    private var cachedPath: String? = null

    @Volatile
    private var cached: WeakReference<Resources>? = null

    fun resources(context: Context): Resources? {
        val base = context.applicationContext ?: context
        val candidates = ArrayList<String>(4)
        val copied = File(base.filesDir, "stay_module.apk")
        if (copied.isFile) candidates.add(copied.absolutePath)
        Core.modulePath?.takeIf { it.isNotBlank() }?.let { candidates.add(it) }
        Core.moduleDir?.takeIf { it.isNotBlank() }?.let { candidates.add(File(it, "stay.apk").absolutePath) }
        for (path in candidates) {
            if (path == cachedPath) {
                cached?.get()?.let { return it }
            }
            val loaded = runCatching {
                val info = ApplicationInfo().apply {
                    packageName = Core.MODULE_PACKAGE
                    sourceDir = path
                    publicSourceDir = path
                }
                base.packageManager.getResourcesForApplication(info)
            }.getOrNull()
            if (loaded != null) {
                cachedPath = path
                cached = WeakReference(loaded)
                return loaded
            }
        }
        return runCatching {
            base.createPackageContext(Core.MODULE_PACKAGE, 0).resources
        }.getOrNull()
    }

    fun wrap(context: Context): Context {
        val moduleResources = resources(context) ?: return context
        if (context is ModuleContext) return context
        return ModuleContext(context, moduleResources)
    }

    private class ModuleContext(
        base: Context,
        private val moduleResources: Resources,
    ) : ContextWrapper(base) {
        private val application = object : ContextWrapper(base.applicationContext ?: base) {
            override fun getApplicationContext(): Context = this
            override fun getAssets(): AssetManager = moduleResources.assets
            override fun getClassLoader(): ClassLoader = ModuleContext::class.java.classLoader!!
        }

        override fun getApplicationContext(): Context = application
        override fun getAssets(): AssetManager = moduleResources.assets
        override fun getClassLoader(): ClassLoader = ModuleContext::class.java.classLoader!!
    }
}
