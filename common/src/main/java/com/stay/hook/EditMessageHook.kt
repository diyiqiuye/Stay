package com.stay.hook

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object EditMessageHook {

    private const val TAG = "EditMessage"
    private const val POPUP_CLASS = "yz5.t0"
    private const val EDIT_ID = 0x53544D45
    private const val MENU_TITLE = "修改"
    private const val KEY_RECORDS = "stay_edit_message_records"
    private const val MAX_RECORDS = 300

    private data class EditRecord(
        val msgId: Long,
        val original: String,
        val edited: String,
        val rawContent: String,
    )

    private data class ActiveMessage(
        val msgId: Long,
        val message: WeakReference<Any>,
        val view: WeakReference<View>,
        val rawContent: String,
        val body: String,
        val at: Long,
    )

    private val records = ConcurrentHashMap<Long, EditRecord>()
    private val recordsLoaded = AtomicBoolean(false)

    @Volatile
    private var installed = false

    @Volatile
    private var active: ActiveMessage? = null

    @Volatile
    private var dialogOpen = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        loadRecords()
        val popupHooks = hookPopupMenu(loader)
        val clickHooks = hookMenuClick(loader)
    }

    private fun loadRecords() {
        if (!recordsLoaded.compareAndSet(false, true)) return
        runCatching {
            val raw = Core.prefs()?.getString(KEY_RECORDS, null) ?: return
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val msgId = obj.optLong("id", 0L)
                val original = obj.optString("original", "")
                val edited = obj.optString("edited", "")
                if (msgId <= 0L || original.isBlank() || edited.isBlank()) continue
                val rawContent = obj.optString("raw", "").ifBlank { original }
                records[msgId] = EditRecord(msgId, original, edited, rawContent)
            }
        }.onFailure { Log2.w("长按修改消息：读取记录失败 ${it.message}") }
    }

    private fun persistRecords() {
        runCatching {
            val array = JSONArray()
            records.values.sortedBy { it.msgId }.takeLast(MAX_RECORDS).forEach { record ->
                array.put(JSONObject().apply {
                    put("id", record.msgId)
                    put("original", record.original)
                    put("edited", record.edited)
                    put("raw", record.rawContent)
                })
            }
            Core.prefs()?.edit()?.putString(KEY_RECORDS, array.toString())?.apply()
        }.onFailure { Log2.w("长按修改消息：保存记录失败 ${it.message}") }
    }

    private fun hookPopupMenu(loader: ClassLoader): Int {
        val cls = runCatching { Class.forName(POPUP_CLASS, false, loader) }.getOrNull() ?: return 0
        var count = 0
        val create = cls.declaredMethods.firstOrNull { m ->
            val p = m.parameterTypes
            m.name == "f" &&
                p.size == 5 &&
                p[0] == View::class.java &&
                p[3] == Int::class.javaPrimitiveType &&
                p[4] == Int::class.javaPrimitiveType
        }
        if (create != null) {
            count += runCatching {
                create.isAccessible = true
                Hooks.hookMethod(create, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.editMessage()) return
                        val view = param.args.getOrNull(0) as? View ?: return
                        captureActive(view)
                    }
                })
                1
            }.getOrDefault(0)
        }
        val show = cls.declaredMethods.firstOrNull { m ->
            val p = m.parameterTypes
            m.name == "n" &&
                p.size == 2 &&
                p[0] == Int::class.javaPrimitiveType &&
                p[1] == Int::class.javaPrimitiveType
        }
        if (show != null) {
            count += runCatching {
                show.isAccessible = true
                Hooks.hookMethod(show, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.editMessage()) return
                        val ref = active ?: return
                        if (!isActive(ref)) return
                        runCatching { addMenuItem(param.thisObject, ref.view.get()) }
                            .onFailure { Log2.w("长按修改消息：添加菜单失败 ${it.message}") }
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookMenuClick(loader: ClassLoader): Int {
        val bridge = DexKit.get(loader) ?: return 0
        val results = runCatching {
            bridge.findMethod {
                searchPackages("com.tencent.mm.ui.chatting", "com.tencent.mm.ui.chatting.viewitems")
                matcher {
                    name("onMMMenuItemSelected")
                    paramTypes(MenuItem::class.java, Int::class.javaPrimitiveType)
                    returnType(Void.TYPE)
                }
            }
        }.getOrDefault(emptyList())
        var count = 0
        for (data in results) {
            val method = runCatching {
                Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
            }.getOrNull() ?: continue
            val p = method.parameterTypes
            if (p.size != 2 || p[0] != MenuItem::class.java || p[1] != Int::class.javaPrimitiveType) continue
            count += runCatching {
                method.isAccessible = true
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.editMessage()) return
                        val item = param.args.getOrNull(0) as? MenuItem ?: return
                        if (item.itemId != EDIT_ID) return
                        val ref = active ?: return
                        if (!isActive(ref)) return
                        param.result = null
                        showActiveDialog()
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun captureActive(view: View) {
        val message = findMessageObject(view)
        if (message == null) {
            active = null
            return
        }
        val info = MessageInfo(message)
        val msgId = info.localId
        val raw = info.content
        if (msgId <= 0L || info.typeCode != 1 || raw.isBlank() || raw.length > 4000) {
            active = null
            return
        }
        if (raw.trimStart().startsWith("<")) {
            active = null
            return
        }
        val body = stripSenderPrefix(raw)
        if (body.isBlank()) {
            active = null
            return
        }
        active = ActiveMessage(
            msgId = msgId,
            message = WeakReference(message),
            view = WeakReference(view),
            rawContent = raw,
            body = body,
            at = System.currentTimeMillis(),
        )
    }

    private fun findMessageObject(view: View): Any? {
        val seen = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val roots = ArrayList<Any>(2)
        view.tag?.let { roots.add(it) }
        roots.add(view)
        for (root in roots) {
            MessageInfo.find(root, 3)?.let { return it.instance }
            findMessageByMethod(root, 0, seen)?.let { return it }
        }
        return null
    }

    private fun findMessageByMethod(node: Any?, depth: Int, seen: MutableSet<Any>): Any? {
        if (node == null || depth > 2 || !seen.add(node)) return null
        if (looksLikeMessage(node)) return node
        if (node is String || node is Number || node is Boolean) return null
        var c: Class<*>? = node.javaClass
        var level = 0
        while (c != null && c != Any::class.java && level < 4) {
            if (c.name.startsWith("com.tencent.mm.")) {
                for (m in c.declaredMethods) {
                    if (m.parameterTypes.isNotEmpty() || m.returnType == Void.TYPE) continue
                    if (!m.returnType.name.startsWith("com.tencent.mm.storage.")) continue
                    val value = runCatching {
                        m.isAccessible = true
                        m.invoke(node)
                    }.getOrNull() ?: continue
                    if (looksLikeMessage(value)) return value
                    findMessageByMethod(value, depth + 1, seen)?.let { return it }
                }
            }
            c = c.superclass
            level++
        }
        return null
    }

    private fun looksLikeMessage(obj: Any): Boolean =
        hasField(obj.javaClass, "field_talker") &&
            hasField(obj.javaClass, "field_msgId") &&
            hasField(obj.javaClass, "field_content")

    private fun hasField(clazz: Class<*>, name: String): Boolean {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            if (c.declaredFields.any { it.name == name }) return true
            c = c.superclass
        }
        return false
    }

    private fun addMenuItem(popup: Any?, rowView: View?) {
        val menu = findMenu(popup) ?: return
        val existing = findMenuItem(menu, EDIT_ID)
        val item = existing ?: run {
            val add = allMethods(menu.javaClass).firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 5 &&
                    p[0] == Int::class.javaPrimitiveType &&
                    p[1] == Int::class.javaPrimitiveType &&
                    p[2] == Int::class.javaPrimitiveType &&
                    CharSequence::class.java.isAssignableFrom(p[3]) &&
                    p[4] == Int::class.javaPrimitiveType
            } ?: return
            add.isAccessible = true
            val icon = rowView?.context?.let { ctx ->
                ctx.resources.getIdentifier("icons_filled_edit_photo_pencil", "drawable", ctx.packageName)
            } ?: 0
            val added = runCatching { add.invoke(menu, 0, EDIT_ID, 0, MENU_TITLE, icon) }.getOrNull()
            (added as? MenuItem) ?: findMenuItem(menu, EDIT_ID)
        } ?: return
        bindMenuItem(item)
    }

    private fun findMenuItem(menu: Any, id: Int): MenuItem? {
        val method = allMethods(menu.javaClass).firstOrNull { m ->
            m.name == "findItem" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0] == Int::class.javaPrimitiveType
        } ?: return null
        method.isAccessible = true
        return runCatching { method.invoke(menu, id) as? MenuItem }.getOrNull()
    }

    private fun findMenu(popup: Any?): Any? {
        if (popup == null) return null
        var c: Class<*>? = popup.javaClass
        val candidates = ArrayList<Any>()
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                if (f.type.name.startsWith("java.")) continue
                val value = runCatching {
                    f.isAccessible = true
                    f.get(popup)
                }.getOrNull() ?: continue
                val hasFind = allMethods(value.javaClass).any {
                    it.name == "findItem" && it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType
                }
                if (hasFind) candidates.add(value)
            }
            c = c.superclass
        }
        return candidates.firstOrNull { it.javaClass.name.contains("wo5.l4") } ?: candidates.firstOrNull()
    }

    private fun bindMenuItem(item: MenuItem) {
        val listener = MenuItem.OnMenuItemClickListener { clicked ->
            if (clicked.itemId != EDIT_ID) {
                false
            } else {
                val ref = active
                if (ref != null && isActive(ref)) {
                    showActiveDialog()
                    true
                } else {
                    false
                }
            }
        }
        val method = allMethods(item.javaClass).firstOrNull {
            it.name == "setOnMenuItemClickListener" &&
                it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == MenuItem.OnMenuItemClickListener::class.java
        } ?: return
        runCatching {
            method.isAccessible = true
            method.invoke(item, listener)
        }
    }

    private fun allMethods(clazz: Class<*>): Sequence<Method> = sequence {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            yieldAll(c.declaredMethods.asSequence())
            c = c.superclass
        }
    }

    private fun showActiveDialog() {
        val ref = active ?: return
        if (!isActive(ref)) return
        if (dialogOpen) return
        val view = ref.view.get() ?: return
        val activity = findActivity(view.context) ?: return
        val record = records[ref.msgId]
        val originalBody = record?.original ?: ref.body
        val originalRaw = record?.rawContent ?: ref.rawContent
        val currentBody = record?.edited ?: ref.body
        dialogOpen = true
        runCatching {
            EditMessageGlassDialog.show(
                activity = activity,
                title = "修改本地消息",
                subtitle = "仅修改本机显示，不会同步给对方",
                initialText = currentBody,
                confirmLabel = "保存修改",
                neutralLabel = if (record != null) "还原" else null,
                onNeutral = {
                    if (record != null) restoreMessage(ref, record)
                },
                onConfirm = { newText ->
                    if (newText.isBlank()) {
                        Toast.makeText(activity, "内容不能为空", Toast.LENGTH_SHORT).show()
                        false
                    } else {
                        if (newText != currentBody) {
                            applyEdit(ref, originalBody, originalRaw, newText)
                        }
                        true
                    }
                },
                onDismiss = { dialogOpen = false },
            )
        }.onFailure {
            dialogOpen = false
            Log2.w("长按修改消息：显示对话框失败 ${it.message}")
        }
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current != null) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }

    private fun applyEdit(ref: ActiveMessage, originalBody: String, originalRaw: String, newText: String) {
        records[ref.msgId] = EditRecord(ref.msgId, originalBody, newText, originalRaw)
        persistRecords()
        val rawEdited = rawContentWithEditedBody(originalRaw, newText)
        val objectApplied = ref.message.get()?.let { setMessageContent(it, rawEdited) } == true
        val dbUpdated = updateMessageInDb(ref.msgId, rawEdited)
        applyVisual(ref.view.get(), ref.body, newText)
        active = ActiveMessage(
            msgId = ref.msgId,
            message = ref.message,
            view = ref.view,
            rawContent = rawEdited,
            body = newText,
            at = System.currentTimeMillis(),
        )
        ref.view.get()?.context?.let { Toast.makeText(it, "已保存本地修改", Toast.LENGTH_SHORT).show() }
    }

    private fun restoreMessage(ref: ActiveMessage, record: EditRecord) {
        records.remove(ref.msgId)
        persistRecords()
        val rawOriginal = record.rawContent.ifBlank { record.original }
        val objectApplied = ref.message.get()?.let { setMessageContent(it, rawOriginal) } == true
        val dbUpdated = updateMessageInDb(ref.msgId, rawOriginal)
        applyVisual(ref.view.get(), record.edited, record.original)
        active = ActiveMessage(
            msgId = ref.msgId,
            message = ref.message,
            view = ref.view,
            rawContent = rawOriginal,
            body = record.original,
            at = System.currentTimeMillis(),
        )
        ref.view.get()?.context?.let { Toast.makeText(it, "已还原原始消息", Toast.LENGTH_SHORT).show() }
    }

    private fun setMessageContent(message: Any, content: String): Boolean {
        var c: Class<*>? = message.javaClass
        while (c != null && c != Any::class.java) {
            val field = runCatching { c.getDeclaredField("field_content") }.getOrNull()
            if (field != null && field.type == String::class.java) {
                field.isAccessible = true
                return runCatching { field.set(message, content); true }.getOrDefault(false)
            }
            val method = runCatching {
                c.getDeclaredMethod("setContent", String::class.java)
            }.getOrNull()
            if (method != null) {
                method.isAccessible = true
                return runCatching { method.invoke(message, content); true }.getOrDefault(false)
            }
            c = c.superclass
        }
        return false
    }

    private fun updateMessageInDb(msgId: Long, content: String): Int {
        if (!Db.databaseReady()) return 0
        return runCatching {
            Db.execSQL(
                "UPDATE message SET content=? WHERE msgId=?",
                arrayOf<Any?>(content, msgId),
            )
            1
        }.getOrElse {
            Log2.w("长按修改消息：写入数据库失败 ${it.message}")
            0
        }
    }

    private fun applyVisual(view: View?, oldText: String, newText: String) {
        if (view == null || oldText.isBlank()) return
        val targets = ArrayList<TextView>()
        collectTextViews(view, targets)
        var changed = 0
        for (tv in targets) {
            val text = tv.text?.toString() ?: continue
            val matched = text == oldText || text.trim() == oldText.trim() ||
                (oldText.length >= 2 && text.endsWith(oldText))
            if (!matched) continue
            runCatching {
                tv.text = newText
                tv.invalidate()
                changed++
            }
        }
        runCatching {
            view.invalidate()
            view.requestLayout()
        }
    }

    private fun collectTextViews(view: View, out: MutableList<TextView>) {
        if (view is TextView) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectTextViews(view.getChildAt(i), out)
        }
    }

    private fun stripSenderPrefix(content: String): String {
        val end = senderPrefixEnd(content) ?: return content
        val split = if (content.startsWith(":\r\n", end - 3)) end - 3 else end - 2
        val prefix = content.substring(0, split)
        return if (prefix.startsWith("wxid_") || prefix.matches(Regex("[a-zA-Z][\\w@.\\-]{4,80}"))) {
            content.substring(end)
        } else {
            content
        }
    }

    private fun rawContentWithEditedBody(rawContent: String, body: String): String {
        val end = senderPrefixEnd(rawContent) ?: return body
        val split = if (rawContent.startsWith(":\r\n", end - 3)) end - 3 else end - 2
        val prefix = rawContent.substring(0, split)
        return if (prefix.startsWith("wxid_") || prefix.matches(Regex("[a-zA-Z][\\w@.\\-]{4,80}"))) {
            rawContent.substring(0, end) + body
        } else {
            body
        }
    }

    private fun senderPrefixEnd(content: String): Int? {
        val rn = content.indexOf(":\r\n").takeIf { it in 1..80 }?.let { it + 3 }
        val n = content.indexOf(":\n").takeIf { it in 1..80 }?.let { it + 2 }
        return listOfNotNull(rn, n).minOrNull()
    }

    private fun isActive(ref: ActiveMessage): Boolean =
        System.currentTimeMillis() - ref.at < 15_000L
}
