package com.stay.hook

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.hook.MomentsForwardHook.SnsSnapshot
import java.lang.reflect.Field
import java.util.ArrayDeque
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

 









object MomentsForwardIconHook {

    private const val TAG = "MomentsForwardIcon"
    private const val TAG_ID = 0x53544649
    private const val TAG_KEY_BOUND = 0x5354464A
    private const val TAG_KEY_SNAPSHOT = 0x5354464B
    private const val TAG_KEY_POSITIONED = 0x5354464C
    private const val TAG_KEY_POS = 0x5354464D
    private const val TAG_KEY_BUTTON = 0x5354464E
    private const val TAG_KEY_AVATAR_COLUMN = 0x5354464F
    private const val TAG_KEY_BADGE = 0x53544650
    private const val TAG_KEY_STYLE = 0x53544651
    private const val AVATAR_VIEW_ID = 2131362512
    private const val SNS_INFO_CLASS = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private val ITEM_CLASSES = listOf(
        "fp4.o2",
        "com.tencent.mm.plugin.sns.ui.improve.compatibility.OldVersionItemView",
        "com.tencent.mm.plugin.sns.ui.improve.view.ImproveRepostView",
    )
    private const val LEGACY_MARKER = "[已拦截撤回]"
    private const val BADGE_ALPHA = 0.4f
    private const val BADGE_ICON_DP = 20
    private const val BADGE_TEXT_SIZE_SP = 8.5f
    private const val BADGE_FG = 0xFFC62828.toInt()
    private const val BADGE_BG = 0xFFFFEBEE.toInt()

