package com.stay.hook

import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import java.lang.reflect.Field
import java.lang.reflect.Method

object SnsSqliteBridge {

    const val SNS_INFO = "SnsInfo"
    const val SNS_COMMENT = "SnsComment"
    const val MARKER = "[已拦截撤回]"
    const val INTERCEPTED_FLAG = 256

    private const val DB_TAG = "com.tencent.mm.plugin.sns.storage.SnsSqliteDB"
    private val FALLBACK_CLASSES = listOf("com.tencent.mm.plugin.sns.storage.q2")

    private val methodCache = HashMap<String, List<Method>>()
    private var cacheLoader: ClassLoader? = null

    fun findMethods(loader: ClassLoader, keyword: String): List<Method> =
        findMethodsByStrings(loader, DB_TAG, keyword)

    @Synchronized
    fun findMethodsByStrings(loader: ClassLoader, vararg strings: String): List<Method> {
        if (cacheLoader !== loader) {
            methodCache.clear()
            cacheLoader = loader
        }
        val key = strings.joinToString("\u0000")
        methodCache[key]?.let { return it }
        val bridge = DexKit.get(loader)
        val found = if (bridge == null) {
            emptyList()
        } else {
            runCatching {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.plugin.sns.storage")
                    matcher { usingStrings(*strings) }
                }
            }.getOrDefault(emptyList()).mapNotNull { data ->
                runCatching {
                    Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
                }.getOrNull()
            }.distinct()
        }
        methodCache[key] = found
        return found
    }

    fun fallbackDbMethods(loader: ClassLoader): List<Method> {
        for (name in FALLBACK_CLASSES) {
            val cls = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            return cls.declaredMethods.toList()
        }
        return emptyList()
    }

    fun findField(clazz: Class<*>, vararg names: String): Field? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            for (name in names) {
                val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
                if (f != null) return f
            }
            c = c.superclass
        }
        return null
    }

    fun rewriteSnsInfoQuery(sql: String?): String? {
        if (sql.isNullOrBlank() || !sql.contains(SNS_INFO, ignoreCase = true)) return null
        var next = sql.replace(
            Regex("""\(\s*sourceType\s*&\s*2\s*!=\s*0\s*\)""", RegexOption.IGNORE_CASE),
            "(1=1)",
        )
        if (next.contains("WHERE SnsInfo.userName=", ignoreCase = true) && next.contains("(snsId >=")) {
            next = next.replace("(snsId >=", "(1=1 or snsId >=")
        }
        return if (next != sql) next else null
    }

    fun isSnsInfoVisibilityClearSql(sql: String?): Boolean {
        val s = sql ?: return false
        if (!s.contains(SNS_INFO, ignoreCase = true)) return false
        if (Regex("""UPDATE\s+SnsInfo\s+SET\s+sourceType\s*=\s*sourceType\s*&\s*-3""", RegexOption.IGNORE_CASE)
                .containsMatchIn(s)
        ) return true
        return s.contains("sourceType = sourceType & -3", ignoreCase = true) ||
            s.contains("sourceType=sourceType&-3", ignoreCase = true)
    }

    fun isSnsCommentDeleteSql(sql: String?): Boolean {
        val s = sql ?: return false
        if (!s.contains(SNS_COMMENT, ignoreCase = true)) return false
        if (s.contains("delete from SnsComment", ignoreCase = true)) return true
        if (!s.contains("commentflag", ignoreCase = true)) return false
        return Regex("""commentflag\s*=\s*[12]\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)
    }

    fun shouldMarkCommentRows(sql: String?): Boolean {
        val s = sql ?: return false
        if (Regex("""commentflag\s*=\s*2\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) return false
        if (s.contains("delete from SnsComment", ignoreCase = true) &&
            !s.contains("commentSvrID", ignoreCase = true)
        ) return false
        return true
    }

    fun extractWhere(sql: String?): String {
        val s = sql ?: return "1=1"
        val match = Regex("""(?is)\bwhere\b\s+(.+)$""").find(s) ?: return "1=1"
        return match.groupValues[1].trim().ifEmpty { "1=1" }
    }

    fun findRawQueryMethod(clazz: Class<*>): Method? =
        clazz.methods.firstOrNull {
            it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == Array<String>::class.java &&
                android.database.Cursor::class.java.isAssignableFrom(it.returnType)
        }

    fun findUpdateMethod(clazz: Class<*>): Method? =
        clazz.methods.firstOrNull {
            val p = it.parameterTypes
            p.size == 4 &&
                p[0] == String::class.java &&
                p[1] == android.content.ContentValues::class.java &&
                p[2] == String::class.java &&
                p[3] == Array<String>::class.java &&
                (it.returnType == Int::class.javaPrimitiveType || it.returnType == Integer::class.java)
        }
}
