package com.stay.liquidglass.hook.adapters.wechat

import android.app.Activity
import android.view.KeyEvent
import android.view.View
import com.stay.liquidglass.compat.XC_MethodHook
import com.stay.liquidglass.compat.XposedBridge
import com.stay.liquidglass.compat.XposedHelpers
import com.stay.liquidglass.compat.callbacks.XC_LoadPackage

internal object WeChatChatTransitionHooks {
    @Volatile private var weChatSwallowNextBackKeyUp = false
    private const val WECHAT_TARGET_PACKAGE = "com.tencent.mm"
    private const val WECHAT_CHATTING_CONTAINER_CLASS = "com.tencent.mm.ui.tools.TestTimeForChatting"
    fun install(lpparam: XC_LoadPackage.LoadPackageParam) {
        installWeChatNativeCloseHooks(lpparam)
        XposedBridge.hookAllMethods(Activity::class.java, "onPause", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val activity = param.thisObject as? Activity ?: return
                if (activity.packageName != WECHAT_TARGET_PACKAGE) return
                WeChatChatTransitionState.markWeChatActivityPaused(activity)
            }
        })
        XposedBridge.hookAllMethods(Activity::class.java, "onBackPressed", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val activity = param.thisObject as? Activity ?: return
                if (activity.packageName != WECHAT_TARGET_PACKAGE) return
                if (WeChatChatTransitionState.shouldSequenceWeChatChatBack(activity)) {
                    param.setResult(null)
                    WeChatChatTransitionState.sequenceWeChatChatBack(activity) {
                        activity.onBackPressed()
                    }
                    return
                }
                WeChatChatTransitionState.notifyWeChatChatExiting(activity)
            }
        })
        XposedBridge.hookAllMethods(Activity::class.java, "dispatchKeyEvent", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val event = param.args.firstOrNull() as? KeyEvent ?: return
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return
                val activity = param.thisObject as? Activity ?: return
                if (activity.packageName != WECHAT_TARGET_PACKAGE) return
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount != 0) return
                    weChatSwallowNextBackKeyUp = false
                    if (!WeChatChatTransitionState.shouldSequenceWeChatChatBack(activity)) return
                    param.setResult(true)
                    weChatSwallowNextBackKeyUp = true
                    WeChatChatTransitionState.sequenceWeChatChatBack(activity) {
                        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
                    }
                } else if (event.action == KeyEvent.ACTION_UP && weChatSwallowNextBackKeyUp) {
                    weChatSwallowNextBackKeyUp = false
                    param.setResult(true)
                }
            }
        })
        XposedBridge.hookAllMethods(Activity::class.java, "onResume", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val activity = param.thisObject as? Activity ?: return
                if (activity.packageName != WECHAT_TARGET_PACKAGE) return
                maybeHookWeChatFragmentLifecycle(activity)
            }
        })
        val chattingContainer = runCatching {
            Class.forName(WECHAT_CHATTING_CONTAINER_CLASS, false, lpparam.classLoader)
        }.getOrNull()
        if (chattingContainer != null) XposedBridge.hookAllMethods(chattingContainer, "setVisibility", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val visibility = param.args.firstOrNull() as? Int ?: return
                if (visibility != View.GONE && visibility != View.INVISIBLE) return
                val view = param.thisObject as? View ?: return
                var context = view.context
                while (context is android.content.ContextWrapper && context !is Activity) {
                    context = context.baseContext
                }
                val activity = context as? Activity ?: return
                if (activity.packageName != WECHAT_TARGET_PACKAGE) return
                logWeChatFragmentEvent("container setVisibility GONE")
                WeChatChatTransitionState.notifyWeChatChatExiting(activity)
            }
        })
    }

    @Volatile
    private var weChatFragmentLifecycleHooked = false

    private fun installWeChatNativeCloseHooks(lpparam: XC_LoadPackage.LoadPackageParam) {
        val entries = listOf(
            "com.tencent.mm.ui.LauncherUI" to "closeChatting",
            "com.tencent.mm.ui.conversation.BaseConversationUI" to "closeChatting",
        )
        for ((className, methodName) in entries) {
            val type = runCatching { XposedHelpers.findClass(className, lpparam.classLoader) }
                .getOrNull() ?: continue
            val method = type.declaredMethods.firstOrNull {
                it.name == methodName && it.parameterTypes.contentEquals(arrayOf(Boolean::class.javaPrimitiveType)) &&
                    (it.returnType == Void.TYPE || it.returnType == Boolean::class.javaPrimitiveType)
            } ?: continue
            XposedBridge.hookAllMethods(type, methodName, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.args.size != 1 || param.args[0] !is Boolean) return
                    val owner = param.thisObject ?: return
                    val activity = owner as? Activity ?: return
                    if (!WeChatChatTransitionState.shouldSequenceWeChatChatBack(activity)) return
                    val args = param.args.clone()
                    param.setResult(if (method.returnType == Void.TYPE) null else true)
                    WeChatChatTransitionState.sequenceWeChatChatBack(activity) {
                        method.isAccessible = true
                        method.invoke(owner, *args)
                    }
                }
            })
        }
    }

    private fun maybeHookWeChatFragmentLifecycle(activity: Activity) {
        if (weChatFragmentLifecycleHooked) return
        val fragmentClass = runCatching {
            XposedHelpers.findClass("androidx.fragment.app.Fragment", activity.classLoader)
        }.getOrNull() ?: return
        weChatFragmentLifecycleHooked = true
        val hookedCounts = mutableListOf<String>()
        for (methodName in listOf("performPause", "performResume")) {
            val isPause = methodName == "performPause"
            val hooks = XposedBridge.hookAllMethods(
                fragmentClass,
                methodName,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val fragment = param.thisObject ?: return
                        if (!fragment.javaClass.name.contains("ChattingUIFragment")) return
                        val host = runCatching {
                            XposedHelpers.callMethod(fragment, "getActivity") as? Activity
                        }.getOrNull() ?: return
                        if (isPause) {
                            if (WeChatChatTransitionState.wasWeChatHostPausedRecently(host)) {
                                logWeChatFragmentEvent("performPause skipped (host paused)")
                                return
                            }
                            logWeChatFragmentEvent("performPause exit signal")
                            WeChatChatTransitionState.notifyWeChatChatExiting(host)
                        } else {
                            WeChatChatTransitionState.notifyWeChatChatEntered(host)
                        }
                    }
                },
            )
            if (hooks.isNotEmpty()) hookedCounts.add("$methodName=${hooks.size}")
        }
        XposedBridge.log(
            "[OfflineGlass][WeChatChatExit] fragment hooks installed: $hookedCounts",
        )
    }

    private var lastWeChatFragmentEventMessage: String? = null
    private var lastWeChatFragmentEventTime = 0L

    private fun logWeChatFragmentEvent(message: String) {
        val now = android.os.SystemClock.uptimeMillis()
        if (message == lastWeChatFragmentEventMessage &&
            now - lastWeChatFragmentEventTime < 4000L
        ) return
        lastWeChatFragmentEventMessage = message
        lastWeChatFragmentEventTime = now
        XposedBridge.log("[OfflineGlass][WeChatChatExit] event $message")
    }

}
