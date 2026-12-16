package com.stay.hook

import android.database.Cursor
import android.database.MatrixCursor
import com.stay.core.Log2
import com.stay.core.Refl
import com.stay.dex.Symbols
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections

object Db {

    private const val TAG = "Db"

    private const val WCDB = "com.tencent.wcdb.database.SQLiteDatabase"

    private const val SQL_MSG_BY_SVR_ID =
        "SELECT talker, msgSvrId, isSend, type, content, createTime FROM message WHERE msgSvrId = ? LIMIT 1"

    private class Channel(val receiver: Any, val method: Method)

    private val channels = Collections.synchronizedList(ArrayList<Channel>())

    @Volatile
    private var installed = false

    fun ready(): Boolean = channels.isNotEmpty()

    fun install() {
        if (installed) return
        installed = true

        Symbols.getStorage?.let { getStorage ->
            runCatching {
                XposedBridge.hookMethod(getStorage, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        (param.result as? Any)?.let { captureFromStorage(it) }
                    }
                })
            }.onFailure { Log2.w("hook getStorage 失败：${it.message}") }

            Thread {
                var waited = 0
                while (!ready() && waited < 90_000) {
                    runCatching { captureFromStorage(getStorage.invoke(null)) }
                    if (ready()) break
                    runCatching { Thread.sleep(3000) }
                    waited += 3000
                }
                if (ready()) {
                    Log2.i("数据库通道已建立")
                    if (!selfTest()) {
                        Thread {
                            var tries = 0
                            while (tries < 15) {
                                runCatching { Thread.sleep(2000) }
                                if (selfTest()) break
                                tries++
                            }
                        }.apply {
                            name = "ShanhaiDbSelfTest"
                            isDaemon = true
                            start()
                        }
                    }
                } else {
                    Log2.w("90 秒内未能拿到数据库，撤回判定将退化为「非自己发送」")
                }
            }.apply {
                name = "ShanhaiDbRetry"
                isDaemon = true
                start()
            }
        } ?: Log2.w("未解析到 getStorage，数据库通道不可用")

        installWrapperHooks()
    }

    private fun installWrapperHooks() {
        val wrapperClass = Symbols.sqliteWrapperClass ?: return
        var count = 0
        var c: Class<*>? = wrapperClass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 16) {
            for (m in c.declaredMethods) {
                if (m.isSynthetic || Modifier.isAbstract(m.modifiers)) continue
                when {
                    m.returnType.name == WCDB && m.parameterTypes.isEmpty() ->
                        count += hook(m) { param -> (param.result as? Any)?.let { registerDb(it) } }

                    looksLikeCursorReturn(m) && m.parameterTypes.isNotEmpty() &&
                        m.parameterTypes[0] == String::class.java ->
                        count += hook(m) { param -> (param.thisObject as? Any)?.let { registerWrapper(it, m) } }
                }
            }
            c = c.superclass
            depth++
        }
        Log2.i("数据库 wrapper hook：$count 处")
    }

    private fun hook(m: Method, body: (XC_MethodHook.MethodHookParam) -> Unit): Int = runCatching {
        XposedBridge.hookMethod(m, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {

                runCatching { body(param) }.onFailure { Log2.d { "数据库 hook 异常：${it.message}" } }
            }
        })
        1
    }.getOrElse {
        Log2.d { "hook ${m.name} 失败：${it.message}" }
        0
    }

    private fun captureFromStorage(storage: Any?) {
        if (storage == null || ready()) return
        val wrapperType = Symbols.sqliteWrapperClass
        val wrapper = Refl.firstFieldOfType(storage) { t ->
            (wrapperType != null && wrapperType.isAssignableFrom(t)) || t.name == WCDB
        } ?: return
        registerWrapper(wrapper, null)
    }

    private fun registerWrapper(wrapper: Any?, method: Method?) {
        if (wrapper == null) return
        if (method != null) {
            addChannel(wrapper, method)
            return
        }

        var registered = 0
        var c: Class<*>? = wrapper.javaClass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 16 && registered < 4) {
            for (m in c.declaredMethods) {
                if (m.isSynthetic || Modifier.isAbstract(m.modifiers)) continue
                if (Cursor::class.java.isAssignableFrom(m.returnType) &&
                    m.parameterTypes.isNotEmpty() && m.parameterTypes[0] == String::class.java
                ) {
                    addChannel(wrapper, m)
                    registered++
                    if (registered >= 4) break
                }
            }
            c = c.superclass
            depth++
        }
        if (registered == 0) Log2.w("wrapper ${wrapper.javaClass.name} 里没找到查询方法")
    }

    private fun registerDb(dbInstance: Any?) {
        if (dbInstance == null) return
        val m = dbInstance.javaClass.declaredMethods.firstOrNull {
            it.name == "rawQuery" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java && it.parameterTypes[1] == Array<String>::class.java
        }
        if (m != null) addChannel(dbInstance, m)
    }

    private fun addChannel(receiver: Any, method: Method) {
        runCatching { method.isAccessible = true }
        synchronized(channels) {
            if (channels.none { it.receiver === receiver && it.method == method }) {
                channels.add(Channel(receiver, method))
                Log2.i(
                    "数据库通道 +1：${method.declaringClass.simpleName}.${method.name}(" +
                        method.parameterTypes.joinToString { it.simpleName } + ")"
                )
            }
        }
    }

    private fun invokeQuery(m: Method, receiver: Any, sql: String, args: Array<String>): Cursor? {
        val ptypes = m.parameterTypes
        if (ptypes.isEmpty() || ptypes[0] != String::class.java) return null
        val call = arrayOfNulls<Any?>(ptypes.size)
        var sawSql = false
        for (i in ptypes.indices) {
            val t = ptypes[i]
            when {
                t == String::class.java && !sawSql -> {
                    call[i] = sql
                    sawSql = true
                }
                t == Array<String>::class.java -> call[i] = args
                t == Int::class.javaPrimitiveType -> call[i] = 0
                t == Long::class.javaPrimitiveType -> call[i] = 0L
                t == Boolean::class.javaPrimitiveType -> call[i] = false
                else -> return null
            }
        }
        if (!sawSql) return null
        return runCatching {
            when (val raw = m.invoke(receiver, *call)) {
                null -> null
                else -> asAndroidCursor(raw)
            }
        }.getOrNull()
    }

    private fun looksLikeCursorReturn(m: Method): Boolean =
        Cursor::class.java.isAssignableFrom(m.returnType) || m.returnType.name.endsWith("Cursor")

    private fun asAndroidCursor(raw: Any): Cursor? {
        if (raw is Cursor) return raw
        return runCatching {
            val cls = raw.javaClass
            val cols = cls.getMethod("getColumnNames").invoke(raw) as Array<String>
            val count = cls.getMethod("getCount").invoke(raw) as Int
            val mc = MatrixCursor(cols, count.coerceAtLeast(0))
            val moveToFirst = cls.getMethod("moveToFirst")
            val moveToNext = cls.getMethod("moveToNext")
            val getString = cls.getMethod("getString", Int::class.javaPrimitiveType)
            var ok = moveToFirst.invoke(raw) as Boolean
            while (ok) {
                val row = arrayOfNulls<String?>(cols.size)
                for (i in cols.indices) row[i] = runCatching { getString.invoke(raw, i) as? String }.getOrNull()
                mc.addRow(row)
                ok = moveToNext.invoke(raw) as Boolean
            }
            runCatching { cls.getMethod("close").invoke(raw) }
            mc
        }.getOrNull()
    }

    private fun selfTest(): Boolean {
        return runCatching {
            val cursor = rawQuery("SELECT count(*) FROM message LIMIT 1", emptyArray())
            val n = cursor?.use { if (it.moveToFirst()) it.getLong(0) else -1L } ?: -1L
            if (n >= 0) {
                Log2.i("数据库自检通过：message 表 $n 行")
                true
            } else {
                Log2.w("数据库自检失败：通道存在但查询拿不到结果")
                false
            }
        }.getOrElse {
            Log2.w("数据库自检异常：${it.message}")
            false
        }
    }

    fun rawQuery(sql: String, args: Array<String>): Cursor? {
        val snapshot = synchronized(channels) { channels.toList() }
        var fallback: Cursor? = null
        for (ch in snapshot) {
            val cursor = invokeQuery(ch.method, ch.receiver, sql, args)
            if (cursor != null) {
                val count = runCatching { cursor.count }.getOrDefault(0)
                if (count > 0) return cursor
                if (fallback == null) fallback = cursor else runCatching { cursor.close() }
            }
        }
        return fallback
    }

    fun findMessage(msgSvrId: String): RecalledRow? {
        val cursor = rawQuery(SQL_MSG_BY_SVR_ID, arrayOf(msgSvrId)) ?: return null
        return cursor.use { c ->
            if (!c.moveToFirst()) return@use null
            RecalledRow(
                talker = c.getString(c.getColumnIndex("talker")) ?: return@use null,
                serverId = c.getLong(c.getColumnIndex("msgSvrId")),
                isSelfSender = c.getInt(c.getColumnIndex("isSend")) != 0
            )
        }
    }

    data class RecalledRow(val talker: String, val serverId: Long, val isSelfSender: Boolean)

    fun queryStrings(sql: String, args: Array<String> = emptyArray()): List<String> {
        val cursor = rawQuery(sql, args) ?: return emptyList()
        return cursor.use { c ->
            val out = ArrayList<String>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                c.getString(0)?.let { out.add(it) }
            }
            out
        }
    }

    fun queryRows(sql: String, args: Array<String> = emptyArray()): List<Map<String, String>> {
        val cursor = rawQuery(sql, args) ?: return emptyList()
        return cursor.use { c ->
            val names = c.columnNames
            val out = ArrayList<Map<String, String>>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val row = LinkedHashMap<String, String>(names.size)
                for (i in names.indices) {
                    row[names[i]] = c.getString(i).orEmpty()
                }
                out.add(row)
            }
            out
        }
    }

    fun <T> withQuery(sql: String, args: Array<String> = emptyArray(), block: (Cursor) -> T): T? {
        val cursor = rawQuery(sql, args) ?: return null
        return cursor.use(block)
    }
}
