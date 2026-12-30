-keep class com.stay.zygisk.StayEntry { *; }
-keep class com.stay.zygisk.StayLoader { *; }

-keep class com.stay.core.NativeHook { *; }

-keepclassmembers class com.stay.core.HookEntry {
    public java.lang.Object callback(java.lang.Object[]);
}

-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontwarn io.github.libxposed.**
