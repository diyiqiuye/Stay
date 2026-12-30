package com.stay.hook

import android.content.ContentValues
import android.database.Cursor
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Prefs
import java.lang.reflect.Method

object MomentsHook {

    private const val TAG = "MomentsHook"
    private const val TBL_SNS_INFO = SnsSqliteBridge.SNS_INFO
    private const val VISIBLE_BIT = 2

    private const val WCDB = "com.tencent.wcdb.database.SQLiteDatabase"
    private const val WCDB_COMPAT = "com.tencent.wcdb.compat.SQLiteDatabase"

    fun install(loader: ClassLoader) {
        var count = 0
        count += hookDbUpdates(loader)
        count += hookDbQueries(loader)
        count += hookDbExecSql(loader)
        count += hookDbDeletes(loader)
        count += hookWcdbFallback(loader)
    }

    private fun resolveDbMethods(
        loader: ClassLoader,
        keyword: String,
        predicate: (Method) -> Boolean,
    ): List<Method> {
        val found = SnsSqliteBridge.findMethods(loader, keyword).filter(predicate)
        if (found.isNotEmpty()) return found
        return SnsSqliteBridge.fallbackDbMethods(loader).filter(predicate)
    }

    private fun hookDbUpdates(loader: ClassLoader): Int {
        val methods = resolveDbMethods(loader, "update") { m ->
            val p = m.parameterTypes
            p.size == 4 &&
                p[0] == String::class.java &&
                p[1] == ContentValues::class.java &&
                p[2] == String::class.java &&
                p[3] == Array<String>::class.java &&
                (m.returnType == Int::class.javaPrimitiveType || m.returnType == Integer::class.java)
        }
        var count = 0
        for (m in methods) {
            count += runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        val table = param.args.getOrNull(0) as? String ?: return
                        if (table != TBL_SNS_INFO) return
                        val values = param.args.getOrNull(1) as? ContentValues ?: return
                        handleUpdate(
                            param.thisObject,
                            table,
                            values,
                            param.args.getOrNull(2) as? String,
                            toStringArray(param.args.getOrNull(3)),
                        )
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookDbQueries(loader: ClassLoader): Int {
        val methods = resolveDbMethods(loader, "rawQuery") { m ->
            val p = m.parameterTypes
            p.size >= 2 &&
                p[0] == String::class.java &&
                p[1] == Array<String>::class.java &&
                Cursor::class.java.isAssignableFrom(m.returnType)
        }
        var count = 0
        for (m in methods) {
            count += runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.momentsEnabled()) return
                        val idx = param.args.indexOfFirst { it is String }
                        if (idx < 0) return
                        val sql = param.args[idx] as? String ?: return
                        val next = SnsSqliteBridge.rewriteSnsInfoQuery(sql) ?: return
                        param.args[idx] = next
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookDbExecSql(loader: ClassLoader): Int {
        val methods = resolveDbMethods(loader, "execSQL") { m ->
            val p = m.parameterTypes
            p.size >= 2 &&
                p[0] == String::class.java &&
                p[1] == String::class.java
        }
        var count = 0
        for (m in methods) {
            count += runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.momentsEnabled()) return
                        val table = param.args.getOrNull(0) as? String
                        val sql = param.args.getOrNull(1) as? String
                        if (!SnsSqliteBridge.isSnsInfoVisibilityClearSql(sql)) return
                        param.result = if (m.returnType == Boolean::class.javaPrimitiveType ||
                            m.returnType == java.lang.Boolean::class.java
                        ) true else null
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookDbDeletes(loader: ClassLoader): Int {
        val methods = resolveDbMethods(loader, "delete") { m ->
            val p = m.parameterTypes
            p.size == 3 &&
                p[0] == String::class.java &&
                p[1] == String::class.java &&
                p[2] == Array<String>::class.java &&
                m.returnType == Int::class.javaPrimitiveType
        }
        var count = 0
        for (m in methods) {
            count += runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.momentsEnabled()) return
                        val table = param.args.getOrNull(0) as? String ?: return
                        if (table != TBL_SNS_INFO) return
                        param.result = 0
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookWcdbFallback(loader: ClassLoader): Int {
        var count = 0
        for (name in listOf(WCDB, WCDB_COMPAT)) {
            val clazz = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            for (m in clazz.declaredMethods) {
                if (m.name != "updateWithOnConflict") continue
                val p = m.parameterTypes
                if (p.size != 5 || p[0] != String::class.java || p[1] != ContentValues::class.java ||
                    p[2] != String::class.java || p[3] != Array<String>::class.java ||
                    p[4] != Int::class.javaPrimitiveType
                ) continue
                count += runCatching {
                    Hooks.hookMethod(m, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            val table = param.args.getOrNull(0) as? String ?: return
                            if (table != TBL_SNS_INFO) return
                            val values = param.args.getOrNull(1) as? ContentValues ?: return
                            handleUpdate(
                                null,
                                table,
                                values,
                                param.args.getOrNull(2) as? String,
                                toStringArray(param.args.getOrNull(3)),
                            )
                        }
                    })
                    1
                }.getOrDefault(0)
            }
        }
        return count
    }

    private fun handleUpdate(
        db: Any?,
        table: String,
        values: ContentValues,
        where: String?,
        whereArgs: Array<String>?,
    ) {
        if (table != TBL_SNS_INFO) return
        FakeLikes.inject(table, values)
        if (!Prefs.momentsEnabled()) return
        val sourceType = values.getAsInteger("sourceType") ?: return
        if ((sourceType and VISIBLE_BIT) != 0) return
        val oldSourceType = queryOldSourceType(db, where, whereArgs)
        if (oldSourceType != null) {
            if ((oldSourceType and VISIBLE_BIT) == 0) return
        } else if (sourceType != 0) {
            return
        }
        values.put("sourceType", sourceType or VISIBLE_BIT)
        val snsId = extractSnsId(values, where, whereArgs)
        if (snsId != 0L) MomentsInterceptStore.mark(snsId)
    }

    private fun extractSnsId(
        values: ContentValues,
        where: String?,
        whereArgs: Array<String>?,
    ): Long {
        val fromValues = runCatching { values.getAsLong("snsId") }.getOrNull()
        if (fromValues != null && fromValues != 0L) return fromValues
        if (where.isNullOrBlank() || whereArgs == null) return 0L
        val pattern = Regex("""(?i)(?:^|[^a-zA-Z0-9_])snsId\s*(?:=|IN\s*\()\s*\?""")
        if (!pattern.containsMatchIn(where)) return 0L
        for (arg in whereArgs) {
            val parsed = arg?.trim()?.toLongOrNull() ?: continue
            if (parsed != 0L) return parsed
        }
        return 0L
    }

    private fun queryOldSourceType(db: Any?, where: String?, whereArgs: Array<String>?): Int? {
        if (db == null || where.isNullOrBlank()) return null
        return runCatching {
            val method = SnsSqliteBridge.findRawQueryMethod(db.javaClass) ?: return null
            val cursor = method.invoke(
                db,
                "select sourceType from $TBL_SNS_INFO where $where",
                whereArgs ?: emptyArray<String>(),
            ) as? Cursor ?: return null
            cursor.use {
                if (!it.moveToFirst() || it.isNull(0)) return null
                it.getInt(0)
            }
        }.getOrNull()
    }

    private fun toStringArray(value: Any?): Array<String>? {
        val array = value as? Array<*> ?: return null
        return Array(array.size) { array[it]?.toString() ?: "" }
    }
}
