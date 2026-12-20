package com.stay.core

import android.os.Build
import android.util.Log
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipFile

object NativeHook {

    const val TAG = "StayHook"

    private const val INIT_NONE = 0
    private const val INIT_OK = 1
    private const val INIT_FAILED = 2

    @Volatile
    private var initState = INIT_NONE

    val callbackMethod: Method by lazy {
        HookEntry::class.java.getDeclaredMethod("callback", Array<Any?>::class.java)
    }

    private external fun nativeInit(): Boolean
    private external fun nativeHookMethod(target: Executable, hooker: Any, callback: Method): Method?
    private external fun nativeDeoptimize(target: Executable): Boolean
    private external fun nativeTrustClassLoader(loader: ClassLoader): Boolean

    fun ensureInit(): Boolean {
        if (initState == INIT_OK) return true
        if (initState == INIT_FAILED) return false
        synchronized(this) {
            if (initState == INIT_OK) return true
            if (initState == INIT_FAILED) return false
            if (!loadLibrary()) {
                initState = INIT_FAILED
                return false
            }
            val ok = runCatching { nativeInit() }.getOrElse {
                Log.e(TAG, "LSPlant init failed", it)
                false
            }
            if (!ok) {
                Log.e(TAG, "LSPlant initialization returned false")
                initState = INIT_FAILED
                return false
            }
            runCatching { nativeTrustClassLoader(NativeHook::class.java.classLoader!!) }
                .onFailure { Log.w(TAG, "trust class loader failed", it) }
            initState = INIT_OK
            Log.i(TAG, "LSPlant initialized")
            return true
        }
    }

    fun hookMethod(member: Member, entry: HookEntry): Method? {
        if (!ensureInit()) return null
        val executable = member as? Executable ?: return null
        return runCatching {
            nativeHookMethod(executable, entry, callbackMethod)
        }.onFailure { Log.e(TAG, "hookMethod failed: $member", it) }.getOrNull()
    }

    fun deoptimize(executable: Executable): Boolean =
        initState == INIT_OK && runCatching { nativeDeoptimize(executable) }.getOrDefault(false)

    private fun loadLibrary(): Boolean {
        if (ModuleLibs.stayHookLoaded) {
            Log.i(TAG, "stay_hook preloaded from module")
            return true
        }
        runCatching {
            System.loadLibrary("stay_hook")
            Log.i(TAG, "loaded stay_hook from module path")
            return true
        }.onFailure { Log.d(TAG, "module stay_hook unavailable", it) }

        val app = Core.app ?: run {
            Log.e(TAG, "Application not ready")
            return false
        }
        return runCatching {
            val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" }
                ?: error("arm64-v8a required, supported=${Build.SUPPORTED_ABIS.joinToString()}")
            val sourceApk = Core.modulePath ?: runCatching {
                app.packageManager.getApplicationInfo(Core.MODULE_PACKAGE, 0).sourceDir
            }.getOrNull() ?: error("Stay APK path unavailable")
            val target = File(app.codeCacheDir, "libstay_hook.so")
            val entryName = "lib/$abi/libstay_hook.so"
            val expectedSize = ZipFile(sourceApk).use { zip ->
                val entry = zip.getEntry(entryName) ?: error("missing $entryName in $sourceApk")
                val size = entry.size
                zip.getInputStream(entry).use { input ->
                    val tmp = File(app.codeCacheDir, "libstay_hook.so.tmp")
                    tmp.outputStream().use { output -> input.copyTo(output) }
                    if (!tmp.renameTo(target)) {
                        target.delete()
                        tmp.renameTo(target)
                    }
                }
                size
            }
            if (!target.isFile || target.length() != expectedSize) {
                error("native library copy failed: ${target.length()} != $expectedSize")
            }
            System.load(target.absolutePath)
            Log.i(TAG, "loaded ${target.absolutePath}")
            true
        }.onFailure { Log.e(TAG, "load native library failed", it) }.getOrDefault(false)
    }
}

class HookEntry(val member: Member) {

