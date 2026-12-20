package com.stay.dex

import android.os.Build
import com.stay.core.Core
import com.stay.core.Log2
import java.io.File
import java.util.zip.ZipFile

object DexKitLoader {

    private const val LIB_NAME = "libdexkit.so"

    @Volatile
    private var state: Boolean? = null

    fun ensureLoaded(): Boolean {
        state?.let { return it }
        synchronized(this) {
            state?.let { return it }
            val ok = load()
            state = ok
            return ok
        }
    }

    private fun load(): Boolean {
        if (com.stay.core.ModuleLibs.dexKitLoaded) {
            Log2.i("$LIB_NAME 已从模块预加载")
            return true
        }

        runCatching {
            System.loadLibrary("dexkit")
            Log2.i("$LIB_NAME 已通过 System.loadLibrary 加载")
            return true
        }.onFailure { Log2.d { "System.loadLibrary 加载 $LIB_NAME 不可用：${it.message}" } }

        val app = Core.app
        if (app == null) {
            Log2.e("Application 未就绪，无法加载 $LIB_NAME")
            return false
        }

        val moduleApk = Core.modulePath
            ?: runCatching {
                app.packageManager.getApplicationInfo(Core.MODULE_PACKAGE, 0).sourceDir
            }.getOrNull()
        if (moduleApk == null) {
            Log2.w("无法获取模块 APK 路径，$LIB_NAME 加载失败")
            return false
        }

        runCatching {
            val target = File(app.codeCacheDir, LIB_NAME)
            ZipFile(moduleApk).use { zip ->
                for (abi in Build.SUPPORTED_ABIS) {
                    val entry = zip.getEntry("lib/$abi/$LIB_NAME") ?: continue
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    System.load(target.absolutePath)
                    Log2.i("$LIB_NAME 已从模块 APK 解出并加载（$abi）：${target.absolutePath}")
                    return true
                }
            }
            Log2.w("模块 APK 内没有匹配当前 ABI 的 $LIB_NAME（SUPPORTED_ABIS=${Build.SUPPORTED_ABIS.joinToString()}）")
        }.onFailure { Log2.w("解包加载 $LIB_NAME 失败：${it.message}") }

        runCatching {
            val info = app.packageManager.getApplicationInfo(Core.MODULE_PACKAGE, 0)
            val candidate = File(info.nativeLibraryDir, LIB_NAME)
            if (candidate.isFile) {
                System.load(candidate.absolutePath)
                Log2.i("$LIB_NAME 已从 nativeLibraryDir 加载：${candidate.absolutePath}")
                return true
            }
        }.onFailure { Log2.d { "nativeLibraryDir 方式不可用：${it.message}" } }

        Log2.e("$LIB_NAME 加载失败：DexKit 不可用，符号解析无法进行")
        return false
    }
}
