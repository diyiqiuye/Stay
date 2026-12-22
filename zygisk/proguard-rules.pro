# Zygisk entrypoint invoked reflectively by ZygoteLoader.
-keep class com.stay.zygisk.StayEntry { *; }
-keep class com.stay.zygisk.StayLoader { *; }

# JNI symbols are resolved by name: Java_com_stay_core_NativeHook_native*
-keep class com.stay.core.NativeHook { *; }

# HookEntry.callback is looked up with getDeclaredMethod("callback", Object[].class)
# and invoked from LSPlant callbacks.
-keepclassmembers class com.stay.core.HookEntry {
    public java.lang.Object callback(java.lang.Object[]);
}

-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn io.github.libxposed.**
