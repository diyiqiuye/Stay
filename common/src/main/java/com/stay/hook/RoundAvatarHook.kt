package com.stay.hook

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.reflect.AccessibleObject
import java.lang.reflect.Member

/**
 * Port of WeKit's RoundAvatars for WeChat 8.0.81 (3240).
 *
 * Radius argument positions verified against the decompiled host:
 * - com.tencent.mm.pluginsdk.ui.u.b(ImageView, String, float, boolean): index 2
 * - tv1.e.<init>(LifecycleScope, String, float, ...): index 2
 * - tv1.e.c(tv1.e, LifecycleScope, String, float, ...): index 3
 */
object RoundAvatarHook {

    private const val TAG = "RoundAvatar"

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        hookRadiusArg(Symbols.roundAvatarConversation, 2, "conversationAvatar")
        hookRadiusArg(Symbols.roundAvatarCtor, 2, "avatarCtor")
        hookRadiusArg(Symbols.roundAvatarUpdate, 3, "avatarUpdate")
        Log2.i(
            "[$TAG] installed conversation=${Symbols.roundAvatarConversation?.declaringClass?.name}" +
                ".${Symbols.roundAvatarConversation?.name}, " +
                "ctor=${Symbols.roundAvatarCtor?.declaringClass?.name}, " +
                "update=${Symbols.roundAvatarUpdate?.declaringClass?.name}.${Symbols.roundAvatarUpdate?.name}",
        )
    }

    private fun hookRadiusArg(member: Member?, index: Int, label: String) {
        if (member == null) {
            Log2.w("[$TAG] $label not resolved")
            return
        }
        runCatching {
            (member as? AccessibleObject)?.isAccessible = true
            Hooks.hookMethod(
                member,
                object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.roundAvatarEnabled()) return
                        if (index in param.args.indices) {
                            param.args[index] = Prefs.roundAvatarRadiusFactor()
                        }
                    }
                },
            )
        }.onFailure {
            Log2.w("[$TAG] hook $label failed: ${it.message}")
        }
    }

    fun roundBitmap(source: Bitmap, radiusFactor: Float): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return source
        val radius = minOf(width, height) * radiusFactor.coerceIn(0.1f, 0.5f)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, radius, radius, paint.apply { color = Color.WHITE })
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