    @Volatile
    private var installed = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val attached = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
    private val watchedLists = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val pendingScans = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val snsExtractorCache = ConcurrentHashMap<Class<*>, java.lang.reflect.Method>()
    private var snsInfoClass: Class<*>? = null

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        snsInfoClass = runCatching { Class.forName(SNS_INFO_CLASS, false, loader) }.getOrNull()
        val app = Core.app ?: return
        runCatching {
            val bind = hookItemBind(loader)
            if (bind == 0) {
                app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                    override fun onActivityStarted(activity: Activity) = Unit
                    override fun onActivityResumed(activity: Activity) {
                        if (!isMomentsActivity(activity)) return
                        mainHandler.post { attach(activity) }
                    }
                    override fun onActivityPaused(activity: Activity) = Unit
                    override fun onActivityStopped(activity: Activity) = Unit
                    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                    override fun onActivityDestroyed(activity: Activity) {
                        attached.remove(activity)
                    }
                })
            }
        }.onFailure { Log2.w("[$TAG] install failed: ${it.message}", it) }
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
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.momentsForward() && !Prefs.momentsEnabled()) return
                        val item = param.args.getOrNull(1) ?: return
                        val info = runCatching { item.javaClass.getMethod("n").invoke(item) }.getOrNull() ?: return
                        val snsInfo = extractSnsInfo(info) ?: return
                        val snsId = runCatching { field(snsInfo, "field_snsId") as? Number }
                            .getOrNull()?.toLong() ?: 0L
                        val timeline = runCatching { info.javaClass.getMethod("e1").invoke(info) }.getOrNull()
                            ?: runCatching { snsInfo.javaClass.getMethod("getTimeLine").invoke(snsInfo) }.getOrNull()
                        if (timeline != null && hasLegacyMarker(timeline)) {
                            if (snsId != 0L) MomentsInterceptStore.mark(snsId, 0L)
                            stripLegacyMarker(snsInfo, timeline, snsId)
                        }
                    }

                    override fun afterHookedMethod(param: HookParam) {
                        if (!Prefs.momentsForward() && !Prefs.momentsEnabled()) return
                        val itemView = param.thisObject as? ViewGroup ?: return
                        val activity = findActivity(itemView.context) ?: return
                        runCatching { bindItem(activity, itemView) }
                            .onFailure { Log2.w("[$TAG] hook bind failed: ${it.message}") }
                    }
                })
                1
            }.getOrDefault(0)
        }
        return count
    }

    private fun findActivity(context: android.content.Context): Activity? {
        var current: android.content.Context? = context
        while (current != null) {
            if (current is Activity) return current
            current = (current as? android.content.ContextWrapper)?.baseContext
        }
        return null
    }

    private fun isMomentsActivity(activity: Activity): Boolean {
        val name = activity.javaClass.name
        return name.contains("ImproveSnsTimelineUI") || name.contains("SnsTimeLineUI") ||
            name.contains("SnsUserUI") || name.contains("SnsTimelineUI")
    }

    private fun attach(activity: Activity) {
        if (!attached.add(activity)) return
        val decor = activity.window?.decorView as? ViewGroup ?: return
        decor.viewTreeObserver.addOnGlobalLayoutListener {
            val forward = Prefs.momentsForward()
            val badge = Prefs.momentsEnabled() && Prefs.noticeBadge()
            if (!forward && !badge) {
                hideIcons(decor)
                return@addOnGlobalLayoutListener
            }
            if (!forward) hideForwardIcons(decor)
            runCatching { discoverLists(activity, decor) }
                .onFailure { Log2.w("[$TAG] discover failed: ${it.message}") }
        }
        decor.post { runCatching { discoverLists(activity, decor) } }
    }

    private fun discoverLists(activity: Activity, decor: ViewGroup) {
        val queue = ArrayDeque<View>()
        queue += decor
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v is ViewGroup && v.javaClass.name.contains("RecyclerView")) {
                if (watchedLists.add(v)) {
                    v.viewTreeObserver.addOnGlobalLayoutListener {
                        if (Prefs.momentsForward() || Prefs.momentsEnabled()) postScan(activity, v)
                    }
                    v.post { if (Prefs.momentsForward() || Prefs.momentsEnabled()) scanList(activity, v) }
                }
                continue
            }
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 60)) queue += v.getChildAt(i)
            }
        }
    }

     
    private fun postScan(activity: Activity, list: ViewGroup) {
        if (!pendingScans.add(list)) return
        list.post {
            pendingScans.remove(list)
            if (!Prefs.momentsForward() && !Prefs.momentsEnabled()) return@post
            scanList(activity, list)
        }
    }

    private fun hideIcons(decor: ViewGroup) {
        val queue = ArrayDeque<View>()
        queue += decor
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v.tag == TAG_ID) v.visibility = View.GONE
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 80)) queue += v.getChildAt(i)
            }
        }
    }

    private fun hideForwardIcons(decor: ViewGroup) {
        val queue = ArrayDeque<View>()
        queue += decor
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v is ImageView && v.tag == TAG_ID) v.visibility = View.GONE
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 80)) queue += v.getChildAt(i)
            }
        }
    }

    private fun scanList(activity: Activity, list: ViewGroup) {
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i) as? ViewGroup ?: continue
            runCatching { bindItem(activity, child) }
                .onFailure { Log2.w("[$TAG] bind failed: ${it.message}") }
        }
    }

    private fun bindItem(activity: Activity, itemView: ViewGroup): Boolean {
        val info = resolveImproveInfo(itemView) ?: return false
        val snsInfo = extractSnsInfo(info) ?: return false
        if (runCatching { snsInfo.javaClass.getMethod("isAd").invoke(snsInfo) as? Boolean }.getOrNull() == true) {
            return false
        }
        val snsId = runCatching { field(snsInfo, "field_snsId") as? Number }.getOrNull()?.toLong() ?: 0L
        val key = runCatching { snsInfo.javaClass.getMethod("getSnsId").invoke(snsInfo) as? String }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching { field(snsInfo, "field_snsId")?.toString() }.getOrNull()
            ?: Integer.toHexString(System.identityHashCode(snsInfo))
        val timeline = runCatching { info.javaClass.getMethod("e1").invoke(info) }.getOrNull()
            ?: runCatching { snsInfo.javaClass.getMethod("getTimeLine").invoke(snsInfo) }.getOrNull()
        val legacy = timeline != null && hasLegacyMarker(timeline)
        if (legacy) {
            if (snsId != 0L) MomentsInterceptStore.mark(snsId, 0L)
            if (timeline != null) stripLegacyMarker(snsInfo, timeline, snsId)
            refreshLegacyViews(itemView)
        }
        val intercepted = snsId != 0L && MomentsInterceptStore.isIntercepted(snsId)
        val forward = Prefs.momentsForward()
        val badgeVisible = intercepted && Prefs.momentsEnabled() && Prefs.noticeBadge()
        val existingButton = itemView.getTag(TAG_KEY_BUTTON) as? ImageView
        val existingBadge = itemView.getTag(TAG_KEY_BADGE) as? TextView
        if (!forward && !badgeVisible) {
            existingButton?.visibility = View.GONE
            existingBadge?.visibility = View.GONE
            return true
        }
        val avatar = findAvatar(itemView) ?: return false
        val column = ensureAvatarColumn(itemView, avatar)
        if (forward) {
            val btn = ensureButton(itemView, column)
            val prevKey = btn.getTag(TAG_KEY_BOUND)
            if (prevKey != key || btn.getTag(TAG_KEY_SNAPSHOT) == null) {
                val localId = runCatching { field(info, "field_stringSeq") as? String }.getOrNull()
                    ?: runCatching { field(snsInfo, "field_stringSeq") as? String }.getOrNull()
                btn.setTag(TAG_KEY_SNAPSHOT, SnsSnapshot(activity, snsInfo, timeline, localId, itemView))
                btn.setTag(TAG_KEY_BOUND, key)
                btn.setTag(TAG_KEY_POSITIONED, key)
            }
            btn.visibility = View.VISIBLE
        } else {
            existingButton?.visibility = View.GONE
        }
        updateBadge(itemView, column, snsId, badgeVisible)
        return true
    }

    private fun refreshLegacyViews(root: ViewGroup) {
        val queue = ArrayDeque<View>()
        queue += root
        while (queue.isNotEmpty()) {
            val view = queue.removeFirst()
            if (view is TextView) {
                val text = view.text?.toString()
                if (text != null && text.contains(LEGACY_MARKER)) {
                    view.text = text.replace(LEGACY_MARKER, "").trimStart()
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until min(view.childCount, 80)) queue += view.getChildAt(i)
            }
        }
    }

    private fun hasLegacyMarker(timeline: Any): Boolean {
        val desc = runCatching { field(timeline, "ContentDesc") as? String }.getOrNull() ?: return false
        return desc.contains(LEGACY_MARKER)
    }

    private fun stripLegacyMarker(snsInfo: Any, timeline: Any, snsId: Long) {
        runCatching {
            val descField = SnsSqliteBridge.findField(timeline.javaClass, "ContentDesc") ?: return
            val desc = descField.get(timeline) as? String ?: return
            if (!desc.contains(LEGACY_MARKER)) return
            descField.isAccessible = true
            descField.set(timeline, desc.replace(LEGACY_MARKER, "").trimStart())
            val bytes = runCatching {
                timeline.javaClass.getMethod("toByteArray").invoke(timeline) as? ByteArray
            }.getOrNull() ?: return
            val contentField = SnsSqliteBridge.findField(snsInfo.javaClass, "field_content") ?: return
            contentField.isAccessible = true
            contentField.set(snsInfo, bytes)
            SnsSqliteBridge.findField(snsInfo.javaClass, "contentByteMd5")?.let {
                it.isAccessible = true
                it.set(snsInfo, null)
            }
            if (snsId != 0L) updateSnsDbContent(snsId, bytes)
        }
    }

    private fun updateSnsDbContent(snsId: Long, bytes: ByteArray) {
        runCatching {
            val app = Core.app ?: return
            val base = java.io.File(app.dataDir, "MicroMsg")
            val dbFile = base.listFiles()?.asSequence()
                ?.map { java.io.File(it, "SnsMicroMsg.db") }
                ?.filter { it.isFile }
                ?.maxByOrNull { it.lastModified() }
                ?: return
            val db = android.database.sqlite.SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
            )
            db.use {
                it.execSQL(
                    "UPDATE SnsInfo SET content=? WHERE snsId=?",
                    arrayOf<Any>(bytes, snsId),
                )
            }
        }
    }

    private fun updateBadge(itemView: ViewGroup, column: ViewGroup, snsId: Long, visible: Boolean) {
        val existing = itemView.getTag(TAG_KEY_BADGE) as? TextView
        if (!visible) {
            existing?.visibility = View.GONE
            return
        }
        val badge = existing?.takeIf { it.parent === column } ?: createBadge(itemView, column)
        val ctx = badge.context
        val alpha = (255 * BADGE_ALPHA).toInt()
        val icon = Prefs.badgeType() == Prefs.BADGE_TYPE_ICON
        val label = Prefs.getString(Prefs.NOTICE_LABEL)?.takeIf { it.isNotBlank() } ?: "已拦截"
        val width = column.layoutParams?.width?.takeIf { it > 0 } ?: dp(ctx, 42)
        val styleKey = if (icon) "i|$alpha" else "t|$alpha|$label|$width"
        if (badge.getTag(TAG_KEY_STYLE) != styleKey) {
            badge.setTag(TAG_KEY_STYLE, styleKey)
            if (icon) {
                badge.text = "撤"
                badge.textSize = 10f
                badge.typeface = Typeface.DEFAULT_BOLD
                badge.gravity = Gravity.CENTER
                badge.includeFontPadding = false
                badge.maxLines = 1
                badge.ellipsize = null
                badge.setPadding(0, 0, 0, 0)
                badge.setTextColor(Color.argb(alpha, 255, 255, 255))
                badge.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(
                        Color.argb(
                            alpha,
                            Color.red(BADGE_FG),
                            Color.green(BADGE_FG),
                            Color.blue(BADGE_FG),
                        ),
                    )
                }
                val size = dp(ctx, BADGE_ICON_DP)
                badge.layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(ctx, 2)
                }
            } else {
                badge.text = label
                badge.textSize = BADGE_TEXT_SIZE_SP
                badge.typeface = Typeface.DEFAULT_BOLD
                badge.gravity = Gravity.CENTER
                badge.includeFontPadding = false
                badge.maxLines = 2
                badge.ellipsize = TextUtils.TruncateAt.END
                badge.setPadding(dp(ctx, 3), dp(ctx, 2), dp(ctx, 3), dp(ctx, 2))
                badge.setTextColor(
                    Color.argb(
                        alpha,
                        Color.red(BADGE_FG),
                        Color.green(BADGE_FG),
                        Color.blue(BADGE_FG),
                    ),
                )
                badge.background = GradientDrawable().apply {
                    cornerRadius = dp(ctx, 6).toFloat()
                    setColor(
                        Color.argb(
                            alpha,
                            Color.red(BADGE_BG),
                            Color.green(BADGE_BG),
                            Color.blue(BADGE_BG),
                        ),
                    )
                }
                badge.layoutParams = LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(ctx, 2)
                }
            }
        }
        badge.visibility = View.VISIBLE
    }

    private fun createBadge(itemView: ViewGroup, column: ViewGroup): TextView {
        val badge = TextView(column.context).apply {
            tag = TAG_ID
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }
        itemView.setTag(TAG_KEY_BADGE, badge)
        column.addView(badge)
        return badge
    }

    private fun dp(ctx: android.content.Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

     
    private fun ensureAvatarColumn(itemView: ViewGroup, avatar: View): ViewGroup {
        val cached = itemView.getTag(TAG_KEY_AVATAR_COLUMN) as? LinearLayout
        if (cached != null && avatar.parent === cached) return cached
        val parent = avatar.parent as? ViewGroup ?: return itemView
        val index = parent.indexOfChild(avatar).coerceAtLeast(0)
        val ctx = itemView.context
        val density = ctx.resources.displayMetrics.density
        val avatarLp = avatar.layoutParams
        val avatarW = when {
            avatarLp != null && avatarLp.width > 0 -> avatarLp.width
            avatar.width > 0 -> avatar.width
            else -> (42f * density).toInt()
        }
        val avatarH = when {
            avatarLp != null && avatarLp.height > 0 -> avatarLp.height
            avatar.height > 0 -> avatar.height
            else -> avatarW
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = if (parent is LinearLayout) {
                LinearLayout.LayoutParams(avatarW, ViewGroup.LayoutParams.WRAP_CONTENT).also { lp ->
                    if (avatarLp is ViewGroup.MarginLayoutParams) {
                        lp.setMargins(
                            avatarLp.leftMargin,
                            avatarLp.topMargin,
                            avatarLp.rightMargin,
                            avatarLp.bottomMargin,
                        )
                    }
                    if (avatarLp is LinearLayout.LayoutParams) lp.gravity = avatarLp.gravity
                }
            } else {
                ViewGroup.LayoutParams(avatarW, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        parent.removeView(avatar)
        column.addView(
            avatar,
            LinearLayout.LayoutParams(avatarW, avatarH).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        parent.addView(column, index.coerceAtMost(parent.childCount))
        itemView.setTag(TAG_KEY_AVATAR_COLUMN, column)
        return column
    }

     
    private fun resolveImproveInfo(itemView: ViewGroup): Any? {
        val data = runCatching {
            itemView.javaClass.getMethod("getData").invoke(itemView)
        }.getOrNull()
        if (data != null) {
            runCatching { data.javaClass.getMethod("n").invoke(data) }
                .getOrNull()?.let { return it }
        }
        val interaction = findInteractionLayout(itemView)
        if (interaction != null) {
            runCatching { interaction.javaClass.getMethod("getSnsInfo").invoke(interaction) }
                .getOrNull()?.let { return it }
        }
        return null
    }

    private fun extractSnsInfo(improve: Any): Any? {
        val target = snsInfoClass ?: return null
        if (target.isInstance(improve)) return improve
        val cls = improve.javaClass
        val cached = snsExtractorCache[cls]
        if (cached != null) {
            return runCatching { cached.invoke(improve) }.getOrNull()
        }
        val method = runCatching { cls.getMethod("X0") }.getOrNull()
            ?.takeIf { it.parameterTypes.isEmpty() && target.isAssignableFrom(it.returnType) }
            ?: cls.methods.firstOrNull {
                it.parameterTypes.isEmpty() && target.isAssignableFrom(it.returnType)
            } ?: return null
        snsExtractorCache[cls] = method
        return runCatching { method.invoke(improve) }.getOrNull()
    }

    private fun findInteractionLayout(root: ViewGroup): View? {
        val queue = ArrayDeque<View>()
        queue += root
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v.javaClass.name.contains("ImproveInteractionLayout")) return v
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 60)) queue += v.getChildAt(i)
            }
        }
        return null
    }

    private fun ensureButton(itemView: ViewGroup, column: ViewGroup): ImageView {
        val existing = itemView.getTag(TAG_KEY_BUTTON) as? ImageView
        if (existing != null && existing.parent === column) return existing
        val density = column.resources.displayMetrics.density
        val size = (24f * density).toInt()
        val btn = ImageView(column.context).apply {
            tag = TAG_ID
            isClickable = true
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { v ->
                val snapshot = v.getTag(TAG_KEY_SNAPSHOT) as? SnsSnapshot ?: return@setOnClickListener
                if (!Prefs.momentsForward()) return@setOnClickListener
                MomentsForwardMedia.forwardToFriends(snapshot, MomentsForwardHook.symbols)
            }
            setOnLongClickListener { v ->
                val snapshot = v.getTag(TAG_KEY_SNAPSHOT) as? SnsSnapshot ?: return@setOnLongClickListener true
                if (!Prefs.momentsForward()) return@setOnLongClickListener true
                Toast.makeText(v.context, "打开朋友圈编辑…", Toast.LENGTH_SHORT).show()
                MomentsForwardMedia.repost(snapshot, MomentsForwardHook.symbols)
                true
            }
        }
        styleButton(btn)
        val lp = LinearLayout.LayoutParams(size, size).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = (4f * density).toInt()
            bottomMargin = (2f * density).toInt()
        }
        itemView.setTag(TAG_KEY_BUTTON, btn)
        column.addView(btn, lp)
        return btn
    }

    private fun styleButton(btn: ImageView) {
        val ctx = btn.context
        val tv = TypedValue()
        var bgLum = 255
        if (ctx.theme.resolveAttribute(android.R.attr.colorBackground, tv, true)) {
            val c = tv.data
            bgLum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        val sysNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = sysNight || bgLum < 128

        val bg = if (dark) 0x1FFFFFFF else 0x0D000000
        val fg = if (dark) Color.parseColor("#989DA8") else Color.parseColor("#8A8F99")
        val density = ctx.resources.displayMetrics.density
        btn.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 8f * density
            setColor(bg)
        }
        val resId = runCatching {
            ctx.resources.getIdentifier("icons_filled_share", "drawable", "com.tencent.mm")
        }.getOrDefault(0)
        val hostIcon = if (resId != 0) runCatching {
            @Suppress("DEPRECATION")
            ctx.resources.getDrawable(resId, ctx.theme)?.mutate()
        }.getOrNull() else null
        if (hostIcon != null) {
            hostIcon.setColorFilter(fg, PorterDuff.Mode.SRC_IN)
            btn.setImageDrawable(hostIcon)
        } else {
            btn.setImageDrawable(ForwardArrowDrawable(fg, density))
        }
        val pad = (3f * density).toInt()
        btn.setPadding(pad, pad, pad, pad)
        btn.scaleType = ImageView.ScaleType.FIT_CENTER
        btn.contentDescription = "转发给好友"
    }

    private fun findAvatar(root: ViewGroup): View? {
        val queue = ArrayDeque<View>()
        queue += root
        val density = root.resources.displayMetrics.density
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            if (v.id == AVATAR_VIEW_ID || v.javaClass.name.contains("SnsAvatarImageView")) return v
            if (v is ImageView && v.width > 0 && v.height > 0 &&
                v.width in (40f * density).toInt()..(80f * density).toInt() &&
                v.height in (40f * density).toInt()..(80f * density).toInt()
            ) {
                val loc = IntArray(2)
                val rLoc = IntArray(2)
                v.getLocationInWindow(loc)
                root.getLocationInWindow(rLoc)
                if (loc[0] - rLoc[0] < 120 * density) return v
            }
            if (v is ViewGroup) {
                for (i in 0 until min(v.childCount, 40)) queue += v.getChildAt(i)
            }
        }
        return null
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

    private class ForwardArrowDrawable(
        color: Int,
        density: Float,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val path = Path().apply {
                moveTo(w * 0.18f, h * 0.62f)
                quadTo(w * 0.48f, h * 0.24f, w * 0.82f, h * 0.38f)
                moveTo(w * 0.66f, h * 0.22f)
                lineTo(w * 0.82f, h * 0.38f)
                lineTo(w * 0.65f, h * 0.54f)
            }
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
