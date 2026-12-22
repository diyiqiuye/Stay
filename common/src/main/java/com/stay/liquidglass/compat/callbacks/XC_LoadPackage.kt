package com.stay.liquidglass.compat.callbacks

/** Adapter input independent of framework lifecycle types. */
class XC_LoadPackage private constructor() {
    class LoadPackageParam {
        @JvmField var packageName: String = "com.tencent.mm"
        @JvmField var processName: String = "com.tencent.mm"
        lateinit var classLoader: ClassLoader
    }
}
