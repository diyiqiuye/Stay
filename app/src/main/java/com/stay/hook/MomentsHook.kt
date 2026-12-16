package com.stay.hook

import android.content.ContentValues
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.ProtoEdit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method

object MomentsHook {

    private const val TAG = "MomentsHook"
    private const val TBL_SNS_INFO = "SnsInfo"
    private const val MARKER = "[已拦截撤回]"

    private val CONTENT_TYPES = setOf(
        1, 2, 3, 4, 5, 9, 10, 12, 13, 14, 15, 18, 19, 26, 28, 30, 34, 36, 41, 42, 47, 54
    )

    private val SNS_PROTO_CONTENT_FIELD = 5

    private const val WCDB = "com.tencent.wcdb.database.SQLiteDatabase"
    private const val WCDB_COMPAT = "com.tencent.wcdb.compat.SQLiteDatabase"

    private const val COLUMN_TYPE = "type"
    private const val COLUMN_SOURCE_TYPE = "sourceType"
    private const val COLUMN_CONTENT = "content"
    private const val COLUMN_SNS_ID = "snsId"

    fun install(loader: ClassLoader) {
        var count = 0
        for (name in listOf(WCDB, WCDB_COMPAT)) {
            val clazz = runCatching { Class.forName(name, false, loader) }.getOrNull()
            if (clazz == null) {
                Log2.w("未找到 $name，跳过")
                continue
            }
            for (m in clazz.declaredMethods) {
                if (m.name != "updateWithOnConflict") continue
                val p = m.parameterTypes
                if (p.size == 5 && p[0] == String::class.java && p[1] == ContentValues::class.java &&
                    p[2] == String::class.java && p[3] == Array<String>::class.java && p[4] == Int::class.javaPrimitiveType
                ) {
                    count += hookUpdate(m)
                }
            }
        }
        Log2.i("朋友圈防撤回 hook：$count 处")
    }

    private fun hookUpdate(m: Method): Int = runCatching {
        m.isAccessible = true
        XposedBridge.hookMethod(m, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                runCatching { intercept(param) }.onFailure {
                    Log2.e("朋友圈拦截异常（已忽略）", it)
                }
            }
        })
        1
    }.getOrElse {
        Log2.w("hook ${m.declaringClass.name}.updateWithOnConflict 失败：${it.message}")
        0
    }

    private fun intercept(param: XC_MethodHook.MethodHookParam) {
        if (!Prefs.enabled() || !Prefs.momentsEnabled()) return

        val table = param.args.getOrNull(0) as? String ?: return
        if (table != TBL_SNS_INFO) return

        val values = param.args.getOrNull(1) as? ContentValues ?: return

        FakeLikes.inject(table, values)
        val type = values.getAsInteger(COLUMN_TYPE) ?: return
        if (type !in CONTENT_TYPES) return

        val sourceType = values.getAsInteger(COLUMN_SOURCE_TYPE)
        if (sourceType == null || sourceType != 0) return

        val snsId = values.getAsLong(COLUMN_SNS_ID) ?: -1L

        values.remove(COLUMN_SOURCE_TYPE)

        val content = values.getAsByteArray(COLUMN_CONTENT)
        if (content != null) {
            ProtoEdit.prependString(content, SNS_PROTO_CONTENT_FIELD, MARKER)?.let {
                values.put(COLUMN_CONTENT, it)
            }
        }

        Log2.i("已拦截朋友圈删除：snsId=$snsId type=$type")
    }
}
