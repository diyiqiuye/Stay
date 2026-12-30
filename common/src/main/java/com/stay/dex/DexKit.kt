package com.stay.dex

import com.stay.core.Log2
import org.luckypray.dexkit.DexKitBridge

 




object DexKit {

    @Volatile
    private var bridge: DexKitBridge? = null

    @Volatile
    private var loaderRef: ClassLoader? = null

    @Synchronized
    fun get(loader: ClassLoader): DexKitBridge? {
        val existing = bridge
        if (existing != null && loaderRef === loader) return existing
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("DexKit：libdexkit.so 不可用")
            return null
        }
        val created = runCatching { DexKitBridge.create(loader, true) }
            .onFailure { Log2.e("DexKitBridge 创建失败", it) }
            .getOrNull() ?: return null
        bridge = created
        loaderRef = loader
        return created
    }
}
