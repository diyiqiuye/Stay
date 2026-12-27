package com.stay.hook

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

object ContactDetailsHook {

    private const val TAG = "ContactDetails"
    private const val CONTACT_INFO_UI = "com.tencent.mm.plugin.profile.ui.ContactInfoUI"
    private const val CHATROOM_INFO_UI = "com.tencent.mm.chatroom.ui.ChatroomInfoUI"
    private const val NORMAL_HEADER_PREF = "com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference"
    private const val PREFERENCE_CLASS = "com.tencent.mm.ui.base.preference.Preference"
    private const val DIALOG_HELPER = "wo5.d1"

    private const val KEY_WXID = "stay_contact_wxid"
    private const val KEY_AVATAR = "stay_contact_avatar"
    private const val TAG_ADDED_TIME = "stay_friend_added_time"

    private val DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    private val wxIdExtras = listOf(
        "Contact_User", "Chat_User", "Contact_User_Name", "Contact_UUID",
        "RoomInfo_Id", "room_name", "Contact_ChatRoomId",
    )

    private enum class TimeSource { EXACT, ESTIMATED, NOT_RECORDED, NOT_FRIEND, UNSUPPORTED }

    @Volatile
    private var columnsProbed = false

    @Volatile
    private var timeColumn: String? = null

    private val preferenceFieldCache = ConcurrentHashMap<String, java.lang.reflect.Field>()

