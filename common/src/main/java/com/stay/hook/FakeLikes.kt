package com.stay.hook

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.LinkedList
import java.util.concurrent.ConcurrentHashMap

object FakeLikes {

    private const val TAG = "FakeLikes"
    private const val SNS_INFO = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private const val SNS_OBJECT = "com.tencent.mm.protocal.protobuf.SnsObject"
    private const val SNS_COMMENT_FOOTER = "com.tencent.mm.plugin.sns.ui.SnsCommentFooter"
    private const val DETAIL_UI = "com.tencent.mm.plugin.sns.ui.SnsCommentDetailUI"
    private const val ITEM_TAG = "shanhai_fake_like_item"

    private val selected = ConcurrentHashMap<Long, Set<String>>()
    private val applied = ConcurrentHashMap<Long, Set<String>>()

    private var snsObjectClass: Class<*>? = null
    private var parseFrom: Method? = null
    private var toByteArray: Method? = null
    private var userClass: Class<*>? = null
    private var userWxField: Field? = null
    private var userNickField: Field? = null
    private var detailActivity: WeakReference<Activity>? = null
    private val main = Handler(Looper.getMainLooper())

    fun install(loader: ClassLoader) {
        snsObjectClass = runCatching { Class.forName(SNS_OBJECT, false, loader) }.getOrNull()
        if (snsObjectClass == null) {
            Log2.w("伪集赞：找不到 SnsObject，功能不可用")
            return
        }
        parseFrom = snsObjectClass!!.methods.firstOrNull {
            it.name == "parseFrom" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == ByteArray::class.java
        }
        toByteArray = snsObjectClass!!.methods.firstOrNull {
            it.name == "toByteArray" && it.parameterTypes.isEmpty()
        }

        val footer = runCatching { Class.forName(SNS_COMMENT_FOOTER, false, loader) }.getOrNull()
        userClass = footer?.let {
            runCatching { it.getMethod("getCommentInfo").returnType }.getOrNull()
        } ?: runCatching { Class.forName("gd5.mg6", false, loader) }.getOrNull()
        userClass?.declaredFields?.let { fields ->
            val strings = fields.filter { it.type == String::class.java }
            userWxField = strings.getOrNull(0)
            userNickField = strings.getOrNull(1)
            userWxField?.isAccessible = true
            userNickField?.isAccessible = true
        }

        val detail = runCatching { Class.forName(DETAIL_UI, false, loader) }.getOrNull()
        if (detail == null) {
            Log2.w("伪集赞：找不到 SnsCommentDetailUI")
            return
        }
        var count = 0
        for (m in detail.declaredMethods) {
            if (m.name != "onResume" || m.parameterTypes.isNotEmpty()) continue
            count += runCatching {
                Hooks.hookMethod(
                    m,
                    object : HookCallback() {
                        override fun afterHookedMethod(param: HookParam) {
                            (param.thisObject as? Activity)?.let { activity ->
                                detailActivity = WeakReference(activity)
                                runCatching {
                                    if (Prefs.momentsFakeLikes()) installDetailMenu(activity)
                                    else removeDetailMenu(activity)
                                }.onFailure { Log2.w("伪集赞详情菜单异常：${it.message}") }
                            }
                        }
                    },
                )
                1
            }.getOrDefault(0)
        }
        Prefs.addConfigListener(Runnable {
            val activity = detailActivity?.get() ?: return@Runnable
            main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                runCatching {
                    if (Prefs.momentsFakeLikes()) installDetailMenu(activity)
                    else removeDetailMenu(activity)
                }.onFailure { Log2.w("伪集赞热切换异常：${it.message}") }
            }
        })
        Log2.i("伪集赞：详情页菜单 hook ${count} 处（用户类=${userClass?.name}）")
    }

    private fun installDetailMenu(activity: Activity) {
        if (!Prefs.momentsFakeLikes()) return
        val bar = activity.findViewById(idOf(activity, "oz")) as? LinearLayout ?: return
        if (bar.findViewWithTag<View>(ITEM_TAG) != null) return
        val commentItem = bar.findViewById(idOf(activity, "p6")) as? LinearLayout ?: return
        val likeIcon = bar.findViewById<ImageView>(idOf(activity, "qc"))
        val likeText = bar.findViewById<TextView>(idOf(activity, "qe"))
        val item = buildItem(activity, commentItem, likeIcon, likeText)
        bar.addView(item)
        Log2.i("伪集赞：已把「伪赞」加入详情页 •• 菜单")
    }

    private fun removeDetailMenu(activity: Activity) {
        runCatching {
            val bar = activity.findViewById<ViewGroup>(idOf(activity, "oz")) ?: return
            bar.findViewWithTag<View>(ITEM_TAG)?.let { (it.parent as? ViewGroup)?.removeView(it) }
        }
    }

    private fun buildItem(
        activity: Activity,
        template: LinearLayout,
        iconSource: ImageView?,
        textSource: TextView?,
    ): LinearLayout {
        val item = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = copyLayoutParams(template.layoutParams)
            tag = ITEM_TAG
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(activity).apply {
            runCatching { setImageDrawable(iconSource?.drawable?.constantState?.newDrawable(activity.resources)) }
            layoutParams = copyLayoutParams(iconSource?.layoutParams)
            scaleType = iconSource?.scaleType ?: ImageView.ScaleType.FIT_CENTER
        }
        val label = TextView(activity).apply {
            text = "伪赞"
            setTextColor(textSource?.currentTextColor ?: Color.WHITE)
            setTextSize(
                TypedValue.COMPLEX_UNIT_PX,
                textSource?.textSize ?: (activity.resources.displayMetrics.scaledDensity * 16f),
            )
            gravity = Gravity.CENTER
            layoutParams = copyLayoutParams(textSource?.layoutParams)
            if (textSource != null) {
                typeface = textSource.typeface
                includeFontPadding = textSource.includeFontPadding
            }
        }
        item.addView(icon)
        item.addView(label)
        item.setOnClickListener { onFakeLikeClick(activity) }
        return item
    }

    private fun copyLayoutParams(source: ViewGroup.LayoutParams?): ViewGroup.LayoutParams {
        if (source == null) {
            return ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        return when (source) {
            is LinearLayout.LayoutParams -> LinearLayout.LayoutParams(source.width, source.height).apply {
                gravity = source.gravity
                weight = source.weight
                leftMargin = source.leftMargin
                topMargin = source.topMargin
                rightMargin = source.rightMargin
                bottomMargin = source.bottomMargin
            }
            else -> ViewGroup.LayoutParams(source.width, source.height)
        }
    }

    private fun idOf(activity: Activity, name: String): Int =
        activity.resources.getIdentifier(name, "id", Core.HOST_PACKAGE)

    private fun onFakeLikeClick(activity: Activity) {
        if (!Prefs.momentsFakeLikes()) return
        val snsInfo = currentSnsInfo(activity) ?: run {
            Log2.w("伪集赞：详情页拿不到 SnsInfo")
            return
        }
        val snsId = Refl.longField(snsInfo, "field_snsId")
        if (snsId == 0L) {
            Log2.w("伪集赞：SnsInfo 没有 snsId")
            return
        }
        showPicker(activity, snsId, snsInfo)
    }

    private fun currentSnsInfo(activity: Activity): Any? {
        var c: Class<*>? = activity.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (f.type.name == SNS_INFO) {
                    val value = runCatching {
                        f.isAccessible = true
                        f.get(activity)
                    }.getOrNull()
                    if (value != null) return value
                }
            }
            for (m in c.declaredMethods) {
                if (m.returnType.name != SNS_INFO) continue
                val value = when {
                    m.parameterTypes.isEmpty() -> runCatching {
                        m.isAccessible = true
                        m.invoke(activity)
                    }.getOrNull()
                    m.parameterTypes.size == 1 &&
                        m.parameterTypes[0] == Boolean::class.javaPrimitiveType -> runCatching {
                        m.isAccessible = true
                        m.invoke(activity, false)
                    }.getOrNull()
                    else -> null
                }
                if (value != null) return value
            }
            c = c.superclass
        }
        return runCatching {
            activity.javaClass.methods.firstOrNull {
                it.name == "m8" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }?.invoke(activity, false)
        }.getOrNull()
    }

    private fun showPicker(activity: Activity, snsId: Long, snsInfo: Any) {
        val contacts = runCatching {

            Db.queryRows(
                "SELECT username, conRemark, nickname, alias FROM rcontact " +
                    "WHERE (type & 1) != 0 AND type != 33 " +
                    "AND username NOT LIKE '%@chatroom' " +
                    "AND username NOT LIKE '%@openim' " +
                    "AND username NOT LIKE '%@app' " +
                    "AND username NOT LIKE '%@stranger' " +
                    "AND username NOT LIKE '%@fakeuser' " +
                    "AND username NOT LIKE 'gh_%' " +
                    "ORDER BY nickname, conRemark LIMIT 300",
            )
        }.getOrDefault(emptyList()).mapNotNull { row ->
            val wxId = row["username"].orEmpty()
            if (wxId.isBlank()) null else wxId to
                (row["conRemark"].orEmpty().ifBlank { row["nickname"].orEmpty() }
                    .ifBlank { row["alias"].orEmpty() }.ifBlank { wxId })
        }.distinctBy { it.first }
        if (contacts.isEmpty()) {
            Log2.w("伪集赞：没有联系人（数据库通道可能未就绪）")
            return
        }
        val labels = contacts.map { it.second }.toTypedArray()
        val checked = BooleanArray(contacts.size) { contacts[it].first in (selected[snsId] ?: emptySet()) }
        AlertDialog.Builder(activity)
            .setTitle("伪点赞")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("确定") { _, _ ->
                val chosen = contacts.filterIndexed { index, _ -> checked[index] }
                val wxIds = chosen.map { it.first }.toSet()
                val names = chosen.associate { it.first to it.second }
                if (wxIds.isEmpty()) selected.remove(snsId) else selected[snsId] = wxIds
                runCatching { applyFakeLikes(activity, snsInfo, snsId, wxIds, names) }
                    .onFailure { Log2.w("伪集赞应用失败：${it.message}") }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyFakeLikes(
        activity: Activity,
        snsInfo: Any,
        snsId: Long,
        wxIds: Set<String>,
        names: Map<String, String>,
    ) {
        val obj = snsObjectClass?.getDeclaredConstructor()?.newInstance() ?: return
        val attr = Refl.field(snsInfo, "field_attrBuf") as? ByteArray ?: return
        parseFrom?.invoke(obj, attr) ?: return

        val merged = mergeLikeList(obj, snsId, wxIds, names)
        setField(obj, "LikeUserList", merged)
        setField(obj, "LikeUserListCount", merged.size)
        setField(obj, "LikeCount", merged.size)

        val bytes = toByteArray?.invoke(obj) as? ByteArray ?: return
        val appliedOk = runCatching {
            snsInfo.javaClass.getMethod("setAttrBuf", ByteArray::class.java).invoke(snsInfo, bytes)
        }.isSuccess
        if (!appliedOk) setField(snsInfo, "field_attrBuf", bytes)
        applied[snsId] = wxIds

        refreshDetail(activity, merged, obj)
        persist(snsInfo)
        Log2.i("伪集赞：snsId=$snsId 已显示 ${merged.size} 个赞（伪赞 ${wxIds.size} 个）")
    }

    private fun mergeLikeList(
        snsObj: Any,
        snsId: Long,
        wxIds: Set<String>,
        names: Map<String, String>,
    ): LinkedList<Any> {
        @Suppress("UNCHECKED_CAST")
        val current = Refl.field(snsObj, "LikeUserList") as? MutableList<Any> ?: LinkedList()
        val oldFake = applied[snsId] ?: emptySet()
        val merged = LinkedList<Any>()
        for (user in current) {
            val wxId = readWxId(user)
            if (wxId == null || wxId !in oldFake) merged.add(user)
        }
        val cls = userClass
        if (cls != null) {
            for (wxId in wxIds) {
                val user = runCatching { cls.getDeclaredConstructor().newInstance() }.getOrNull() ?: continue
                runCatching { userWxField?.set(user, wxId) }
                runCatching { userNickField?.set(user, names[wxId] ?: wxId) }
                merged.add(user)
            }
        }
        return merged
    }

    private fun readWxId(user: Any): String? {
        userWxField?.let { field ->
            return runCatching { field.isAccessible = true; field.get(user) as? String }.getOrNull()
        }
        return Refl.stringField(user, "f289712d")
    }

    private fun refreshDetail(activity: Activity, likeList: List<Any>, snsObj: Any) {
        runCatching {
            val commentEmpty = (Refl.field(snsObj, "CommentUserList") as? Collection<*>)?.isEmpty() ?: true
            val method = findMethod(activity.javaClass) { m ->
                m.parameterTypes.size == 2 &&
                    Collection::class.java.isAssignableFrom(m.parameterTypes[0]) &&
                    m.parameterTypes[1] == Boolean::class.javaPrimitiveType
            }
            method?.isAccessible = true
            method?.invoke(activity, likeList, commentEmpty)
        }.onFailure { Log2.d { "伪集赞刷新详情失败：${it.message}" } }

        runCatching { activity.javaClass.getField("A").set(activity, likeList) }

        runCatching {
            val adapterField = findField(activity.javaClass) { f ->
                f.type.simpleName.contains("CommentListAdapter")
            } ?: return@runCatching
            adapterField.isAccessible = true
            val adapter = adapterField.get(activity) ?: return@runCatching
            val listField = adapter.javaClass.declaredFields.firstOrNull {
                it.type == LinkedList::class.java && it.name == "e"
            } ?: adapter.javaClass.declaredFields.firstOrNull {
                it.type == LinkedList::class.java && it.name != "d"
            } ?: adapter.javaClass.declaredFields.firstOrNull {
                it.type == LinkedList::class.java
            }
            listField?.isAccessible = true
            listField?.set(adapter, likeList)
            adapter.javaClass.getMethod("notifyDataSetChanged").invoke(adapter)
        }
    }

    private fun findMethod(cls: Class<*>, predicate: (Method) -> Boolean): Method? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            c.declaredMethods.firstOrNull(predicate)?.let { return it }
            c = c.superclass
        }
        return null
    }

    private fun findField(cls: Class<*>, predicate: (Field) -> Boolean): Field? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            c.declaredFields.firstOrNull(predicate)?.let { return it }
            c = c.superclass
        }
        return null
    }

    private fun persist(snsInfo: Any) {
        runCatching {
            val cl = Core.hostClassLoader ?: return@runCatching
            val storage = Class.forName("com.tencent.mm.plugin.sns.storage.l1", false, cl)
            val infoCls = Class.forName(SNS_INFO, false, cl)
            val snsId = snsInfo.javaClass.getMethod("getSnsId").invoke(snsInfo) as? String
                ?: return@runCatching
            storage.getMethod("d", String::class.java, infoCls).invoke(null, snsId, snsInfo)
        }.onFailure { Log2.d { "伪集赞持久化失败：${it.message}" } }
    }

    fun inject(table: String, values: ContentValues) {
        if (!Prefs.momentsFakeLikes() || table != "SnsInfo") return
        val snsId = (values.get("snsId") as? Number)?.toLong() ?: return
        val wxIds = selected[snsId] ?: return
        val obj = snsObjectClass?.getDeclaredConstructor()?.newInstance() ?: return
        val attr = values.getAsByteArray("attrBuf") ?: return
        runCatching {
            parseFrom?.invoke(obj, attr) ?: return@runCatching
            val merged = mergeLikeList(obj, snsId, wxIds, emptyMap())
            setField(obj, "LikeUserList", merged)
            setField(obj, "LikeUserListCount", merged.size)
            setField(obj, "LikeCount", merged.size)
            values.put("attrBuf", toByteArray?.invoke(obj) as ByteArray)
            Log2.i("已注入伪集赞：snsId=$snsId count=${wxIds.size}")
        }.onFailure { Log2.w("伪集赞注入失败：${it.message}") }
    }

    private fun setField(obj: Any, name: String, value: Any?) {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val field = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (field != null) {
                field.isAccessible = true
                runCatching { field.set(obj, value) }
                return
            }
            c = c.superclass
        }
    }
}
