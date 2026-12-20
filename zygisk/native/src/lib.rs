mod art;
mod logging;

use jni::sys::{JNI_FALSE, JNI_TRUE, JNIEnv as RawJNIEnv, jboolean, jobject};

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_stay_core_NativeHook_nativeInit(
    env: *mut RawJNIEnv,
    _this: jobject,
) -> jboolean {
    if env.is_null() {
        loge!("nativeInit env is null");
        return JNI_FALSE;
    }
    if art::init(env) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_stay_core_NativeHook_nativeHookMethod(
    env: *mut RawJNIEnv,
    _this: jobject,
    target: jobject,
    hooker: jobject,
    callback: jobject,
) -> jobject {
    art::hook_method(env, target, hooker, callback)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_stay_core_NativeHook_nativeDeoptimize(
    env: *mut RawJNIEnv,
    _this: jobject,
    target: jobject,
) -> jboolean {
    if art::deoptimize(env, target) { JNI_TRUE } else { JNI_FALSE }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_stay_core_NativeHook_nativeTrustClassLoader(
    env: *mut RawJNIEnv,
    _this: jobject,
    loader: jobject,
) -> jboolean {
    if art::trust_class_loader(env, loader) { JNI_TRUE } else { JNI_FALSE }
}
