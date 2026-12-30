package com.stay.liquidglass.hook.adapters.wechat

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import com.stay.liquidglass.compat.XposedBridge
import com.stay.liquidglass.compat.XposedHelpers
import com.stay.liquidglass.hook.GlassInstaller
import java.util.ArrayDeque
import java.util.Collections
import java.util.WeakHashMap

internal object WeChatChatTransitionState {
    private const val WECHAT_PACKAGE = "com.tencent.mm"
    private const val WECHAT_CHATTING_CLASS_PREFIX = "com.tencent.mm.ui.chatting."
    private const val WECHAT_CHATTING_CONTAINER_CLASS = "com.tencent.mm.ui.tools.TestTimeForChatting"
    private val weChatChatPageProbe = WeakHashMap<Activity, WeChatChatPageProbe>()
    private val weChatChatExiting = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
    private data class WeChatChatPageProbe(
        var checkedAt: Long = 0L,
        var visible: Boolean = false,
        var viaFragment: Boolean = false,
    )

    private var weChatChatExitArmedUntil = 0L

    private var weChatChatEntryHoldUntil = 0L

    internal fun isChatVisible(activity: Activity): Boolean = isWeChatChatPageVisible(activity)

    private fun isWeChatChatPageVisible(activity: Activity): Boolean {
        if (activity.javaClass.name.startsWith(WECHAT_CHATTING_CLASS_PREFIX)) return true
        val now = SystemClock.uptimeMillis()
        val probe = weChatChatPageProbe.getOrPut(activity) { WeChatChatPageProbe() }
        if (weChatChatExiting.contains(activity)) {
            probe.visible = false
            probe.viaFragment = false
            probe.checkedAt = now
            return false
        }
        if (now < weChatChatExitArmedUntil) {
            probe.visible = false
            probe.checkedAt = now
            return false
        }
        if (now - probe.checkedAt < WECHAT_CHAT_PAGE_PROBE_INTERVAL_MS) {
            return probe.visible && now >= weChatChatEntryHoldUntil
        }
        probe.checkedAt = now

        var detected = false
        var viaFragment = false
        val currentFragment = runCatching {
            XposedHelpers.callMethod(activity, "getCurrentFragmet")
        }.getOrNull()
        if (currentFragment != null && classHierarchyContainsWeChatChat(currentFragment.javaClass)) {
            detected = true
            viaFragment = true
        } else if (currentFragment != null && probe.visible && probe.viaFragment) {
            weChatChatExitArmedUntil = now + WECHAT_CHAT_EXIT_ARM_MS
            probe.visible = false
            logWeChatChatTransition("exit armed (fragment=${currentFragment.javaClass.name})")
            return false
        }
        if (!detected) {
            val root = activity.window?.decorView
            if (root != null) {
                val stack = ArrayDeque<Pair<View, Int>>()
                stack.add(root to 0)
                var visited = 0
                while (stack.isNotEmpty() && visited++ < WECHAT_CHAT_PAGE_MAX_VIEW_COUNT) {
                    val (candidate, depth) = stack.removeLast()
                    if (candidate.visibility != View.VISIBLE || candidate.alpha <= 0.01f) continue
                    if (candidate.javaClass.name == WECHAT_CHATTING_CONTAINER_CLASS &&
                        candidate.isShown && candidate.width > 0 && candidate.height > 0
                    ) {
                        detected = true
                        break
                    }
                    if (candidate is ViewGroup && depth < WECHAT_CHAT_PAGE_MAX_DEPTH) {
                        for (index in 0 until candidate.childCount) {
                            stack.add(candidate.getChildAt(index) to depth + 1)
                        }
                    }
                }
            }
        }

        if (detected && !probe.visible) {
            weChatChatEntryHoldUntil = now + WECHAT_CHAT_ENTRY_HOLD_MS
            logWeChatChatTransition(
                "entry hold armed (${if (viaFragment) "fragment" else "view"})",
            )
        }
        probe.visible = detected
        probe.viaFragment = viaFragment
        return detected && now >= weChatChatEntryHoldUntil
    }

    private fun classHierarchyContainsWeChatChat(initial: Class<*>): Boolean {
        var current: Class<*>? = initial
        repeat(12) {
            val type = current ?: return false
            if (type.name.startsWith(WECHAT_CHATTING_CLASS_PREFIX) ||
                type.name.contains("ChattingUIFragment")
            ) {
                return true
            }
            current = type.superclass
        }
        return false
    }

