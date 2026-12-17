-keep class com.stay.XposedEntry { *; }
-keep class com.stay.ui.MainActivity { *; }

-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

-keep class org.luckypray.dexkit.** { *; }
-dontwarn org.luckypray.dexkit.**

-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
