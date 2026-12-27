package com.stay.hook

import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import com.stay.core.Log2
import com.stay.core.Refl
import com.stay.dex.Symbols
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList

object Db {

    interface InsertListener {
        fun onInsert(table: String, values: ContentValues)
    }

    interface InsertFilter {
        fun allowInsert(table: String, values: ContentValues): Boolean
    }

    interface UpdateListener {
        fun onUpdate(
            table: String,
            values: ContentValues,
            whereClause: String?,
            whereArgs: Array<String>?,
            conflictAlgorithm: Int,
        )
    }

    private const val TAG = "Db"

    private const val WCDB = "com.tencent.wcdb.database.SQLiteDatabase"

    private const val SQL_MSG_BY_SVR_ID =
        "SELECT talker, msgSvrId, isSend, type, content, createTime FROM message WHERE msgSvrId = ? LIMIT 1"

    private class Channel(val receiver: Any, val method: Method)

    private val channels = Collections.synchronizedList(ArrayList<Channel>())

    @Volatile
    private var database: Any? = null

    @Volatile
    var queryRewriter: ((String) -> String?)? = null

    private val extraQueryRewriters = CopyOnWriteArrayList<(String) -> String?>()

    fun addQueryRewriter(rewriter: (String) -> String?) {
        if (!extraQueryRewriters.contains(rewriter)) extraQueryRewriters.add(rewriter)
    }

    fun removeQueryRewriter(rewriter: (String) -> String?) {
        extraQueryRewriters.remove(rewriter)
    }

    private val suppressQueryRewrite = ThreadLocal.withInitial { 0 }

    private val queryRewriteHooks = Collections.synchronizedSet(HashSet<String>())

    private val writeHooks = Collections.synchronizedSet(HashSet<String>())

    private val insertListeners = CopyOnWriteArrayList<InsertListener>()

    private val insertFilters = CopyOnWriteArrayList<InsertFilter>()

    private val updateListeners = CopyOnWriteArrayList<UpdateListener>()

    fun addInsertListener(listener: InsertListener) {
        if (!insertListeners.contains(listener)) insertListeners.add(listener)
    }

    fun removeInsertListener(listener: InsertListener) {
        insertListeners.remove(listener)
    }

    fun addInsertFilter(filter: InsertFilter) {
        if (!insertFilters.contains(filter)) insertFilters.add(filter)
    }

    fun removeInsertFilter(filter: InsertFilter) {
        insertFilters.remove(filter)
    }

    fun addUpdateListener(listener: UpdateListener) {
        if (!updateListeners.contains(listener)) updateListeners.add(listener)
    }

    fun removeUpdateListener(listener: UpdateListener) {
        updateListeners.remove(listener)
    }

    fun databaseReady(): Boolean = database != null

    @Volatile
    private var installed = false

    fun ready(): Boolean = channels.isNotEmpty()

    fun install() {
        if (installed) return
        installed = true

        Symbols.getStorage?.let { getStorage ->
            runCatching {
                Hooks.hookMethod(getStorage, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        (param.result as? Any)?.let { captureFromStorage(it) }
                    }
                })
            }.onFailure { Log2.w("hook getStorage 失败：${it.message}") }

