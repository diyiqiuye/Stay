package com.stay.hook

import android.content.ContentValues
import android.database.Cursor
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.ProtoEdit
import com.stay.dex.Descriptor
import com.stay.dex.DexKitLoader
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

object MomentsCommentsHook {

    private const val TAG = "MomentsComments"
    private const val SNS_COMMENT = "SnsComment"
    private const val SNS_INFO = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private const val SNS_OBJECT = "com.tencent.mm.protocal.protobuf.SnsObject"
    private const val MARKER = "[已拦截撤回]"
    private const val INTERCEPTED_FLAG = 256

    private const val WCDB = "com.tencent.wcdb.database.SQLiteDatabase"
    private const val WCDB_COMPAT = "com.tencent.wcdb.compat.SQLiteDatabase"

    private var dbQuery: Method? = null
    private var dbUpdate: Method? = null
    private var snsObjectClass: Class<*>? = null
    private var parseFrom: Method? = null
    private var toByteArray: Method? = null

    fun install(loader: ClassLoader) {
        if (!Prefs.momentsCommentsAnti()) {
            Log2.i("朋友圈评论防撤回已在设置中关闭")
            return
        }
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("朋友圈评论防撤回：DexKit 不可用")
            return
        }
        val bridge = runCatching { DexKitBridge.create(loader, true) }.getOrNull() ?: run {
            Log2.w("朋友圈评论防撤回：DexKitBridge 创建失败")
            return
        }
        snsObjectClass = runCatching { Class.forName(SNS_OBJECT, false, loader) }.getOrNull()
        parseFrom = snsObjectClass?.methods?.firstOrNull {
            it.name == "parseFrom" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == ByteArray::class.java
        }
        toByteArray = snsObjectClass?.methods?.firstOrNull {
            it.name == "toByteArray" && it.parameterTypes.isEmpty()
        }
        try {
            val deleteComment = findMethod(
                bridge, loader,
                "deleteComment", "com.tencent.mm.plugin.sns.storage.SnsCommentStorage",
            )
            val deleteBySnsId = findMethod(
                bridge, loader,
                "deleteBySnsId", "com.tencent.mm.plugin.sns.storage.SnsCommentStorage",
            )
            val setCommentDelFlag = findMethod(
                bridge, loader,
                "setCommentDelFlag", "com.tencent.mm.plugin.sns.storage.SnsComment",
            )
            val convertFrom = findMethod(
                bridge, loader,
                "convertFrom", "com.tencent.mm.plugin.sns.storage.SnsComment",
            )

            hookDeleteComment(deleteComment)
            hookDeleteBySnsId(deleteBySnsId)
            hookSetCommentDelFlag(setCommentDelFlag)
            hookConvertFrom(convertFrom)
            hookSetAttrBuf(loader)
            installSqlSafetyNet(loader)

            Log2.i(
                "朋友圈评论防撤回 hook：deleteComment=${deleteComment != null}, " +
                    "deleteBySnsId=${deleteBySnsId != null}, " +
                    "setDelFlag=${setCommentDelFlag != null}, convertFrom=${convertFrom != null}",
            )
        } finally {
            runCatching { bridge.close() }
        }
    }

    private fun findMethod(
        bridge: DexKitBridge,
        loader: ClassLoader,
        str1: String,
        str2: String,
    ): Method? = runCatching {
        bridge.findMethod {
            matcher { usingStrings(str1, str2) }
        }.firstOrNull()?.let {
            Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader)
        }
    }.onFailure { Log2.w("朋友圈评论防撤回：查找 $str1 失败：${it.message}") }.getOrNull()

    private fun hookDeleteComment(method: Method?) {
        if (method == null) {
            Log2.w("朋友圈评论防撤回：未找到 deleteComment")
            return
        }
        runCatching {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val snsId = (param.args.getOrNull(0) as? Number)?.toLong() ?: return
                    val commentSvrId = (param.args.getOrNull(1) as? Number)?.toLong() ?: return
                    Log2.i("朋友圈评论防撤回：拦截单条删除 snsId=$snsId commentSvrId=$commentSvrId")
                    runCatching {
                        markAndBlockDelete(
                            param.thisObject,
                            "snsID = ? AND commentSvrID = ?",
                            arrayOf(snsId.toString(), commentSvrId.toString()),
                        )
                    }.onFailure { Log2.w("朋友圈评论防撤回：标记失败 ${it.message}") }
                    param.result = true
                }
            })
        }.onFailure { Log2.w("朋友圈评论防撤回：hook deleteComment 失败：${it.message}") }
    }

    private fun hookDeleteBySnsId(method: Method?) {
        if (method == null) {
            Log2.w("朋友圈评论防撤回：未找到 deleteBySnsId")
            return
        }
        runCatching {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val snsId = (param.args.getOrNull(0) as? Number)?.toLong() ?: return
                    Log2.i("朋友圈评论防撤回：拦截整条朋友圈评论清理 snsId=$snsId")
                    runCatching {
                        markAndBlockDelete(param.thisObject, "snsID = ?", arrayOf(snsId.toString()))
                    }.onFailure { Log2.w("朋友圈评论防撤回：标记失败 ${it.message}") }
                    param.result = true
                }
            })
        }.onFailure { Log2.w("朋友圈评论防撤回：hook deleteBySnsId 失败：${it.message}") }
    }

    private fun hookSetCommentDelFlag(method: Method?) {
        if (method == null) {
            Log2.w("朋友圈评论防撤回：未找到 setCommentDelFlag")
            return
        }
        runCatching {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    Log2.i("朋友圈评论防撤回：拦截内存删除标记")
                    param.result = if (method.returnType == Boolean::class.javaPrimitiveType) false else null
                }
            })
        }.onFailure { Log2.w("朋友圈评论防撤回：hook setCommentDelFlag 失败：${it.message}") }
    }

    private fun hookConvertFrom(method: Method?) {
        if (method == null) {
            Log2.w("朋友圈评论防撤回：未找到 SnsComment.convertFrom")
            return
        }
        runCatching {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val obj = param.thisObject ?: return
                    val flagField = findField(obj.javaClass, "field_commentflag") ?: return
                    val flag = runCatching { flagField.get(obj) as? Int }.getOrNull() ?: return
                    if ((flag and 1) == 0) return
                    flagField.isAccessible = true
                    flagField.set(obj, (flag and 1.inv()) or INTERCEPTED_FLAG)
                    val bufField = findField(obj.javaClass, "field_curActionBuf")
                    if (bufField != null) {
                        bufField.isAccessible = true
                        val buf = runCatching { bufField.get(obj) as? ByteArray }.getOrNull()
                        injectMarker(buf)?.let { bufField.set(obj, it) }
                    }
                    Log2.i("朋友圈评论防撤回：恢复已软删除的历史评论")
                }
            })
        }.onFailure { Log2.w("朋友圈评论防撤回：hook convertFrom 失败：${it.message}") }
    }

    private fun hookSetAttrBuf(loader: ClassLoader) {
        val cls = runCatching { Class.forName(SNS_INFO, false, loader) }.getOrNull() ?: run {
            Log2.w("朋友圈评论防撤回：找不到 SnsInfo")
            return
        }
        val method = runCatching { cls.getDeclaredMethod("setAttrBuf", ByteArray::class.java) }.getOrNull()
            ?: run {
                Log2.w("朋友圈评论防撤回：找不到 SnsInfo.setAttrBuf")
                return
            }
        runCatching {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!Prefs.momentsCommentsAnti()) return
                    val newAttr = param.args.getOrNull(0) as? ByteArray ?: return
                    val oldAttr = runCatching { findField(param.thisObject!!.javaClass, "field_attrBuf")?.get(param.thisObject) as? ByteArray }
                        .getOrNull() ?: return
                    if (oldAttr.isEmpty() || newAttr.isEmpty()) return
                    val oldObj = parseSnsObject(oldAttr) ?: return
                    val newObj = parseSnsObject(newAttr) ?: return
                    if (!restoreRemovedComments(oldObj, newObj)) return
                    val bytes = toByteArray?.invoke(newObj) as? ByteArray ?: return
                    param.args[0] = bytes
                    Log2.i("朋友圈评论防撤回：已把被删除的评论补回 attrBuf")
                }
            })
        }.onFailure { Log2.w("朋友圈评论防撤回：hook setAttrBuf 失败：${it.message}") }
    }

    private fun parseSnsObject(attr: ByteArray): Any? = runCatching {
        val obj = snsObjectClass?.getDeclaredConstructor()?.newInstance() ?: return null
        parseFrom?.invoke(obj, attr)
        obj
    }.getOrNull()

    private fun restoreRemovedComments(oldObj: Any, newObj: Any): Boolean {
        @Suppress("UNCHECKED_CAST")
        val oldList = findField(oldObj.javaClass, "CommentUserList")?.get(oldObj) as? List<Any> ?: return false
        @Suppress("UNCHECKED_CAST")
        val newList = findField(newObj.javaClass, "CommentUserList")?.get(newObj) as? MutableList<Any> ?: return false
        if (oldList.isEmpty()) return false
        val existing = newList.map { commentKey(it) }.toMutableSet()
        var recovered = 0
        for (old in oldList) {
            val key = commentKey(old)
            if (key == 0L || key in existing) continue
            val textField = findField(old.javaClass, "f289716h")
            val text = runCatching { textField?.get(old) as? String }.getOrNull()
            if (textField != null && text != null && !text.contains(MARKER)) {
                textField.isAccessible = true
                runCatching { textField.set(old, "$MARKER $text") }
            }
            newList.add(old)
            existing.add(key)
            recovered++
        }
        if (recovered == 0) return false
        runCatching {
            findField(newObj.javaClass, "CommentUserListCount")?.let {
                it.isAccessible = true
                it.set(newObj, newList.size)
            }
            findField(newObj.javaClass, "CommentCount")?.let {
                it.isAccessible = true
                it.set(newObj, newList.size)
            }
        }
        return true
    }

    private fun commentKey(user: Any): Long {
        val normal = runCatching { findField(user.javaClass, "f289718m")?.get(user) as? Number }.getOrNull()
        if (normal != null && normal.toLong() != 0L) return normal.toLong()
        return runCatching { findField(user.javaClass, "f289723r")?.get(user) as? Number }.getOrNull()?.toLong() ?: 0L
    }

    private fun installSqlSafetyNet(loader: ClassLoader) {
        for (name in listOf(WCDB, WCDB_COMPAT)) {
            val clazz = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            for (m in clazz.declaredMethods) {
                if (m.name == "delete" && m.parameterTypes.size == 3 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[1] == String::class.java &&
                    m.parameterTypes[2] == Array<String>::class.java
                ) {
                    runCatching {
                        XposedBridge.hookMethod(m, object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                if (!Prefs.momentsCommentsAnti()) return
                                val table = param.args.getOrNull(0) as? String ?: return
                                if (table != SNS_COMMENT) return
                                val where = param.args.getOrNull(1) as? String
                                @Suppress("UNCHECKED_CAST")
                                val args = (param.args.getOrNull(2) as? Array<String>) ?: emptyArray()
                                Log2.i("朋友圈评论防撤回：拦截 SQL delete where=$where")
                                runCatching { markAndBlockDelete(param.thisObject, where ?: "1=1", args) }
                                param.result = 0
                            }
                        })
                    }.onFailure { Log2.d { "评论防撤回 hook SQLiteDatabase.delete 失败：${it.message}" } }
                }
                if (m.name == "updateWithOnConflict" && m.parameterTypes.size == 5 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[1] == ContentValues::class.java
                ) {
                    runCatching {
                        XposedBridge.hookMethod(m, object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                if (!Prefs.momentsCommentsAnti()) return
                                val table = param.args.getOrNull(0) as? String ?: return
                                if (table != SNS_COMMENT) return
                                val values = param.args.getOrNull(1) as? ContentValues ?: return
                                val flag = values.getAsInteger("commentflag") ?: return
                                if ((flag and 1) == 0) return
                                values.put("commentflag", (flag and 1.inv()) or INTERCEPTED_FLAG)
                                val buf = values.getAsByteArray("curActionBuf")
                                if (buf != null) values.put("curActionBuf", injectMarker(buf))
                                Log2.i("朋友圈评论防撤回：改写 SQLite 删除标记")
                            }
                        })
                    }.onFailure { Log2.d { "评论防撤回 hook updateWithOnConflict 失败：${it.message}" } }
                }
            }
        }
    }

    private fun markAndBlockDelete(receiver: Any?, whereClause: String, whereArgs: Array<String>) {
        val db = resolveDb(receiver) ?: run {
            Log2.w("朋友圈评论防撤回：拿不到 Sns SQLite 句柄")
            return
        }
        prepareDbMethods(db)
        val query = dbQuery ?: return
        val update = dbUpdate ?: return
        val cursor = query.invoke(
            db,
            "SELECT rowid, curActionBuf, commentflag FROM $SNS_COMMENT WHERE $whereClause",
            whereArgs,
        ) as? Cursor ?: return
        cursor.use { c ->
            while (c.moveToNext()) {
                val rowId = c.getLong(0)
                val buf = if (c.isNull(1)) null else c.getBlob(1)
                val flag = c.getInt(2)
                if ((flag and INTERCEPTED_FLAG) != 0) continue
                val values = ContentValues().apply {
                    put("commentflag", flag or INTERCEPTED_FLAG)
                    injectMarker(buf)?.let { put("curActionBuf", it) }
                }
                update.invoke(db, SNS_COMMENT, values, "rowid = ?", arrayOf(rowId.toString()))
                Log2.i("朋友圈评论防撤回：已标记 rowid=$rowId flag=${flag or INTERCEPTED_FLAG}")
            }
        }
    }

    private fun injectMarker(buf: ByteArray?): ByteArray? {
        if (buf == null || buf.isEmpty()) return buf
        return ProtoEdit.prependString(buf, 1, MARKER) ?: buf
    }

    private fun resolveDb(receiver: Any?): Any? {
        if (receiver == null) return null
        if (hasDbMethods(receiver)) return receiver
        var c: Class<*>? = receiver.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !Modifier.isFinal(f.modifiers)) continue
                val t = f.type
                if (t.isPrimitive || t == String::class.java) continue
                if (Collection::class.java.isAssignableFrom(t) || Map::class.java.isAssignableFrom(t)) continue
                if (t.name == "gg5.k0" || t.simpleName == "k0" || t.name.contains("SnsSqlite")) {
                    f.isAccessible = true
                    val value = runCatching { f.get(receiver) }.getOrNull()
                    if (value != null && hasDbMethods(value)) return value
                }
            }
            c = c.superclass
        }
        return null
    }

    private fun hasDbMethods(obj: Any): Boolean =
        obj.javaClass.methods.any {
            it.name == "rawQuery" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == Array<String>::class.java
        } || obj.javaClass.methods.any {
            it.name == "B" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == String::class.java &&
                it.parameterTypes[1] == Array<String>::class.java
        }

    private fun prepareDbMethods(db: Any) {
        if (dbQuery != null && dbUpdate != null) return
        val methods = db.javaClass.methods
        if (dbQuery == null) {
            dbQuery = methods.firstOrNull {
                it.name == "rawQuery" && it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == Array<String>::class.java &&
                    Cursor::class.java.isAssignableFrom(it.returnType)
            } ?: methods.firstOrNull {
                it.name == "B" && it.parameterTypes.size == 2 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == Array<String>::class.java &&
                    Cursor::class.java.isAssignableFrom(it.returnType)
            }
        }
        if (dbUpdate == null) {
            dbUpdate = methods.firstOrNull {
                it.name == "update" && it.parameterTypes.size == 4 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == ContentValues::class.java &&
                    it.parameterTypes[2] == String::class.java &&
                    it.parameterTypes[3] == Array<String>::class.java
            } ?: methods.firstOrNull {
                it.name == "p" && it.parameterTypes.size == 4 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.parameterTypes[1] == ContentValues::class.java &&
                    it.parameterTypes[2] == String::class.java &&
                    it.parameterTypes[3] == Array<String>::class.java
            }
        }
    }

    private fun findField(clazz: Class<*>, name: String): java.lang.reflect.Field? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            val field = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (field != null) return field
            c = c.superclass
        }
        return null
    }
}
