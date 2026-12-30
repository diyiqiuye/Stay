package com.stay.liquidglass.hook.adapters.wechat

import android.os.Build
import android.view.View
import android.view.WindowInsets
import kotlin.math.roundToInt

 







internal object WeChatChatDeviceTuning {

    val isPhn110: Boolean =
        Build.MODEL.equals("PHN110", ignoreCase = true) &&
            Build.DEVICE.equals("OP55F3L1", ignoreCase = true)

    @Volatile
    private var cachedNavHeight = 0

    @Volatile
    private var loggedFallback = false

    fun fixedNavigationBottom(view: View, insets: WindowInsets?): Int {
        if (!isPhn110) return 0
        if (insets != null && Build.VERSION.SDK_INT >= 30) {
            val nav = maxOf(
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom,
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom,
                insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom,
                insets.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures()).bottom,
            )
            if (nav > cachedNavHeight) cachedNavHeight = nav
        }
        if (cachedNavHeight > 0) return cachedNavHeight
        val fallback = (24f * view.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
        if (!loggedFallback) {
            loggedFallback = true
        }
        return fallback
    }
}
