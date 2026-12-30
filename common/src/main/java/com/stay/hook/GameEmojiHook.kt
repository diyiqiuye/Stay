package com.stay.hook

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

 








object GameEmojiHook {

    private const val TAG = "GameEmoji"
    private const val MD5_MORRA = "9bd1281af3a31710a45b84d736363691"
    private const val MD5_DICE = "08f223fa83f1ca34e143d1e580252c7c"

    private val RPS_LABELS = arrayOf("剪刀", "石头", "布")
    private val DICE_LABELS = arrayOf("1 点", "2 点", "3 点", "4 点", "5 点", "6 点")

    private val mainHandler = Handler(Looper.getMainLooper())
    private val replaying = ThreadLocal<Boolean>()
    private val pendingChoice = AtomicInteger(-1)
    private val pendingBound = AtomicInteger(-1)

    fun install(loader: ClassLoader) {
        val bridge = DexKit.get(loader) ?: run {
            Log2.w("[$TAG] DexKit 不可用")
            return
        }
        try {
            val click = bridge.findMethod {
                matcher {
                    usingEqStrings("MicroMsg.EmojiPanelClickListener")
                    name = "a"
                    paramTypes("android.view.View", "android.content.Context", "int", null)
                }
            }.mapNotNull {
                runCatching { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }.getOrNull()
            }.firstOrNull()
            val random = bridge.findMethod {
                searchPackages("com.tencent.mm.sdk.platformtools")
                matcher {
                    returnType = "int"
                    paramTypes("int", "int")
                    addInvoke { name = "currentTimeMillis" }
                    addInvoke { name = "nextInt" }
                }
            }.mapNotNull {
                runCatching { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }.getOrNull()
            }.firstOrNull()
            if (click == null || random == null) {
                Log2.w("[$TAG] 锚点未命中 click=${click != null} random=${random != null}")
                return
            }
            click.isAccessible = true
            random.isAccessible = true

            Hooks.hookMethod(click, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.gameEmojiEnabled() || replaying.get() == true) return
                    runCatching { interceptClick(param, click) }
                        .onFailure { Log2.w("[$TAG] click failed: ${it.message}", it) }
                }
            })
            Hooks.hookMethod(random, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.gameEmojiEnabled()) return
                    val bound = param.args.getOrNull(0) as? Int ?: return
                    val choice = pendingChoice.get()
                    if (choice < 0 || pendingBound.get() != bound) return
                    val max = if (bound == 5) 5 else if (bound == 2) 2 else -1
                    if (max < 0 || choice > max) return
                    if (pendingChoice.compareAndSet(choice, -1)) {
                        param.result = choice
                    }
                }
            })
        } catch (t: Throwable) {
            Log2.e("[$TAG] 安装异常", t)
        }
    }

    private fun interceptClick(param: HookParam, method: Method) {
        val u0 = param.args.getOrNull(3) ?: return
        val typeField = findField(u0.javaClass, "a")
        val typeVal = (runCatching { typeField?.apply { isAccessible = true }?.get(u0) }.getOrNull() as? Int) ?: -1
        val emojiField = findField(u0.javaClass, "b")
        val emoji = runCatching { emojiField?.apply { isAccessible = true }?.get(u0) }.getOrNull()
        val md5 = runCatching { emoji?.javaClass?.getMethod("getMd5")?.invoke(emoji) as? String }.getOrNull()
        if (typeVal != 0) return
        if (md5 == null) return
        val isDice = md5.equals(MD5_DICE, ignoreCase = true)
        val isMorra = md5.equals(MD5_MORRA, ignoreCase = true)
        if (!isDice && !isMorra) return
        val activity = unwrapActivity((param.args.getOrNull(0) as? android.view.View)?.context)
            ?: currentActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val labels = if (isDice) DICE_LABELS else RPS_LABELS
        val symbols = if (isDice) arrayOf("\u2680", "\u2681", "\u2682", "\u2683", "\u2684", "\u2685")
        else arrayOf("✌", "✊", "✋")
        val items = labels.mapIndexed { i, label -> StaySheet.ChoiceItem(symbols[i], label) }
        val bound = if (isDice) 5 else 2
        val pending = PendingSend(method, param.thisObject, param.args.copyOf())
        param.result = null
        mainHandler.post {
            if (activity.isFinishing || activity.isDestroyed) {
                replay(pending, null, bound)
                return@post
            }
            runCatching {
                StaySheet.showChoiceGrid(
                    activity = activity,
                    title = if (isDice) "选择骰子点数" else "选择猜拳结果",
                    subtitle = "发送前自选一个结果",
                    items = items,
                ) { which -> replay(pending, which, bound) }
            }.onFailure {
                Log2.w("[$TAG] dialog failed: ${it.message}")
                replay(pending, null, bound)
            }
        }
    }

    private fun replay(pending: PendingSend, choice: Int?, bound: Int) {
        if (choice == null) {
            pendingChoice.set(-1)
            pendingBound.set(-1)
            return
        }
        pendingChoice.set(choice)
        pendingBound.set(bound)
        replaying.set(true)
        try {
            pending.method.invoke(pending.receiver, *pending.args)
        } catch (t: Throwable) {
            pendingChoice.set(-1)
            pendingBound.set(-1)
            Log2.w("[$TAG] replay failed: ${t.message}")
        } finally {
            replaying.remove()
        }
    }

    private fun unwrapActivity(context: android.content.Context?): Activity? {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    private fun findField(cls: Class<*>, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) return f
            c = c.superclass
        }
        return null
    }

    private fun currentActivity(): Activity? = runCatching {
        val atClass = Class.forName("android.app.ActivityThread")
        val at = atClass.getDeclaredMethod("currentActivityThread").invoke(null)
        val field = atClass.getDeclaredField("mActivities").apply { isAccessible = true }
        val records = field.get(at) as? Map<*, *> ?: return null
        for (record in records.values) {
            val activity = record?.javaClass?.getDeclaredField("activity")
                ?.apply { isAccessible = true }
                ?.get(record) as? Activity ?: continue
            if (!activity.isFinishing && !activity.isDestroyed) return activity
        }
        null
    }.getOrNull()

    private data class PendingSend(
        val method: Method,
        val receiver: Any?,
        val args: Array<Any?>,
    )
}
