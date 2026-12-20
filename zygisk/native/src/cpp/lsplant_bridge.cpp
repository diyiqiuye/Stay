#include <android/log.h>
#include <jni.h>
#include <lsplant.hpp>

#include <atomic>
#include <cstddef>
#include <exception>
#include <string_view>
#include <thread>

using ArtSymbolResolver = void *(*)(const char *, std::size_t, bool);

using InlineHook = void *(*)(void *, void *);
using InlineUnhook = bool (*)(void *);

namespace {

void report_exception(JNIEnv *env, const char *operation, const char *message) noexcept {
    __android_log_print(ANDROID_LOG_ERROR, "StayHook", "LSPlant %s: %s", operation, message);
    if (!env->ExceptionCheck()) {
        if (jclass exception = env->FindClass("java/lang/IllegalStateException")) {
            env->ThrowNew(exception, message);
            env->DeleteLocalRef(exception);
        }
    }
}

template <typename Result, typename Function>
Result guarded(JNIEnv *env, const char *operation, Result failure, Function function) noexcept {
    try {
        return function();
    } catch (const std::exception &error) {
        report_exception(env, operation, error.what());
    } catch (...) {
        report_exception(env, operation, "unknown C++ exception");
    }
    return failure;
}

}

extern "C" bool stay_lsplant_init(JNIEnv *env, ArtSymbolResolver resolver,
                                    InlineHook hook, InlineUnhook unhook) noexcept {
    return guarded(env, "Init", false, [&] {
        JavaVM *vm = nullptr;
        if (!env || env->GetJavaVM(&vm) != JNI_OK || !vm) {
            __android_log_print(ANDROID_LOG_ERROR, "StayHook", "LSPlant Init: cannot get JavaVM");
            return false;
        }
        std::atomic<bool> result{false};
        std::thread worker([&]() {
            JNIEnv *thread_env = nullptr;
            if (vm->AttachCurrentThread(&thread_env, nullptr) != JNI_OK || !thread_env) {
                __android_log_print(ANDROID_LOG_ERROR, "StayHook", "LSPlant Init: attach failed");
                return;
            }
            lsplant::InitInfo info{
                .inline_hooker = hook,
                .inline_unhooker = unhook,
                .art_symbol_resolver = [resolver](std::string_view name) {
                    return resolver(name.data(), name.size(), false);
                },
                .art_symbol_prefix_resolver = [resolver](std::string_view name) {
                    return resolver(name.data(), name.size(), true);
                },
                .executable_memory_allocator = {},
                .executable_memory_recycler = {},
            };
            bool ok = lsplant::Init(thread_env, info);
            if (thread_env->ExceptionCheck()) {
                thread_env->ExceptionDescribe();
                thread_env->ExceptionClear();
            }
            result.store(ok);
            vm->DetachCurrentThread();
        });
        worker.join();
        return result.load();
    });
}

extern "C" jobject stay_lsplant_hook(JNIEnv *env, jobject target, jobject hooker,
                                      jobject callback) noexcept {
    return guarded(env, "Hook", static_cast<jobject>(nullptr), [&]() -> jobject {
        jobject backup = lsplant::Hook(env, target, hooker, callback);

        return backup ? env->NewLocalRef(backup) : nullptr;
    });
}

extern "C" bool stay_lsplant_is_hooked(JNIEnv *env, jobject target) noexcept {
    return guarded(env, "IsHooked", false, [&] { return lsplant::IsHooked(env, target); });
}

extern "C" bool stay_lsplant_deoptimize(JNIEnv *env, jobject target) noexcept {
    return guarded(env, "Deoptimize", false, [&] { return lsplant::Deoptimize(env, target); });
}

extern "C" bool stay_lsplant_make_dex_file_trusted(JNIEnv *env, jobject cookie) noexcept {
    return guarded(env, "MakeDexFileTrusted", false,
                   [&] { return lsplant::MakeDexFileTrusted(env, cookie); });
}