    private val staticMember = Modifier.isStatic(member.modifiers)
    private val callbacks = CopyOnWriteArrayList<PrioritizedCallback>()
    private val ready = CountDownLatch(1)
    private val installThread: Thread? = Thread.currentThread()

    @Volatile
    private var backup: Method? = null

    @Volatile
    private var failure: Throwable? = null

    data class PrioritizedCallback(val callback: HookCallback, val priority: Int)

    fun addCallback(callback: HookCallback) {
        val registration = PrioritizedCallback(callback, callback.priority)
        synchronized(callbacks) {
            val index = callbacks.indexOfFirst { it.priority < registration.priority }
            if (index < 0) callbacks.add(registration) else callbacks.add(index, registration)
        }
    }

    fun completeInstallation(method: Method) {
        backup = method
        ready.countDown()
    }

    fun failInstallation(t: Throwable) {
        failure = t
        ready.countDown()
    }

    fun awaitBackup(): Method {
        backup?.let { return it }
        check(Thread.currentThread() !== installThread) { "reentrant access while installing $member" }
        var interrupted = false
        try {
            while (true) {
                try {
                    ready.await()
                    break
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
        return backup ?: throw IllegalStateException("LSPlant installation failed for $member", failure)
    }

    @Suppress("unused")
    fun callback(rawArgs: Array<Any?>): Any? {
        awaitBackup()
        val receiver: Any?
        val args: Array<Any?>
        if (staticMember) {
            receiver = null
            args = rawArgs
        } else {
            receiver = rawArgs.getOrNull(0)
            args = if (rawArgs.isEmpty()) rawArgs else rawArgs.copyOfRange(1, rawArgs.size)
        }
        return dispatch(this, receiver, args)
    }

    fun invokeOriginal(thisObject: Any?, args: Array<Any?>): Any? {
        val method = backup ?: awaitBackup()
        val result = try {
            method.invoke(if (staticMember) null else thisObject, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
        return if (member is Constructor<*>) null else result
    }

    private fun dispatch(entry: HookEntry, thisObject: Any?, args: Array<Any?>): Any? {
        val snapshot = entry.callbacks.toTypedArray()
        if (snapshot.isEmpty()) return entry.invokeOriginal(thisObject, args)
        val param = HookParam(thisObject, entry.member, args)
        param.proceedHandler = { newArgs -> entry.invokeOriginal(thisObject, newArgs) }
        var beforeCount = 0
        for (registration in snapshot) {
            if (param.resultSet) break
            try {
                registration.callback.beforeHookedMethod(param)
            } catch (t: Throwable) {
                Log.e(NativeHook.TAG, "before callback failed for ${entry.member}", t)
                param.resetAfterBeforeFailure()
            }
            beforeCount++
        }
        var failure: Throwable? = null
        if (!param.resultSet) {
            try {
                param.result = entry.invokeOriginal(thisObject, param.args)
            } catch (t: Throwable) {
                failure = t
            }
        }
        for (index in beforeCount - 1 downTo 0) {
            val registration = snapshot[index]
            try {
                registration.callback.afterHookedMethod(param)
            } catch (t: Throwable) {
                Log.e(NativeHook.TAG, "after callback failed for ${entry.member}", t)
            }
        }
        if (failure != null) throw failure
        return param.result
    }
}

object HooksImpl {

    private val entries = ConcurrentHashMap<Member, HookEntry>()

    fun add(member: Member, callback: HookCallback) {
        var entry = entries[member]
        if (entry == null) {
            val created = HookEntry(member)
            val existing = entries.putIfAbsent(member, created)
            if (existing == null) {
                created.addCallback(callback)
                try {
                    val backup = NativeHook.hookMethod(member, created)
                        ?: error("LSPlant hook failed: $member")
                    created.completeInstallation(backup)
                } catch (t: Throwable) {
                    entries.remove(member, created)
                    created.failInstallation(t)
                    throw t
                }
                return
            }
            entry = existing
        }
        entry.awaitBackup()
        entry.addCallback(callback)
    }
}

object NativeBridge {

    fun hookMethod(member: Member, callback: HookCallback) {
        HooksImpl.add(member, callback)
    }

    fun init() {
        NativeHook.ensureInit()
    }
}