            Thread {
                var waited = 0
                while ((!ready() || database == null) && waited < 90_000) {
                    runCatching { captureFromStorage(getStorage.invoke(null)) }
                    if (ready() && database != null) break
                    runCatching { Thread.sleep(3000) }
                    waited += 3000
                }
                if (ready() && database != null) {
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
                        m.parameterTypes[0] == String::class.java -> {
                        hookQueryRewrite(m)
                        count += hook(m) { param -> (param.thisObject as? Any)?.let { registerWrapper(it, m) } }
                    }
                }
            }
            c = c.superclass
            depth++
        }
        Log2.i("数据库 wrapper hook：$count 处")
    }

    private fun hook(m: Method, body: (HookParam) -> Unit): Int = runCatching {
        Hooks.hookMethod(m, object : HookCallback() {
            override fun afterHookedMethod(param: HookParam) {

                runCatching { body(param) }.onFailure { Log2.d { "数据库 hook 异常：${it.message}" } }
            }
        })
        1
    }.getOrElse {
        Log2.d { "hook ${m.name} 失败：${it.message}" }
        0
    }

    private fun captureFromStorage(storage: Any?) {
        if (storage == null || (ready() && database != null)) return
        val wrapperType = Symbols.sqliteWrapperClass
        val wrapper = Refl.firstFieldOfType(storage) { t ->
            (wrapperType != null && wrapperType.isAssignableFrom(t)) || t.name == WCDB
        } ?: return
        tryCaptureDatabase(wrapper)
        registerWrapper(wrapper, null)
    }

    private fun tryCaptureDatabase(wrapper: Any?) {
        if (wrapper == null || database != null) return
        var c: Class<*>? = wrapper.javaClass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            for (m in c.declaredMethods) {
                if (m.isSynthetic || m.parameterTypes.isNotEmpty()) continue
                if (m.returnType.name == WCDB || m.returnType.name.endsWith("SQLiteDatabase")) {
                    val db = runCatching {
                        m.isAccessible = true
                        m.invoke(wrapper)
                    }.getOrNull()
                    if (db != null) {
                        registerDb(db)
                        return
                    }
                }
            }
            c = c.superclass
            depth++
        }
    }

    private fun registerWrapper(wrapper: Any?, method: Method?) {
        if (wrapper == null) return
        if (database == null) tryCaptureDatabase(wrapper)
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
        database = dbInstance
        installDatabaseWriteHooks(dbInstance)
        var c: Class<*>? = dbInstance.javaClass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            for (m in c.declaredMethods) {
                if (m.isSynthetic || Modifier.isAbstract(m.modifiers)) continue
                if (looksLikeCursorReturn(m) && m.parameterTypes.isNotEmpty() &&
                    m.parameterTypes[0] == String::class.java
                ) {
                    hookQueryRewrite(m)
                }
            }
            c = c.superclass
            depth++
        }
        val m = dbInstance.javaClass.declaredMethods.firstOrNull {
            it.name == "rawQuery" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java &&
                (it.parameterTypes[1] == Array<String>::class.java ||
                    it.parameterTypes[1] == Array<Any>::class.java)
        }
        if (m != null) addChannel(dbInstance, m)
    }

    private fun hookQueryRewrite(m: Method) {
        val key = m.declaringClass.name + "#" + m.name + "#" +
            m.parameterTypes.joinToString(",") { it.name }
        if (!queryRewriteHooks.add(key)) return
        runCatching {
            Hooks.hookMethod(m, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    val depth = suppressQueryRewrite.get() ?: 0
                    if (depth > 0) return
                    val sql = param.args.getOrNull(0) as? String ?: return
                    var current = sql
                    val legacy = queryRewriter
                    if (legacy != null) {
                        val rewritten = runCatching { legacy(current) }.getOrNull()
                        if (rewritten != null) current = rewritten
                    }
                    if (extraQueryRewriters.isNotEmpty()) {
                        for (rewriter in extraQueryRewriters) {
                            val rewritten = runCatching { rewriter(current) }.getOrNull() ?: continue
                            current = rewritten
                        }
                    }
                    if (current != sql) param.args[0] = current
                }
            })
        }.onFailure { Log2.d { "hook query rewrite ʧ�ܣ�${it.message}" } }
    }

    private fun installDatabaseWriteHooks(db: Any) {
        val classes = LinkedHashSet<Class<*>>()
        fun addHierarchy(start: Class<*>?) {
            var c = start
            var depth = 0
            while (c != null && c != Any::class.java && depth < 12) {
                classes.add(c)
                c = c.superclass
                depth++
            }
        }
        addHierarchy(db.javaClass)
        val loader = db.javaClass.classLoader
        listOf("com.tencent.wcdb.compat.SQLiteDatabase", "com.tencent.wcdb.database.SQLiteDatabase")
            .forEach { name -> runCatching { Class.forName(name, false, loader) }.getOrNull()?.let(::addHierarchy) }

        classes.forEach { cls ->
            cls.declaredMethods.forEach { m ->
                if (m.isSynthetic || Modifier.isAbstract(m.modifiers)) return@forEach
                val params = m.parameterTypes
                when {
                    m.name == "insertWithOnConflict" && params.size == 4 &&
                        params[0] == String::class.java && params[2] == ContentValues::class.java -> {
                        val key = "${cls.name}#insertWithOnConflict#${params.joinToString { it.name }}"
                        if (writeHooks.add(key)) {
                            runCatching {
                                Hooks.hookMethod(m, object : HookCallback() {
                                    override fun beforeHookedMethod(param: HookParam) {
                                        if (insertFilters.isEmpty()) return
                                        val table = param.args.getOrNull(0) as? String ?: return
                                        val values = param.args.getOrNull(2) as? ContentValues ?: return
                                        for (filter in insertFilters) {
                                            val allowed = runCatching { filter.allowInsert(table, values) }
                                                .getOrDefault(true)
                                            if (!allowed) {
                                                param.result = -1L
                                                return
                                            }
                                        }
                                    }

                                    override fun afterHookedMethod(param: HookParam) {
                                        if (insertListeners.isEmpty()) return
                                        val table = param.args.getOrNull(0) as? String ?: return
                                        val values = param.args.getOrNull(2) as? ContentValues ?: return
                                        insertListeners.forEach { listener ->
                                            runCatching { listener.onInsert(table, values) }
                                                .onFailure { Log2.d { "insert listener �쳣��${it.message}" } }
                                        }
                                    }
                                })
                            }
                        }
                    }

                    m.name == "updateWithOnConflict" && params.size == 5 &&
                        params[0] == String::class.java && params[1] == ContentValues::class.java -> {
                        val key = "${cls.name}#updateWithOnConflict#${params.joinToString { it.name }}"
                        if (writeHooks.add(key)) {
                            runCatching {
                                Hooks.hookMethod(m, object : HookCallback() {
                                    override fun beforeHookedMethod(param: HookParam) {
                                        if (updateListeners.isEmpty()) return
                                        val table = param.args.getOrNull(0) as? String ?: return
                                        val values = param.args.getOrNull(1) as? ContentValues ?: return
                                        val whereClause = param.args.getOrNull(2) as? String
                                        @Suppress("UNCHECKED_CAST")
                                        val whereArgs = param.args.getOrNull(3) as? Array<String>
                                        val conflictAlgorithm = param.args.getOrNull(4) as? Int ?: 0
                                        updateListeners.forEach { listener ->
                                            runCatching {
                                                listener.onUpdate(table, values, whereClause, whereArgs, conflictAlgorithm)
                                            }.onFailure { Log2.d { "update listener �쳣��${it.message}" } }
                                        }
                                    }
                                })
                            }
                        }
                    }
                }
            }
        }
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
        val depth = suppressQueryRewrite.get() ?: 0
        suppressQueryRewrite.set(depth + 1)
        try {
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
        } finally {
            suppressQueryRewrite.set(depth)
        }
    }

    fun <T> withoutQueryRewrite(block: () -> T): T {
        val depth = suppressQueryRewrite.get() ?: 0
        suppressQueryRewrite.set(depth + 1)
        return try {
            block()
        } finally {
            suppressQueryRewrite.set(depth)
        }
    }

    fun execSQL(sql: String, args: Array<out Any?>? = null) {
        val db = database ?: error("database not ready")
        val callArgs = args?.map { it }?.toTypedArray()
        val method = findMethod(db.javaClass, "execSQL") { m ->
            val p = m.parameterTypes
            if (callArgs == null || callArgs.isEmpty()) {
                p.size == 1 && p[0] == String::class.java
            } else {
                p.size == 2 && p[0] == String::class.java && p[1].isArray
            }
        } ?: error("execSQL method not found on ${db.javaClass.name}")
        method.isAccessible = true
        if (callArgs == null || callArgs.isEmpty()) {
            method.invoke(db, sql)
        } else {
            method.invoke(db, sql, callArgs)
        }
    }

    fun <T> transaction(block: () -> T): T {
        val db = database ?: error("database not ready")
        val begin = findMethod(db.javaClass, "beginTransaction") { it.parameterTypes.isEmpty() }
            ?: error("beginTransaction not found")
        val successful = findMethod(db.javaClass, "setTransactionSuccessful") { it.parameterTypes.isEmpty() }
            ?: error("setTransactionSuccessful not found")
        val end = findMethod(db.javaClass, "endTransaction") { it.parameterTypes.isEmpty() }
            ?: error("endTransaction not found")
        listOf(begin, successful, end).forEach { runCatching { it.isAccessible = true } }
        begin.invoke(db)
        return try {
            val result = block()
            successful.invoke(db)
            result
        } finally {
            end.invoke(db)
        }
    }

    private fun findMethod(
        clazz: Class<*>,
        name: String,
        predicate: (Method) -> Boolean,
    ): Method? {
        var c: Class<*>? = clazz
        var depth = 0
        while (c != null && c != Any::class.java && depth < 16) {
            c.declaredMethods.firstOrNull { !it.isSynthetic && it.name == name && predicate(it) }?.let { return it }
            c = c.superclass
            depth++
        }
        return null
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
