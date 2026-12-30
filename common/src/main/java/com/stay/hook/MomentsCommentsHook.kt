package com.stay.hook

import android.content.ContentValues
import android.database.Cursor
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.ProtoEdit
import java.lang.reflect.Field
import java.lang.reflect.Method

object MomentsCommentsHook {

    private const val TAG = "MomentsComments"
    private const val SNS_COMMENT = SnsSqliteBridge.SNS_COMMENT
    private const val SNS_INFO = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private const val SNS_COMMENT_CLASS = "com.tencent.mm.plugin.sns.storage.SnsComment"
    private const val SNS_OBJECT = "com.tencent.mm.protocal.protobuf.SnsObject"
    private const val MARKER = SnsSqliteBridge.MARKER
    private const val INTERCEPTED_FLAG = SnsSqliteBridge.INTERCEPTED_FLAG
    private const val DELETE_MASK = 3
    private const val ACTION_CONTENT_FIELD = 8

    private var snsObjectClass: Class<*>? = null
    private var parseFrom: Method? = null
    private var toByteArray: Method? = null

    fun install(loader: ClassLoader) {
        snsObjectClass = runCatching { Class.forName(SNS_OBJECT, false, loader) }.getOrNull()
        parseFrom = snsObjectClass?.methods?.firstOrNull {
            it.name == "parseFrom" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == ByteArray::class.java
        }
        toByteArray = snsObjectClass?.methods?.firstOrNull {
            it.name == "toByteArray" && it.parameterTypes.isEmpty()
        }

        var count = 0
        count += hookSetAttrBuf(loader)
        count += hookConvertFrom(loader)
        count += hookSetCommentDelFlag(loader)
        count += hookDbUpdate(loader)
        count += hookDbExecSql(loader)
        count += hookDbDelete(loader)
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

    private fun hookSetAttrBuf(loader: ClassLoader): Int {
        val cls = runCatching { Class.forName(SNS_INFO, false, loader) }.getOrNull() ?: return 0
        val method = cls.declaredMethods.firstOrNull {
            it.name == "setAttrBuf" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == ByteArray::class.java
        } ?: return 0
        return runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val newAttr = param.args.getOrNull(0) as? ByteArray ?: return
                    val self = param.thisObject ?: return
                    val oldField = SnsSqliteBridge.findField(self.javaClass, "field_attrBuf", "attrBuf") ?: return
                    oldField.isAccessible = true
                    val oldAttr = oldField.get(self) as? ByteArray ?: return
                    if (oldAttr.isEmpty() || newAttr.isEmpty()) return
                    val merged = mergeAttrBuf(oldAttr, newAttr) ?: return
                    if (!merged.contentEquals(newAttr)) {
                        param.args[0] = merged
                    }
                }
            })
            1
        }.getOrDefault(0)
    }

    private fun hookConvertFrom(loader: ClassLoader): Int {
        val cls = runCatching { Class.forName(SNS_COMMENT_CLASS, false, loader) }.getOrNull() ?: return 0
        val method = cls.methods.firstOrNull {
            it.name == "convertFrom" && it.parameterTypes.size == 1 &&
                Cursor::class.java.isAssignableFrom(it.parameterTypes[0])
        } ?: return 0
        return runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val obj = param.thisObject ?: return
                    normalizeCommentEntity(obj)
                }
            })
            1
        }.getOrDefault(0)
    }

    private fun hookSetCommentDelFlag(loader: ClassLoader): Int {
        val methods = SnsSqliteBridge.findMethodsByStrings(
            loader,
            "setCommentDelFlag",
            SNS_COMMENT_CLASS,
        ).filter { it.parameterTypes.isEmpty() }.ifEmpty {
            val cls = runCatching { Class.forName(SNS_COMMENT_CLASS, false, loader) }.getOrNull()
            val q0 = cls?.declaredMethods?.firstOrNull { it.name == "q0" && it.parameterTypes.isEmpty() }
            listOfNotNull(q0)
        }
        var count = 0
        for (m in methods) {
            count += runCatching {
                Hooks.hookMethod(m, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.momentsCommentsAnti()) return
                        val obj = param.thisObject ?: return
                        normalizeCommentEntity(obj)
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookDbUpdate(loader: ClassLoader): Int {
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
                        if (table != SNS_COMMENT) return
                        if (!Prefs.momentsCommentsAnti()) return
                        val values = param.args.getOrNull(1) as? ContentValues ?: return
                        handleCommentUpdate(
                            param.thisObject,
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
                        if (!Prefs.momentsCommentsAnti()) return
                        val a0 = param.args.getOrNull(0) as? String
                        val a1 = param.args.getOrNull(1) as? String
                        val sql = when {
                            a1 != null && a1.contains(SNS_COMMENT, ignoreCase = true) -> a1
                            a0 != null && a0.contains(SNS_COMMENT, ignoreCase = true) -> a0
                            else -> return
                        }
                        if (!SnsSqliteBridge.isSnsCommentDeleteSql(sql)) return
                        if (SnsSqliteBridge.shouldMarkCommentRows(sql)) {
                            val where = SnsSqliteBridge.extractWhere(sql)
                            val args = toStringArray(param.args.getOrNull(2))
                            runCatching { markCommentsByWhere(param.thisObject, where, args) }
                                .onFailure { Log2.w("朋友圈评论防撤回：标记失败 ${it.message}") }
                        }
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

    private fun hookDbDelete(loader: ClassLoader): Int {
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
                        if (!Prefs.momentsCommentsAnti()) return
                        val table = param.args.getOrNull(0) as? String ?: return
                        if (table != SNS_COMMENT) return
                        val where = param.args.getOrNull(1) as? String
                        val args = toStringArray(param.args.getOrNull(2))
                        if (!where.isNullOrBlank() &&
                            (where.contains("commentSvrID", ignoreCase = true) ||
                                where.contains("rowid", ignoreCase = true))
                        ) {
                            runCatching { markCommentsByWhere(param.thisObject, where, args) }
                        }
                        param.result = 0
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun handleCommentUpdate(
        db: Any?,
        values: ContentValues,
        where: String?,
        whereArgs: Array<String>?,
    ) {
        val flag = values.getAsInteger("commentflag")
        val hasDeleteBits = flag != null && (flag and DELETE_MASK) != 0
        val intercepted = flag != null && (flag and INTERCEPTED_FLAG) != 0
        if (!hasDeleteBits && !intercepted) return
        if (hasDeleteBits) {
            values.put("commentflag", (flag!! and DELETE_MASK.inv()) or INTERCEPTED_FLAG)
        }
        var buf = values.getAsByteArray("curActionBuf")
        if (buf == null && !where.isNullOrBlank()) {
            buf = fetchCurActionBuf(db, where, whereArgs)
        }
        if (buf != null) {
            markActionBuf(buf)?.let { values.put("curActionBuf", it) }
        }
    }

    private fun markCommentsByWhere(db: Any?, where: String, whereArgs: Array<String>?) {
        if (db == null) return
        val rawQuery = SnsSqliteBridge.findRawQueryMethod(db.javaClass) ?: return
        val update = SnsSqliteBridge.findUpdateMethod(db.javaClass) ?: return
        val cursor = rawQuery.invoke(
            db,
            "SELECT rowid, curActionBuf, commentflag FROM $SNS_COMMENT WHERE $where",
            whereArgs ?: emptyArray<String>(),
        ) as? Cursor ?: return
        cursor.use { c ->
            while (c.moveToNext()) {
                val rowId = c.getLong(0)
                val buf = if (c.isNull(1)) null else c.getBlob(1)
                val flag = c.getInt(2)
                val values = ContentValues()
                values.put("commentflag", (flag and DELETE_MASK.inv()) or INTERCEPTED_FLAG)
                if (buf != null) {
                    markActionBuf(buf)?.let { values.put("curActionBuf", it) }
                }
                runCatching {
                    update.invoke(db, SNS_COMMENT, values, "rowid = ?", arrayOf(rowId.toString()))
                }.onFailure { Log2.w("朋友圈评论防撤回：更新 rowid=$rowId 失败 ${it.message}") }
            }
        }
    }

    private fun fetchCurActionBuf(db: Any?, where: String, whereArgs: Array<String>?): ByteArray? {
        if (db == null) return null
        return runCatching {
            val rawQuery = SnsSqliteBridge.findRawQueryMethod(db.javaClass) ?: return null
            val cursor = rawQuery.invoke(
                db,
                "SELECT curActionBuf FROM $SNS_COMMENT WHERE $where",
                whereArgs ?: emptyArray<String>(),
            ) as? Cursor ?: return null
            cursor.use {
                if (!it.moveToFirst() || it.isNull(0)) return null
                it.getBlob(0)
            }
        }.getOrNull()
    }

    private fun normalizeCommentEntity(obj: Any) {
        val flagField = SnsSqliteBridge.findField(obj.javaClass, "field_commentflag") ?: return
        flagField.isAccessible = true
        val flag = (flagField.get(obj) as? Number)?.toInt() ?: return
        if ((flag and DELETE_MASK) == 0 && (flag and INTERCEPTED_FLAG) == 0) return
        flagField.set(obj, (flag and DELETE_MASK.inv()) or INTERCEPTED_FLAG)
        val bufField = SnsSqliteBridge.findField(obj.javaClass, "field_curActionBuf") ?: return
        bufField.isAccessible = true
        val buf = bufField.get(obj) as? ByteArray ?: return
        markActionBuf(buf)?.let { bufField.set(obj, it) }
    }

    private fun markActionBuf(buf: ByteArray?): ByteArray? {
        if (buf == null || buf.isEmpty()) return null
        return ProtoEdit.prependString(buf, ACTION_CONTENT_FIELD, MARKER)
    }

    private fun mergeAttrBuf(oldBuf: ByteArray, newBuf: ByteArray): ByteArray? {
        val oldObj = parseSnsObject(oldBuf) ?: return null
        val newObj = parseSnsObject(newBuf) ?: return null
        val oldList = commentList(oldObj) ?: return null
        val newList = commentList(newObj) ?: return null
        if (oldList.isEmpty()) return null

        val newKeys = HashSet<String>()
        var changed = false
        for (item in newList) {
            val key = commentKey(item) ?: continue
            newKeys.add(key)
            val del = intField(item, "s", "f233756s", "DeleteFlag", "deleteFlag")
            if (del != null && del != 0) {
                clearDeleteFlag(item)
                markCommentContent(item)
                changed = true
            }
        }
        for (old in oldList) {
            val key = commentKey(old) ?: continue
            if (!newKeys.add(key)) continue
            markCommentContent(old)
            clearDeleteFlag(old)
            newList.add(old)
            changed = true
        }
        if (!changed) return null
        setIntField(newObj, newList.size, "CommentCount")
        setIntField(newObj, newList.size, "CommentUserListCount")
        return toByteArray?.invoke(newObj) as? ByteArray
    }

    private fun parseSnsObject(attr: ByteArray): Any? = runCatching {
        val cls = snsObjectClass ?: return null
        val obj = cls.getDeclaredConstructor().newInstance()
        val parsed = parseFrom?.invoke(obj, attr) ?: obj
        parsed
    }.getOrNull()

    @Suppress("UNCHECKED_CAST")
    private fun commentList(snsObject: Any): MutableList<Any>? {
        val field = SnsSqliteBridge.findField(snsObject.javaClass, "CommentUserList") ?: return null
        field.isAccessible = true
        return field.get(snsObject) as? MutableList<Any>
    }

    private fun commentKey(comment: Any): String? {
        val user = stringField(comment, "d", "f233744d", "Username", "username", "UserName") ?: return null
        val id = intField(comment, "m", "f233750m", "CommentId", "commentId", "i")?.takeIf { it != 0 }
            ?: longField(comment, "r", "f233753r", "ClientId", "clientId")
            ?: 0L
        return "$user#$id"
    }

    private fun markCommentContent(comment: Any) {
        val field = findStringField(comment.javaClass, "h", "f233748h", "Content", "content", "Desc") ?: return
        field.isAccessible = true
        val text = field.get(comment) as? String ?: ""
        if (text.startsWith(MARKER)) return
        field.set(comment, if (text.isEmpty()) MARKER else "$MARKER $text")
    }

    private fun clearDeleteFlag(comment: Any) {
        val field = SnsSqliteBridge.findField(comment.javaClass, "s", "f233756s", "DeleteFlag", "deleteFlag") ?: return
        if (field.type != Int::class.javaPrimitiveType && field.type != Integer::class.java) return
        field.isAccessible = true
        runCatching { field.setInt(comment, 0) }
    }

    private fun findStringField(clazz: Class<*>, vararg names: String): Field? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            for (name in names) {
                val f = runCatching { c!!.getDeclaredField(name) }.getOrNull() ?: continue
                if (f.type == String::class.java) return f
            }
            c = c.superclass
        }
        return null
    }

    private fun stringField(obj: Any, vararg names: String): String? {
        val f = findStringField(obj.javaClass, *names) ?: return null
        f.isAccessible = true
        return f.get(obj) as? String
    }

    private fun intField(obj: Any, vararg names: String): Int? {
        val f = SnsSqliteBridge.findField(obj.javaClass, *names) ?: return null
        if (f.type != Int::class.javaPrimitiveType && f.type != Integer::class.java) return null
        f.isAccessible = true
        return (f.get(obj) as? Number)?.toInt()
    }

    private fun longField(obj: Any, vararg names: String): Long? {
        val f = SnsSqliteBridge.findField(obj.javaClass, *names) ?: return null
        if (f.type != Long::class.javaPrimitiveType && f.type != java.lang.Long::class.java) return null
        f.isAccessible = true
        return (f.get(obj) as? Number)?.toLong()
    }

    private fun setIntField(obj: Any, value: Int, vararg names: String) {
        val f = SnsSqliteBridge.findField(obj.javaClass, *names) ?: return
        if (f.type != Int::class.javaPrimitiveType && f.type != Integer::class.java) return
        f.isAccessible = true
        runCatching { f.setInt(obj, value) }
    }

    private fun toStringArray(value: Any?): Array<String>? {
        val array = value as? Array<*> ?: return null
        return Array(array.size) { array[it]?.toString() ?: "" }
    }
}