    @Volatile
    private var installed = false

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        hookContactScreen(loader, CONTACT_INFO_UI, group = false)
        hookContactScreen(loader, CHATROOM_INFO_UI, group = true)
        hookAddedTimeHeader(loader)
        hookFriendsCount(loader)
        Log2.i("[$TAG] 联系人与群组 hook 安装完成")
    }

    private fun hookContactScreen(loader: ClassLoader, className: String, group: Boolean) {
        val cls = Refl.loadClass(loader, className)
        if (cls == null) {
            Log2.w("[$TAG] 未找到 $className")
            return
        }
        val initView = cls.declaredMethods.firstOrNull {
            it.name == "initView" && it.parameterTypes.isEmpty()
        } ?: cls.methods.firstOrNull {
            it.name == "initView" && it.parameterTypes.isEmpty()
        }
        if (initView == null) {
            Log2.w("[$TAG] $className 未找到 initView")
        } else {
            runCatching {
                Hooks.hookMethod(initView, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        runCatching { injectContactPreferences(param.thisObject as? Activity ?: return, group) }
                            .onFailure { Log2.d { "[$TAG] 注入资料页条目失败：${it.message}" } }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook $className.initView 失败：${it.message}") }
        }

        val click = cls.declaredMethods.firstOrNull {
            it.name == "onPreferenceTreeClick" && it.parameterTypes.size == 2
        } ?: cls.methods.firstOrNull {
            it.name == "onPreferenceTreeClick" && it.parameterTypes.size == 2
        }
        if (click == null) {
            Log2.w("[$TAG] $className 未找到 onPreferenceTreeClick")
            return
        }
        runCatching {
            Hooks.hookMethod(click, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    runCatching { handlePreferenceClick(param, group) }
                        .onFailure { Log2.d { "[$TAG] 处理资料页点击失败：${it.message}" } }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook $className.onPreferenceTreeClick 失败：${it.message}") }
    }

    private fun injectContactPreferences(activity: Activity, group: Boolean) {
        val wxId = resolveWxId(activity, group) ?: return
        if (wxId.isBlank()) return
        val adapter = getPreferenceAdapter(activity) ?: return
        val prefClass = Refl.loadClass(activity.classLoader, PREFERENCE_CLASS) ?: return
        var insertAt = if (!group) {
            val idx = adapterKeyIndex(adapter, "contact_profile_sns")
            if (idx >= 0) idx + 1 else -1
        } else -1

        if (Prefs.wxIdInContactDetailsEnabled()) {
            val added = upsertPreference(activity, adapter, prefClass, KEY_WXID, "微信 ID: $wxId", null, insertAt)
            if (added && insertAt >= 0) insertAt++
        }
        if (!group && Prefs.customAvatarEnabled()) {
            val title = if (hasCustomAvatar(wxId)) "更换自定义头像" else "添加自定义头像"
            upsertPreference(activity, adapter, prefClass, KEY_AVATAR, title, null, insertAt)
        }
    }

    private fun adapterKeyIndex(adapter: Any, key: String): Int = runCatching {
        val method = adapter.javaClass.methods.firstOrNull {
            it.name == "m" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == String::class.java &&
                it.returnType == Int::class.javaPrimitiveType
        } ?: return -1
        (method.invoke(adapter, key) as? Int) ?: -1
    }.getOrDefault(-1)

    private fun getPreferenceAdapter(activity: Activity): Any? = runCatching {
        val method = activity.javaClass.getMethod("getPreferenceScreen")
        method.isAccessible = true
        method.invoke(activity)
    }.getOrNull()

    private fun upsertPreference(
        activity: Activity,
        adapter: Any,
        prefClass: Class<*>,
        key: String,
        title: String,
        summary: String?,
        insertAt: Int = -1,
    ): Boolean {
        val existing = runCatching {
            adapter.javaClass.methods.firstOrNull {
                it.name == "h" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == String::class.java
            }?.invoke(adapter, key)
        }.getOrNull()
        if (existing != null) {
            setField(existing, "h", title)
            setField(existing, "m", summary)
            runCatching { adapter.javaClass.getMethod("notifyDataSetChanged").invoke(adapter) }
            return false
        }
        val pref = runCatching {
            prefClass.getConstructor(Context::class.java).newInstance(activity)
        }.getOrNull() ?: return false
        setField(pref, "q", key)
        setField(pref, "h", title)
        setField(pref, "m", summary)
        val add = adapter.javaClass.methods
            .filter {
                it.parameterTypes.size == 2 &&
                    it.parameterTypes[0].isInstance(pref) &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            }
            .sortedBy { if (it.name == "d") 0 else 1 }
            .firstOrNull()
        if (add != null) {
            runCatching { add.isAccessible = true; add.invoke(adapter, pref, insertAt) }
                .onFailure { Log2.d { "[$TAG] 添加资料页条目失败：${it.message}" } }
        }
        return true
    }

    private fun handlePreferenceClick(param: HookParam, group: Boolean) {
        val pref = param.args.getOrNull(1) ?: return
        val key = getField(pref, "q") as? String ?: return
        if (key != KEY_WXID && key != KEY_AVATAR) return
        val activity = param.thisObject as? Activity ?: return

        if (key == KEY_WXID) {
            val wxId = resolveWxId(activity, group) ?: return
            copyToClipboard(activity, wxId)
            Toast.makeText(activity, "已复制", Toast.LENGTH_SHORT).show()
            markHandled(param)
            return
        }
        if (key == KEY_AVATAR && !group) {
            if (!Prefs.customAvatarEnabled()) return
            val wxId = resolveWxId(activity, group = false) ?: return
            if (hasCustomAvatar(wxId)) {
                showAvatarDialog(activity, wxId)
            } else {
                launchAvatarPicker(activity, wxId)
            }
            markHandled(param)
        }
    }

    private fun markHandled(param: HookParam) {
        val method = param.method as? java.lang.reflect.Method ?: return
        if (method.returnType == Boolean::class.javaPrimitiveType ||
            method.returnType == java.lang.Boolean::class.java
        ) {
            param.result = true
        }
    }

    private fun resolveWxId(activity: Activity, group: Boolean): String? {
        val intent = runCatching { activity.intent }.getOrNull() ?: return null
        val keys = if (group) {
            listOf("RoomInfo_Id", "room_name", "Contact_ChatRoomId", "Contact_User", "Chat_User")
        } else {
            wxIdExtras
        }
        for (key in keys) {
            val value = runCatching { intent.getStringExtra(key) }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    private fun hasCustomAvatar(wxId: String): Boolean {
        val raw = Prefs.getString(Core.CUSTOM_AVATARS).orEmpty()
        if (raw.isBlank()) return false
        return runCatching {
            val obj = JSONObject(raw)
            obj.optString(wxId).isNotBlank()
        }.getOrDefault(false)
    }

    private fun copyToClipboard(activity: Activity, text: String) {
        runCatching {
            val manager = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            manager.setPrimaryClip(ClipData.newPlainText("wxid", text))
        }
    }

    private fun launchAvatarPicker(activity: Activity, wxId: String) {
        val display = displayName(wxId)
        runCatching {
            val intent = Intent().apply {
                setClassName(Core.MODULE_PACKAGE, Core.AVATAR_PICKER_ACTIVITY)
                putExtra(Core.EXTRA_AVATAR_USERNAME, wxId)
                putExtra(Core.EXTRA_AVATAR_DISPLAY, display)
            }
            activity.startActivity(intent)
        }.onFailure {
            Log2.w("[$TAG] 启动头像选择失败：${it.message}")
            Toast.makeText(activity, "启动头像选择失败", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAvatarDialog(activity: Activity, wxId: String) {
        val display = displayName(wxId)
        val message = "$display\n$wxId"
        val clearListener = DialogInterface.OnClickListener { _, _ ->
            runCatching {
                activity.sendBroadcast(
                    Intent(Core.ACTION_REMOVE_CUSTOM_AVATAR)
                        .setPackage(Core.MODULE_PACKAGE)
                        .putExtra(Core.EXTRA_AVATAR_USERNAME, wxId),
                )
            }
            Toast.makeText(activity, "已清除自定义头像，重新进入页面后生效", Toast.LENGTH_SHORT).show()
        }
        val changeListener = DialogInterface.OnClickListener { _, _ ->
            launchAvatarPicker(activity, wxId)
        }
        val shown = runCatching {
            val helper = Refl.loadClass(activity.classLoader, DIALOG_HELPER)
                ?: error("missing dialog helper")
            val method = helper.methods.firstOrNull {
                it.name == "C" && it.parameterTypes.size == 8 &&
                    it.parameterTypes[0] == Context::class.java
            } ?: error("dialog helper method missing")
            method.invoke(
                null,
                activity,
                message,
                "自定义头像",
                "清除",
                "更换",
                false,
                clearListener,
                changeListener,
            )
            true
        }.getOrDefault(false)
        if (!shown) {
            runCatching {
                android.app.AlertDialog.Builder(activity)
                    .setTitle("自定义头像")
                    .setMessage(message)
                    .setNeutralButton("清除", clearListener)
                    .setPositiveButton("更换", changeListener)
                    .setNegativeButton("取消", null)
                    .show()
            }.onFailure { Log2.d { "[$TAG] 显示头像弹窗失败：${it.message}" } }
        }
    }

    private fun displayName(username: String): String {
        val row = runCatching {
            Db.queryRows(
                "SELECT conRemark, nickname, alias FROM rcontact WHERE username = ? LIMIT 1",
                arrayOf(username),
            ).firstOrNull()
        }.getOrNull()
        return row?.let {
            it["conRemark"].orEmpty().ifBlank { it["nickname"].orEmpty() }
                .ifBlank { it["alias"].orEmpty() }
        }?.ifBlank { username } ?: username
    }

    // ---------------------------------------------------------------------
    // 显示添加时间
    // ---------------------------------------------------------------------

    private fun hookAddedTimeHeader(loader: ClassLoader) {
        val cls = Refl.loadClass(loader, NORMAL_HEADER_PREF) ?: run {
            Log2.w("[$TAG] 未找到 NormalProfileHeaderPreference")
            return
        }
        val bind = cls.declaredMethods.firstOrNull {
            it.name == "u" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == View::class.java
        } ?: cls.declaredMethods.firstOrNull {
            it.parameterTypes.size == 1 && it.parameterTypes[0] == View::class.java &&
                it.returnType == Void.TYPE
        } ?: return
        runCatching {
            Hooks.hookMethod(bind, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.friendAddedTimeEnabled()) return
                    runCatching {
                        val root = param.args.getOrNull(0) as? View ?: return
                        val header = param.thisObject ?: return
                        injectAddedTimeRow(root, header)
                    }.onFailure { Log2.d { "[$TAG] 注入添加时间失败：${it.message}" } }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook NormalProfileHeaderPreference.u 失败：${it.message}") }
    }

    private fun injectAddedTimeRow(root: View, header: Any) {
        removeTagged(root, TAG_ADDED_TIME)
        val activity = findActivity(root.context) ?: return
        if (isChatroomInfoPage(activity)) return
        val username = resolveAddedTimeUsername(activity) ?: return
        val text = resolveAddedTimeText(username) ?: return

        val headerListener = header as? View.OnLongClickListener
        val templates = ArrayList<TextView>()
        collectTextViews(root, templates)
        val matched = templates.filter { tv ->
            val info = getField(tv, "mListenerInfo")
            val l = info?.let { getField(it, "mOnLongClickListener") }
            headerListener != null && l === headerListener
        }
        if (matched.isEmpty()) return
        val parent = matched.mapNotNull { it.parent }.distinct().singleOrNull() as? LinearLayout ?: return
        if (parent.orientation != LinearLayout.VERTICAL) return
        val template = matched.first()
        val info = getField(template, "mListenerInfo")
        val touch = info?.let { getField(it, "mOnTouchListener") } as? View.OnTouchListener

        val row = TextView(template.context).apply {
            id = View.generateViewId()
            tag = TAG_ADDED_TIME
            (template.layoutParams as? LinearLayout.LayoutParams)?.let {
                layoutParams = LinearLayout.LayoutParams(it)
            }
            setTextSize(TypedValue.COMPLEX_UNIT_PX, template.textSize)
            setTextColor(template.textColors)
            typeface = template.typeface
            gravity = template.gravity
            includeFontPadding = template.includeFontPadding
            textDirection = template.textDirection
            setPaddingRelative(
                template.paddingStart,
                template.paddingTop,
                template.paddingEnd,
                template.paddingBottom,
            )
            setLineSpacing(template.lineSpacingExtra, template.lineSpacingMultiplier)
            this.text = text
            if (touch != null) setOnTouchListener(touch)
            if (headerListener != null) {
                setOnLongClickListener { v ->
                    val ownId = v.id
                    try {
                        v.id = template.id
                        headerListener.onLongClick(v)
                    } finally {
                        v.id = ownId
                    }
                }
            }
        }
        parent.addView(row)
    }

    private fun removeTagged(root: View, tagValue: String) {
        val found = ArrayList<View>()
        collectTagged(root, tagValue, found)
        found.forEach { (it.parent as? ViewGroup)?.removeView(it) }
    }

    private fun collectTagged(view: View, tagValue: String, out: MutableList<View>) {
        if (view.tag == tagValue) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectTagged(view.getChildAt(i), tagValue, out)
        }
    }

    private fun collectTextViews(view: View, out: MutableList<TextView>) {
        if (view is TextView) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) collectTextViews(view.getChildAt(i), out)
        }
    }

    private fun isChatroomInfoPage(activity: Activity): Boolean {
        if (activity.javaClass.name.endsWith("ChatroomInfoUI")) return true
        return runCatching { activity.intent?.hasExtra("RoomInfo_Contact_User") == true }.getOrDefault(false)
    }

    private fun resolveAddedTimeUsername(activity: Activity): String? {
        val intent = runCatching { activity.intent }.getOrNull() ?: return null
        for (key in listOf("Contact_User", "Chat_User", "Contact_User_Name", "Contact_UUID")) {
            val value = runCatching { intent.getStringExtra(key) }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    private fun resolveAddedTimeText(username: String): String? {
        val (addedAt, source) = resolveAddedTime(username)
        val value = when (source) {
            TimeSource.NOT_FRIEND -> "非好友无法查询"
            TimeSource.UNSUPPORTED, TimeSource.NOT_RECORDED -> "未知"
            else -> {
                val date = runCatching {
                    Instant.ofEpochSecond(addedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                }.getOrNull() ?: return null
                val days = ChronoUnit.DAYS.between(date, LocalDate.now()).coerceAtLeast(0)
                val text = "${date.format(DATE_FORMAT)}（${days}天）"
                if (source == TimeSource.ESTIMATED) "$text · 按最早聊天记录" else text
            }
        }
        return "添加时间：$value"
    }

    private fun resolveAddedTime(username: String): Pair<Long, TimeSource> {
        val column = resolveTimeColumn()
        val select = if (column != null) "username, type, [$column]" else "username, type"
        val row = runCatching {
            Db.queryRows(
                "SELECT $select FROM rcontact WHERE username = ? LIMIT 1",
                arrayOf(username),
            ).firstOrNull()
        }.onFailure { Log2.d { "[$TAG] 查询 rcontact 失败：${it.message}" } }.getOrNull()
        if (row == null) {
            Log2.d { "[$TAG] rcontact 未找到联系人 username=$username column=$column" }
            return 0L to TimeSource.NOT_FRIEND
        }
        val type = row["type"]?.toLongOrNull()?.toInt() ?: 0
        if ((type and 0x1) == 0) return 0L to TimeSource.NOT_FRIEND
        val epoch = column?.let { normalizeEpoch(row[it]) }
        if (epoch != null) return epoch to TimeSource.EXACT
        val firstMsg = runCatching {
            Db.queryStrings(
                "SELECT createTime FROM message WHERE talker = ? ORDER BY createTime ASC LIMIT 1",
                arrayOf(username),
            ).firstOrNull()?.let { normalizeEpoch(it) }
        }.getOrNull()
        if (firstMsg != null) return firstMsg to TimeSource.ESTIMATED
        return 0L to if (column == null) TimeSource.UNSUPPORTED else TimeSource.NOT_RECORDED
    }

    private fun resolveTimeColumn(): String? {
        if (columnsProbed) return timeColumn
        synchronized(this) {
            if (columnsProbed) return timeColumn
            val columns = runCatching {
                Db.queryRows("PRAGMA table_info(rcontact)").mapNotNull { it["name"] }
            }.getOrDefault(emptyList())
            if (columns.isEmpty()) {
                Log2.w("[$TAG] 读取 rcontact 表结构失败，稍后重试")
                return null
            }
            columnsProbed = true
            val normalized = columns.associateBy { it.replace("_", "").lowercase() }
            timeColumn = normalized["createtime"]
                ?: normalized["addtime"]
                ?: normalized["friendtime"]
                ?: normalized["addfriendtime"]
                ?: columns.firstOrNull {
                    it.replace("_", "").contains("add", true) && it.contains("time", true)
                }
            Log2.i("[$TAG] rcontact 添加时间列：$timeColumn")
            return timeColumn
        }
    }

    private fun normalizeEpoch(value: Any?): Long? {
        val raw = when (value) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull()
            else -> null
        } ?: return null
        return when {
            raw in 1_000_000_000L..9_999_999_999L -> raw
            raw in 1_000_000_000_000L..9_999_999_999_999L -> raw / 1000
            else -> null
        }
    }

    // ---------------------------------------------------------------------
    // 修改好友数量
    // ---------------------------------------------------------------------

    private fun hookFriendsCount(loader: ClassLoader) {
        val cls = Refl.loadClass(loader, "com.tencent.mm.ui.contact.ContactCountView")
        if (cls == null) {
            Log2.w("[$TAG] 未找到 ContactCountView，修改好友数量不可用")
            return
        }
        val setVisible = cls.declaredMethods.firstOrNull {
            it.name == "setVisible" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
        } ?: cls.methods.firstOrNull {
            it.name == "setVisible" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
        }
        if (setVisible == null) {
            Log2.w("[$TAG] ContactCountView 未找到 setVisible")
            return
        }
        runCatching {
            Hooks.hookMethod(setVisible, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.modifyFriendsCountEnabled()) return
                    runCatching {
                        val view = param.thisObject ?: return
                        val contactType = (getField(view, "i") as? Number)?.toInt() ?: 0
                        if (contactType != 1) return
                        val textView = getField(view, "e") as? TextView ?: return
                        textView.text = "${Prefs.modifyFriendsCount()}个朋友"
                    }.onFailure { Log2.d { "[$TAG] 修改好友数量失败：${it.message}" } }
                }
            })
            Log2.i("[$TAG] 好友数量 hook 已安装（ContactCountView.setVisible）")
        }.onFailure { Log2.w("[$TAG] hook ContactCountView.setVisible 失败：${it.message}") }
    }

    // ---------------------------------------------------------------------
    // helpers
    // ---------------------------------------------------------------------

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun getField(obj: Any, name: String): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val key = c.name + "#" + name
            val cached = preferenceFieldCache[key]
            val f = cached ?: runCatching { c.getDeclaredField(name) }.getOrNull()?.also {
                it.isAccessible = true
                preferenceFieldCache[key] = it
            }
            if (f != null) return runCatching { f.get(obj) }.getOrNull()
            c = c.superclass
        }
        return null
    }

    private fun setField(obj: Any, name: String, value: Any?): Boolean {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.set(obj, value)
                    true
                }.getOrDefault(false)
            }
            c = c.superclass
        }
        return false
    }
}