    @Synchronized
    internal fun notifyWeChatChatExiting(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activity.packageName != WECHAT_PACKAGE) return
        GlassInstaller.ensureNavigationBarImmersion(activity)
    }

    @Synchronized
    internal fun notifyWeChatChatEntered(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activity.packageName != WECHAT_PACKAGE) return
        val wasExiting = weChatChatExiting.remove(activity)
        if (weChatChatExitArmedUntil != 0L) {
            weChatChatExitArmedUntil = 0L
            XposedBridge.log(
                "[OfflineGlass][WeChatChatExit] disarmed (chat re-entered, latched=$wasExiting)",
            )
        }
        weChatChatPageProbe[activity]?.let { probe ->
            probe.visible = false
            probe.viaFragment = false
            probe.checkedAt = 0L
        }
    }

    private fun isWeChatImeVisible(activity: Activity): Boolean = runCatching {
        (activity.window?.decorView?.rootWindowInsets
            ?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0) > 0
    }.getOrDefault(false)

    @Synchronized
    internal fun shouldSequenceWeChatChatBack(activity: Activity): Boolean {
        return false
    }

    private val weChatBackRedispatchHandler = Handler(Looper.getMainLooper())
    private val weChatBackPending = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
    private val weChatBackRedispatching = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())

    @Synchronized
    internal fun sequenceWeChatChatBack(activity: Activity, redispatchBack: () -> Unit) {
        if (!weChatBackPending.add(activity)) return
        val decor = activity.window.decorView
        val observer = decor.viewTreeObserver
        var completed = false
        var frameQueued = false
        var drawListener: ViewTreeObserver.OnPreDrawListener? = null
        lateinit var finish: Runnable
        finish = Runnable {
            if (completed) return@Runnable
            completed = true
            drawListener?.let { if (observer.isAlive) observer.removeOnPreDrawListener(it) }
            if (observer.isAlive) observer.unregisterFrameCommitCallback(finish)
            weChatBackRedispatchHandler.removeCallbacks(finish)
            decor.removeCallbacks(finish)
            weChatBackPending.remove(activity)
            if (activity.isFinishing || activity.isDestroyed) return@Runnable
            weChatChatExitArmedUntil = SystemClock.uptimeMillis() + WECHAT_CHAT_EXIT_ARM_MS
            weChatBackRedispatching.add(activity)
            try {
                redispatchBack()
            } finally {
                weChatBackRedispatching.remove(activity)
            }
        }
        drawListener = ViewTreeObserver.OnPreDrawListener {
            if (!frameQueued && !decor.isLayoutRequested) {
                frameQueued = true
                if (decor.isHardwareAccelerated) {
                    observer.registerFrameCommitCallback(finish)
                } else {
                    decor.postOnAnimation(finish)
                }
            }
            true
        }
        observer.addOnPreDrawListener(drawListener)
        notifyWeChatChatExiting(activity)
        weChatChatExitArmedUntil = SystemClock.uptimeMillis() + WECHAT_CHAT_EXIT_ARM_MS
        XposedBridge.log(
            "[OfflineGlass][WeChatChatExit] sequenced back cls=${activity.javaClass.simpleName}",
        )
        decor.requestApplyInsets()
        decor.requestLayout()
        decor.invalidate()
        weChatBackRedispatchHandler.postDelayed(finish, WECHAT_CHAT_BACK_SEQUENCE_DELAY_MS)
    }

    private var lastWeChatChatTransitionMessage: String? = null
    private var lastWeChatChatTransitionTime = 0L

    private val weChatHostPausedAt = WeakHashMap<Activity, Long>()

    @Synchronized
    internal fun markWeChatActivityPaused(activity: Activity) {
        if (activity.packageName != WECHAT_PACKAGE) return
        weChatHostPausedAt[activity] = SystemClock.uptimeMillis()
    }

    @Synchronized
    internal fun wasWeChatHostPausedRecently(activity: Activity): Boolean {
        val at = weChatHostPausedAt[activity] ?: return false
        return SystemClock.uptimeMillis() - at < WECHAT_HOST_PAUSE_GRACE_MS
    }

    private fun logWeChatChatTransition(message: String) {
        val now = SystemClock.uptimeMillis()
        if (message == lastWeChatChatTransitionMessage &&
            now - lastWeChatChatTransitionTime < 4000L
        ) return
        lastWeChatChatTransitionMessage = message
        lastWeChatChatTransitionTime = now
        XposedBridge.log("[OfflineGlass][WeChatChatExit] $message")
    }

    internal fun isExiting(activity: Activity): Boolean = weChatChatExiting.contains(activity)

    private const val WECHAT_CHAT_PAGE_PROBE_INTERVAL_MS = 48L
    private const val WECHAT_CHAT_PAGE_MAX_VIEW_COUNT = 2_048
    private const val WECHAT_CHAT_PAGE_MAX_DEPTH = 24
    private const val WECHAT_CHAT_EXIT_ARM_MS = 700L
    private const val WECHAT_CHAT_BACK_SEQUENCE_DELAY_MS = 300L
    private const val WECHAT_CHAT_ENTRY_HOLD_MS = 400L
    private const val WECHAT_HOST_PAUSE_GRACE_MS = 500L
}
