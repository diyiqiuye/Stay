package com.stay.hook

import android.content.res.Configuration
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import java.lang.reflect.Field
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object MomentsDetailsHook {

    private const val TAG = "MomentsDetails"
    private const val SNS_INFO_CLASS = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private const val TAG_GROUP_VISIBILITY = 0x53544660
    private val ITEM_CLASSES = listOf(
        "fp4.o2",
        "com.tencent.mm.plugin.sns.ui.improve.compatibility.OldVersionItemView",
        "com.tencent.mm.plugin.sns.ui.improve.view.ImproveRepostView",
    )
    private val PLACEHOLDERS = listOf(
        "\$原始时间" to "original",
        "\$时间" to "time",
        "\$类型" to "type",
        "\$动态ID" to "snsid",
        "\$名称" to "username",
    )
    private const val NAME_SQL = "SELECT conRemark, nickname, alias FROM rcontact WHERE username = ? LIMIT 1"
    private const val ROOM_SQL = "SELECT displayname FROM chatroom WHERE chatroomname = ? LIMIT 1"

    private val installed = AtomicBoolean(false)

    @Volatile
    private var timeHookInstalled = false

    @Volatile
    private var snsInfoClass: Class<*>? = null

    private val originalTexts = Collections.synchronizedMap(WeakHashMap<Any, String>())
    private val originalBySnsId = ConcurrentHashMap<Long, String>()
    private val nameCache = ConcurrentHashMap<String, String>()

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        snsInfoClass = runCatching { Class.forName(SNS_INFO_CLASS, false, loader) }.getOrNull()
        val timeCount = hookTimeString(loader)
        timeHookInstalled = timeCount > 0
        val bindCount = hookItemBind(loader)
    }

    private fun hookTimeString(loader: ClassLoader): Int {
        val methods = ArrayList<java.lang.reflect.Method>()
        val bridge = DexKit.get(loader)
        if (bridge != null) {
            val results = runCatching {
                bridge.findMethod {
                    matcher {
                        paramCount = 0
                        usingStrings("getTimeString", "com.tencent.mm.plugin.sns.ui.improve.model.ImproveSnsInfo")
                    }
                }
            }.getOrDefault(emptyList())
            for (data in results) {
                val method = runCatching {
                    Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
                }.getOrNull() ?: continue
                if (method.parameterTypes.isEmpty() && method.returnType == String::class.java) {
                    methods.add(method)
                }
            }
        }
        if (methods.isEmpty()) {
            val cls = runCatching { Class.forName("jp4.p", false, loader) }.getOrNull()
            val method = cls?.declaredMethods?.firstOrNull {
                it.name == "d1" && it.parameterTypes.isEmpty() && it.returnType == String::class.java
            }
            if (method != null) methods.add(method)
        }
        var count = 0
        for (method in methods.distinct()) {
            count += runCatching {
                method.isAccessible = true
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.momentsDetails()) return
                        val original = param.result as? String ?: return
                        val info = param.thisObject ?: return
                        val snsInfo = runCatching {
                            info.javaClass.getMethod("X0").invoke(info)
                        }.getOrNull() ?: return
                        originalTexts[info] = original
                        val snsId = (field(snsInfo, "field_snsId") as? Number)?.toLong() ?: 0L
                        if (snsId != 0L) originalBySnsId[snsId] = original
                        param.result = buildPlainText(snsInfo, original)
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookItemBind(loader: ClassLoader): Int {
        var count = 0
        for (name in ITEM_CLASSES) {
            val cls = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            val method = cls.declaredMethods.firstOrNull {
                it.name == "d" &&
                    it.parameterTypes.size == 3 &&
                    it.parameterTypes[2] == Int::class.javaPrimitiveType
            } ?: continue
            count += runCatching {
                method.isAccessible = true
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.momentsDetails()) return
                        val itemView = param.thisObject as? ViewGroup ?: return
                        runCatching { processItem(itemView) }
                            .onFailure { Log2.w("[$TAG] bind failed: ${it.message}") }
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun processItem(itemView: ViewGroup) {
        hideGroupIcon(itemView)
        val publishTime = runCatching {
            itemView.javaClass.getMethod("getPublishTimeText").invoke(itemView) as? TextView
        }.getOrNull() ?: return
        val info = resolveInfo(itemView) ?: return
        val snsInfo = extractSnsInfo(info) ?: return
        val snsId = (field(snsInfo, "field_snsId") as? Number)?.toLong() ?: 0L
        val original = originalTexts[info]
            ?: originalBySnsId[snsId]
            ?: if (!timeHookInstalled) publishTime.text?.toString().orEmpty() else ""
        val dark = (publishTime.context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val colored = buildColoredText(snsInfo, original, dark)
        val current = publishTime.text
        if (current == null || current.toString() != colored.toString() || current !is Spanned) {
            publishTime.text = colored
        }
    }

    private fun resolveInfo(itemView: ViewGroup): Any? {
        runCatching {
            val data = itemView.javaClass.getMethod("getData").invoke(itemView)
            data?.javaClass?.getMethod("n")?.invoke(data)
        }.getOrNull()?.let { return it }
        val queue = ArrayDeque<View>()
        queue += itemView
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view.javaClass.name.contains("ImproveInteractionLayout")) {
                runCatching { view.javaClass.getMethod("getSnsInfo").invoke(view) }
                    .getOrNull()?.let { return it }
            }
            if (view is ViewGroup) {
                for (i in 0 until minOf(view.childCount, 60)) queue += view.getChildAt(i)
            }
        }
        return null
    }

    private fun hideGroupIcon(itemView: ViewGroup) {
        val group = runCatching {
            itemView.javaClass.getMethod("getGroupImageStub").invoke(itemView) as? View
        }.getOrNull() ?: return
        if (Prefs.momentsDetailsHideGroup()) {
            val stored = group.getTag(TAG_GROUP_VISIBILITY) as? Int
            if (stored == null) group.setTag(TAG_GROUP_VISIBILITY, group.visibility)
            if (group.visibility != View.GONE) group.visibility = View.GONE
        } else {
            val stored = group.getTag(TAG_GROUP_VISIBILITY) as? Int ?: return
            group.setTag(TAG_GROUP_VISIBILITY, null)
            if (group.visibility != stored) group.visibility = stored
        }
    }

    private fun extractSnsInfo(improve: Any): Any? {
        val target = snsInfoClass ?: return null
        if (target.isInstance(improve)) return improve
        val method = runCatching { improve.javaClass.getMethod("X0") }.getOrNull()
            ?.takeIf { it.parameterTypes.isEmpty() && target.isAssignableFrom(it.returnType) }
            ?: improve.javaClass.methods.firstOrNull {
                it.parameterTypes.isEmpty() && target.isAssignableFrom(it.returnType)
            } ?: return null
        return runCatching { method.invoke(improve) }.getOrNull()
    }

    private fun values(snsInfo: Any, originalText: String): Map<String, String> {
        val snsId = (field(snsInfo, "field_snsId") as? Number)?.toLong() ?: 0L
        val rawUserName = field(snsInfo, "field_userName") as? String ?: ""
        val createTime = (field(snsInfo, "field_createTime") as? Number)?.toInt() ?: 0
        val type = (field(snsInfo, "field_type") as? Number)?.toInt() ?: 0
        return mapOf(
            "original" to originalText,
            "time" to formatTime(createTime),
            "type" to "0x" + type.toString(16).uppercase(Locale.ROOT),
            "snsid" to snsId.toString(),
            "username" to displayName(rawUserName),
        )
    }

    private fun buildPlainText(snsInfo: Any, originalText: String): String {
        val map = values(snsInfo, originalText)
        var text = Prefs.momentsDetailsText()
        for ((token, key) in PLACEHOLDERS) {
            text = text.replace(token, map[key].orEmpty())
        }
        return text
    }

    private fun buildColoredText(snsInfo: Any, originalText: String, dark: Boolean): CharSequence {
        val map = values(snsInfo, originalText)
        val format = Prefs.momentsDetailsText()
        val builder = SpannableStringBuilder()
        var i = 0
        while (i < format.length) {
            var matched: Pair<String, String>? = null
            for (placeholder in PLACEHOLDERS) {
                if (format.startsWith(placeholder.first, i)) {
                    matched = placeholder
                    break
                }
            }
            if (matched != null) {
                val start = builder.length
                builder.append(map[matched.second].orEmpty())
                val end = builder.length
                val color = parseColor(Prefs.momentsDetailsColor(matched.second, dark))
                if (color != null && end > start) {
                    builder.setSpan(
                        ForegroundColorSpan(color),
                        start,
                        end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                i += matched.first.length
            } else {
                builder.append(format[i])
                i++
            }
        }
        return builder
    }

    private fun parseColor(raw: String?): Int? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return runCatching { Color.parseColor(value) }.getOrNull()
    }

    private fun displayName(username: String): String {
        if (username.isBlank()) return ""
        nameCache[username]?.let { return it }
        val resolved = runCatching {
            var name = Db.withQuery(NAME_SQL, arrayOf(username)) { c ->
                if (c.moveToFirst()) {
                    listOf(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                        .firstOrNull { it.isNotBlank() }
                } else {
                    null
                }
            }.orEmpty()
            if (name.isBlank() && username.endsWith("@chatroom")) {
                name = Db.withQuery(ROOM_SQL, arrayOf(username)) { c ->
                    if (c.moveToFirst()) c.getString(0).orEmpty() else null
                }.orEmpty()
            }
            name.ifBlank { username }
        }.getOrDefault(username)
        if (nameCache.size < 500) nameCache[username] = resolved
        return resolved
    }

    private fun formatTime(createTime: Int): String {
        if (createTime <= 0) return ""
        val millis = createTime * 1000L
        val pattern = Prefs.momentsDetailsTime()
        return runCatching {
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
        }.getOrElse {
            runCatching {
                SimpleDateFormat(Prefs.DEFAULT_MOMENTS_DETAILS_TIME, Locale.getDefault()).format(Date(millis))
            }.getOrDefault(millis.toString())
        }
    }

    private fun field(obj: Any, name: String): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f: Field? = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                runCatching { f.isAccessible = true }
                return runCatching { f.get(obj) }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }
}
