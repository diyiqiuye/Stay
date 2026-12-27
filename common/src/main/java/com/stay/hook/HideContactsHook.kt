package com.stay.hook

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.core.Refl
import com.stay.dex.Descriptor
import com.stay.dex.DexKitLoader
import com.stay.dex.Symbols
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

object HideContactsHook {

    private const val TAG = "HideContacts"
    private const val TRIPLE_TAP_WINDOW_MS = 500L

    @Volatile
    private var installed = false

    @Volatile
    private var temporarilyShown = false

    @Volatile
    private var convStorage: Any? = null

    @Volatile
    private var notifyMethod: Method? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hookedFooters = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    @Volatile
    private var titleTapCount = 0

    @Volatile
    private var titleLastTapAt = 0L

    private const val GROUP_COUNT_PREFIX =
        "select count(username) from rcontact where type & 1 !=0 and type & 32 =0 and type & 8 =0 and verifyflag & 8 = 0"
    private const val CONTACT_COUNT_BARE_OR_TAIL = "or username = 'weixin'"

    private fun hiddenNow(): Set<String> =
        if (!Prefs.hideContactsEnabled() || temporarilyShown) emptySet() else Prefs.hiddenContacts()

    private fun isHiddenNow(username: String): Boolean =
        username.isNotEmpty() && username in hiddenNow()

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        Db.addQueryRewriter { sql -> rewriteSql(sql) }
        hookFts(loader)
        hookListHooks(loader)
        hookBlockHooks(loader)
        hookInputBar(loader)
        hookTripleTapTitle(loader)
        hookTitleTouch(loader)
        mainHandler.post { currentLauncherActivity()?.let { installTitleTripleTap(it) } }
        Log2.i("[$TAG] installed enabled=${Prefs.hideContactsEnabled()} hidden=${hiddenNow().size}")
    }

    private fun rewriteSql(sql: String): String? {
        val hidden = hiddenNow()
        if (hidden.isEmpty()) return null
        val lower = sql.lowercase()
        if (lower.contains("from snsinfo") && Prefs.hideContactsSurfaceMoments()) {
            rewriteMomentsFeed(sql, hidden)?.let { return it }
        }
        val condition: String
        val surfaceOk: Boolean
        when {
            looksLikeConversationListQuery(lower) -> {
                condition = "rconversation.username NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceConversations()
            }
            looksLikeConversationSearchQuery(lower) -> {
                condition = "rconversation.username NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceSearch()
            }
            looksLikeContactSelectorQuery(lower) -> {
                condition = "rcontact.username NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceContacts()
            }
            looksLikeNewFriendsQuery(lower) -> {
                condition = "talker NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceNewFriends()
            }
            looksLikeUnreadCountQuery(lower) -> {
                condition = "rconversation.username NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceUnread()
            }
            lower.contains("from snscomment") -> {
                condition = "talker NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceMomentsInline()
            }
            looksLikeGroupCountQuery(lower) -> {
                condition = "rcontact.username NOT IN (${hidden.toSqlList()})"
                surfaceOk = Prefs.hideContactsSurfaceContacts()
            }
            else -> return null
        }
        if (!surfaceOk) return null
        return injectCondition(sql, condition)
    }

    private fun looksLikeConversationListQuery(lower: String): Boolean {
        if (!lower.contains("select") || !lower.contains("from rconversation")) return false
        return lower.contains("conversationtime") && lower.contains("unreadcount") && lower.contains("digestuser")
    }

    private fun looksLikeConversationSearchQuery(lower: String): Boolean {
        if (!lower.contains("select") || !lower.contains("from rconversation")) return false
        if (!lower.contains(" like ") || !lower.contains(" where ")) return false
        if (lower.contains("username = ?") || lower.contains("username=?")) return false
        if (lower.contains("username='") || lower.contains("username = '")) return false
        if (lower.contains("username not in")) return false
        return true
    }

    private fun looksLikeContactSelectorQuery(lower: String): Boolean {
        if (!lower.contains("select") || !lower.contains("from rcontact")) return false
        if (!lower.contains("pyinitial") && !lower.contains("quanpin")) return false
        if (lower.contains("where rowid=") || lower.contains("encryptusername=")) return false
        return lower.contains(" order by ")
    }

    private fun looksLikeNewFriendsQuery(lower: String): Boolean {
        if (!lower.contains("select") || !lower.contains("from fmessage_conversation")) return false
        return !lower.contains("encrypttalker=")
    }

    private fun looksLikeUnreadCountQuery(lower: String): Boolean {
        if (!lower.contains("select") || !lower.contains("rconversation")) return false
        return lower.contains("unreadcount > 0")
    }

    private fun looksLikeGroupCountQuery(lower: String): Boolean =
        lower.startsWith(GROUP_COUNT_PREFIX) && !lower.contains(CONTACT_COUNT_BARE_OR_TAIL)

    private fun rewriteMomentsFeed(sql: String, hidden: Set<String>): String? {
        if (!sql.contains("from SnsInfo", false)) return null
        if (sql.contains("SnsInfo.userName=", false)) return null
        if (sql.contains("SnsInfo.userName not in", true)) return null
        val filter = " AND SnsInfo.userName NOT IN (${hidden.toSqlList()}) "
        val raw = "(sourceType & 2 != 0 )"
        val enhanced = "(1=1)"
        return when {
            sql.contains(raw) -> sql.replaceFirst(raw, raw + filter)
            sql.contains(enhanced) -> sql.replaceFirst(enhanced, enhanced + filter)
            else -> null
        }
    }

    private fun injectCondition(sql: String, condition: String): String {
        val insertionPoint = listOf(" order by ", " group by ", " limit ")
            .map { sql.indexOf(it, ignoreCase = true) }
            .filter { it >= 0 }
            .minOrNull() ?: sql.length
        val head = sql.substring(0, insertionPoint)
        val tail = sql.substring(insertionPoint)
        val connector = if (head.contains(" where ", ignoreCase = true)) " AND " else " WHERE "
        return "$head$connector$condition$tail"
    }

    private fun Set<String>.toSqlList(): String =
        joinToString(",") { "'${it.replace("'", "''")}'" }

    private fun hookFts(loader: ClassLoader) {
        for (name in listOf("com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase")) {
            val clazz = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            for (m in clazz.declaredMethods) {
                if (m.name != "rawQueryWithFactory" || m.parameterTypes.size < 2) continue
                if (m.parameterTypes[1] != String::class.java) continue
                runCatching {
                    Hooks.hookMethod(m, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            val hidden = hiddenNow()
                            if (hidden.isEmpty() || !Prefs.hideContactsSurfaceSearch()) return
                            val sql = param.args.getOrNull(1) as? String ?: return
                            rewriteFtsSql(sql, hidden)?.let { param.args[1] = it }
                        }
                    })
                }.onFailure { Log2.d { "[$TAG] hook rawQueryWithFactory failed: ${it.message}" } }
            }
        }
    }

    private fun rewriteFtsSql(sql: String, hidden: Set<String>): String? {
        val list = hidden.toSqlList()
        if (sql.startsWith("SELECT FTS5MetaServiceNotify.docid, type, subtype, entity_id, aux_index,")) {
            return wrapWithNotIn(sql, "talker", list)
        }
        if (sql.contains("FTS5ChatRoomMembers")) {
            val filter = "chatroom NOT IN ($list) AND member NOT IN ($list)"
            if (sql.contains("FTS5ChatRoomMembers ON (aux_index = chatroom)")) {
                return sql.replace(
                    "FTS5ChatRoomMembers ON (aux_index = chatroom)",
                    "FTS5ChatRoomMembers ON (aux_index = chatroom AND $filter)",
                )
            }
            if (sql.contains("FROM FTS5ChatRoomMembers, ") && !sql.contains(';')) {
                return injectCondition(sql, filter)
            }
            return null
        }
        val lower = sql.lowercase()
        if (!lower.contains("fts5meta") && !lower.contains("aux_index")) return null
        if (Regex("aux_index\\s*=\\s*[?']", RegexOption.IGNORE_CASE).containsMatchIn(sql)) return null
        return wrapWithNotIn(sql, "aux_index", list)
    }

    private fun wrapWithNotIn(sql: String, column: String, list: String): String =
        "SELECT * FROM (${sql.removeSuffix(";")}) AS a WHERE $column NOT IN ($list);"

    private fun hookListHooks(loader: ClassLoader) {
        if (!DexKitLoader.ensureLoaded()) return
        val bridge = runCatching { DexKitBridge.create(loader, true) }.getOrNull() ?: return
        try {
            hookMvvmList(bridge, loader, "com.tencent.mm.ui.contact.address.AddressLiveList", "AddressLiveList")
            hookMvvmList(bridge, loader, "com.tencent.mm.ui.chatting.atsomeone.AtSomeoneLiveList", "AtSomeoneLiveList")
            hookGroupMembers(bridge, loader)
            hookFavorites(bridge, loader)
            hookContactCount(bridge, loader)
        } catch (t: Throwable) {
            Log2.w("[$TAG] dex list hooks failed: ${t.message}", t)
        } finally {
            runCatching { bridge.close() }
        }
    }

    private fun hookMvvmList(bridge: DexKitBridge, loader: ClassLoader, className: String, label: String) {
        val data = runCatching {
            bridge.findMethod {
                matcher {
                    declaredClass = className
                    usingEqStrings("snapshotList")
                }
            }.firstOrNull()
        }.getOrNull() ?: return
        val method = resolve(loader, data) ?: return
        Hooks.hookMethod(method, object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!Prefs.hideContactsSurfaceContacts()) return
                val hidden = hiddenNow()
                if (hidden.isEmpty()) return
                val contacts = param.args.getOrNull(0) as? List<*> ?: return
                if (contacts.isEmpty()) return
                val sample = contacts.firstNotNullOfOrNull { it } ?: return
                val infoField = findFieldByType(sample.javaClass) { it.name.startsWith("com.tencent.mm.storage") } ?: return
                val usernameField = findFieldByName(infoField.type, "field_username") ?: return
                val kept = contacts.filterNot { entry ->
                    val info = entry?.let { runCatching { infoField.get(it) }.getOrNull() } ?: return@filterNot false
                    val username = runCatching { usernameField.get(info) as? String }.getOrNull() ?: return@filterNot false
                    username in hidden
                }
                if (kept.size != contacts.size) param.args[0] = ArrayList(kept)
            }
        })
    }

    private fun hookGroupMembers(bridge: DexKitBridge, loader: ClassLoader) {
        val see = runCatching {
            bridge.findMethod {
                matcher {
                    declaredClass { usingEqStrings("MicroMsg.SeeRoomMemberUI") }
                    paramTypes("java.util.List")
                    returnType = "void"
                }
            }.firstOrNull()
        }.getOrNull()?.let { resolve(loader, it) }
        if (see != null) {
            Hooks.hookMethod(see, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.hideContactsSurfaceGroupMembers()) return
                    filterStringListArg(param, 0, before = true)
                }
            })
        }
        val select = runCatching {
            bridge.findMethod {
                matcher {
                    declaredClass = "com.tencent.mm.chatroom.ui.SelectMemberUI"
                    paramCount = 0
                    returnType = "java.util.List"
                }
            }.firstOrNull()
        }.getOrNull()?.let { resolve(loader, it) }
        if (select != null) {
            Hooks.hookMethod(select, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.hideContactsSurfaceGroupMembers()) return
                    val hidden = hiddenNow()
                    if (hidden.isEmpty()) return
                    val members = param.result as? List<*> ?: return
                    val filtered = members.filterNot { it is String && it in hidden }
                    if (filtered.size != members.size) param.result = ArrayList(filtered)
                }
            })
        }
    }

    private fun filterStringListArg(param: HookParam, index: Int, before: Boolean) {
        val hidden = hiddenNow()
        if (hidden.isEmpty()) return
        val members = param.args.getOrNull(index) as? List<*> ?: return
        val filtered = members.filterNot { it is String && it in hidden }
        if (filtered.size != members.size) param.args[index] = ArrayList(filtered)
    }

    private fun hookFavorites(bridge: DexKitBridge, loader: ClassLoader) {
        val data = runCatching {
            bridge.findMethod {
                matcher {
                    usingEqStrings("MicroMsg.FavoriteAdapter")
                    paramTypes("java.util.List")
                    returnType = "void"
                }
            }.firstOrNull()
        }.getOrNull() ?: return
        val method = resolve(loader, data) ?: return
        Hooks.hookMethod(method, object : HookCallback() {
            override fun beforeHookedMethod(param: HookParam) {
                if (!Prefs.hideContactsSurfaceFavorites()) return
                val hidden = hiddenNow()
                if (hidden.isEmpty()) return
                val items = param.args.getOrNull(0) as? List<*> ?: return
                if (items.isEmpty()) return
                val sample = items.firstNotNullOfOrNull { it } ?: return
                val fromField = findFieldByName(sample.javaClass, "field_fromUser") ?: return
                val filtered = items.filterNot { item ->
                    val from = item?.let { runCatching { fromField.get(it) as? String }.getOrNull() } ?: return@filterNot false
                    from in hidden
                }
                if (filtered.size != items.size) param.args[0] = ArrayList(filtered)
            }
        })
    }

    private fun hookContactCount(bridge: DexKitBridge, loader: ClassLoader) {
        val data = runCatching {
            bridge.findMethod {
                matcher {
                    usingEqStrings(
                        "MicroMsg.ContactStorage",
                        "getNormalContactCount, sql:%s, result:%d, includeBlack:%s, time:%d",
                    )
                }
            }.firstOrNull()
        }.getOrNull() ?: return
        val method = resolve(loader, data) ?: return
        Hooks.hookMethod(method, object : HookCallback() {
            override fun afterHookedMethod(param: HookParam) {
                if (!Prefs.hideContactsSurfaceContacts()) return
                val hidden = hiddenNow()
                if (hidden.isEmpty()) return
                val total = param.result as? Int ?: return
                val includeBlack = param.args.getOrNull(0) == true
                val excluded = buildSet {
                    addAll(stringArray(param.args.getOrNull(1)))
                    addAll(stringArray(param.args.getOrNull(2)))
                    remove("weixin")
                }
                val hiddenNormal = countHiddenNormal(hidden, includeBlack, excluded)
                if (hiddenNormal > 0) param.result = (total - hiddenNormal).coerceAtLeast(0)
            }
        })
    }

    private fun countHiddenNormal(hidden: Set<String>, includeBlack: Boolean, excluded: Set<String>): Int {
        val blacklist = if (includeBlack) "" else "and type & 8 = 0 "
        val excludedClause = if (excluded.isEmpty()) "" else "and username not in (${excluded.toSqlList()}) "
        val sql = "select count(username) from rcontact " +
            "where username in (${hidden.toSqlList()}) " +
            "and ( ( type & 1 != 0 and type & 32 = 0 $blacklist" +
            "and verifyFlag & 8 = 0 and username not like '%@%' " +
            "$excludedClause) or username = 'weixin' )"
        return runCatching { Db.queryStrings(sql).firstOrNull()?.toIntOrNull() ?: 0 }.getOrDefault(0)
    }

    private fun stringArray(arg: Any?): List<String> =
        (arg as? Array<*>)?.mapNotNull { it as? String }.orEmpty()

    private fun hookBlockHooks(loader: ClassLoader) {
        hookOnCreateFinish(loader, "com.tencent.mm.ui.chatting.ChattingUI", "Chat_User") {
            Prefs.hideContactsSurfaceBlockChat()
        }
        hookOnCreateFinish(loader, "com.tencent.mm.plugin.profile.ui.ContactInfoUI", "Contact_User") {
            Prefs.hideContactsSurfaceBlockProfile()
        }
    }

    fun toggleTemporarilyShown(context: Context) {
        if (temporarilyShown) {
            temporarilyShown = false
            toast(context, "已恢复隐藏联系人")
        } else {
            temporarilyShown = true
            toast(context, "已临时显示隐藏联系人")
        }
        refreshConversationList()
    }

    fun setTemporarilyShown(shown: Boolean) {
        if (temporarilyShown == shown) return
        temporarilyShown = shown
        refreshConversationList()
    }

    private fun toast(context: Context, text: String) {
        runCatching {
            Toast.makeText(context.applicationContext ?: context, text, Toast.LENGTH_SHORT).show()
        }
    }

    private fun hookInputBar(loader: ClassLoader) {
        val footerClass = runCatching {
            Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter", false, loader)
        }.getOrNull() ?: return
        val onAttached = findMethodInHierarchy(
            footerClass,
            "onAttachedToWindow",
            emptyArray(),
            "android.view.View",
        )
        if (onAttached != null) {
            runCatching {
                Hooks.hookMethod(onAttached, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val footer = param.thisObject as? View ?: return
                        attachInputWatcher(footer)
                    }
                })
                Log2.i("[$TAG] input command hook installed: ${onAttached.declaringClass.simpleName}.${onAttached.name}")
            }.onFailure { Log2.w("[$TAG] input command hook failed: ${it.message}") }
            return
        }
        var hooked = 0
        for (ctor in footerClass.declaredConstructors) {
            runCatching {
                Hooks.hookMethod(ctor, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val footer = param.thisObject as? View ?: return
                        footer.post { attachInputWatcher(footer) }
                    }
                })
                hooked++
            }
        }
        Log2.i("[$TAG] input command hook via constructors=$hooked")
    }

    private fun attachInputWatcher(footer: View) {
        if (!hookedFooters.add(footer)) return
        val input = findInputField(footer)
        if (input == null) {
            Log2.w("[$TAG] input field not found for ${footer.javaClass.name}")
            return
        }
        Log2.i("[$TAG] input watcher attached: ${input.javaClass.name}")
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (!Prefs.hideContactsEnabled()) return
                val text = s?.toString() ?: return
                when (text) {
                    "#show" -> {
                        Log2.i("[$TAG] input command #show")
                        clearFooterInput(footer)
                        if (temporarilyShown) {
                            toast(footer.context, "隐藏联系人已处于临时显示状态")
                            return
                        }
                        temporarilyShown = true
                        toast(footer.context, "已临时显示隐藏联系人，输入 #hide 恢复隐藏")
                        refreshConversationList()
                    }
                    "#hide" -> {
                        Log2.i("[$TAG] input command #hide")
                        clearFooterInput(footer)
                        if (!temporarilyShown) {
                            toast(footer.context, "没有需要恢复的隐藏联系人")
                            return
                        }
                        temporarilyShown = false
                        toast(footer.context, "已恢复隐藏联系人")
                        refreshConversationList()
                    }
                }
            }
        }
        runCatching {
            input.javaClass.getMethod("addTextChangedListener", TextWatcher::class.java).invoke(input, watcher)
        }.onFailure { Log2.d { "[$TAG] attach input watcher failed: ${it.message}" } }
    }

    private fun findInputField(footer: View): Any? {
        var c: Class<*>? = footer.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                val type = f.type
                if (type.isInterface && type.declaredMethods.any { it.name == "addTextChangedListener" }) {
                    f.isAccessible = true
                    val value = runCatching { f.get(footer) }.getOrNull()
                    if (value != null) return value
                }
            }
            c = c.superclass
        }
        c = footer.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                f.isAccessible = true
                val value = runCatching { f.get(footer) }.getOrNull()
                if (value is android.widget.EditText) return value
            }
            c = c.superclass
        }
        return null
    }

    private fun clearFooterInput(footer: View) {
        val method = findMethodLoose(footer.javaClass, "setLastText", 1)
        if (method != null) {
            runCatching { method.invoke(footer, "") }
            return
        }
        val input = findInputField(footer)
        if (input is TextView) runCatching { input.setText("") }
    }

    private fun hookTripleTapTitle(loader: ClassLoader) {
        val launcher = runCatching {
            Class.forName("com.tencent.mm.ui.LauncherUI", false, loader)
        }.getOrNull() ?: return
        val onCreate = findMethodInHierarchy(launcher, "onCreate", arrayOf(Bundle::class.java), "android.app.Activity")
            ?: return
        runCatching {
            Hooks.hookMethod(onCreate, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (activity.javaClass.name != "com.tencent.mm.ui.LauncherUI") return
                    activity.window?.decorView?.post { installTitleTripleTap(activity) }
                }
            })
            Log2.i("[$TAG] triple-tap title hook installed: ${onCreate.declaringClass.simpleName}.${onCreate.name}")
        }.onFailure { Log2.w("[$TAG] triple-tap title hook failed: ${it.message}") }
        val onResume = findMethodInHierarchy(launcher, "onResume", emptyArray(), "android.app.Activity")
        if (onResume != null) {
            runCatching {
                Hooks.hookMethod(onResume, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (activity.javaClass.name != "com.tencent.mm.ui.LauncherUI") return
                        activity.window?.decorView?.post { installTitleTripleTap(activity) }
                    }
                })
            }.onFailure { Log2.d { "[$TAG] triple-tap onResume hook failed: ${it.message}" } }
        }
    }

    private fun hookTitleTouch(loader: ClassLoader) {
        val dispatch = runCatching {
            Class.forName("android.app.Activity", false, loader)
                .getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        }.getOrNull() ?: return
        runCatching {
            Hooks.hookMethod(dispatch, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (activity.javaClass.name != "com.tencent.mm.ui.LauncherUI") return
                    if (!Prefs.hideContactsEnabled() || !Prefs.hideContactsTripleClickTitle()) return
                    val event = param.args.getOrNull(0) as? MotionEvent ?: return
                    if (event.actionMasked != MotionEvent.ACTION_UP) return
                    val title = findHomeTitle(activity) ?: return
                    val rect = Rect()
                    if (!title.getGlobalVisibleRect(rect)) return
                    val x = event.rawX.toInt()
                    val y = event.rawY.toInt()
                    if (!rect.contains(x, y)) return
                    val now = SystemClock.elapsedRealtime()
                    if (now - titleLastTapAt > TRIPLE_TAP_WINDOW_MS) titleTapCount = 1 else titleTapCount++
                    titleLastTapAt = now
                    Log2.i("[$TAG] title tap count=$titleTapCount rect=$rect")
                    if (titleTapCount >= 3) {
                        titleTapCount = 0
                        toggleTemporarilyShown(activity)
                    }
                }
            })
            Log2.i("[$TAG] title touch hook installed")
        }.onFailure { Log2.w("[$TAG] title touch hook failed: ${it.message}") }
    }

    private fun installTitleTripleTap(activity: Activity) {
        val title = findHomeTitle(activity)
        if (title == null) {
            Log2.w("[$TAG] home title not found")
            return
        }
        Log2.i("[$TAG] triple-tap title bound: ${title.javaClass.name} text=${title.text} shown=${title.isShown}")
    }

    private fun currentLauncherActivity(): Activity? {
        return runCatching {
            val cls = Class.forName("android.app.ActivityThread")
            val activityThread = cls.getMethod("currentActivityThread").invoke(null) ?: return null
            val field = cls.getDeclaredField("mActivities").apply { isAccessible = true }
            val activities = field.get(activityThread) as? Map<*, *> ?: return null
            for (record in activities.values) {
                if (record == null) continue
                val activityField = record.javaClass.getDeclaredField("activity").apply { isAccessible = true }
                val activity = activityField.get(record) as? Activity ?: continue
                if (!activity.isFinishing && !activity.isDestroyed &&
                    activity.javaClass.name == "com.tencent.mm.ui.LauncherUI"
                ) return activity
            }
            null
        }.getOrNull()
    }

    private fun findHomeTitle(activity: Activity): TextView? {
        val root = activity.window?.decorView ?: return null
        val queue = ArrayDeque<View>()
        queue.add(root)
        var visited = 0
        var fallback: TextView? = null
        while (queue.isNotEmpty() && visited++ < 2000) {
            val view = queue.removeFirst()
            if (view is TextView) {
                val text = view.text?.toString()
                if ((text == "微信" || text == "WeChat") && view.isShown) return view
                if (view.id == android.R.id.text1 && fallback == null) fallback = view
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
            }
        }
        return fallback ?: activity.findViewById(android.R.id.text1)
    }

    private fun findMethodInHierarchy(
        clazz: Class<*>,
        name: String,
        params: Array<Class<*>>,
        stopAt: String?,
    ): Method? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            if (stopAt != null && c.name == stopAt) return null
            val method = runCatching { c.getDeclaredMethod(name, *params) }.getOrNull()
            if (method != null) {
                method.isAccessible = true
                return method
            }
            c = c.superclass
        }
        return null
    }

    private fun findMethodLoose(clazz: Class<*>, name: String, paramCount: Int): Method? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            val method = c.declaredMethods.firstOrNull {
                it.name == name && it.parameterTypes.size == paramCount && !it.isSynthetic
            }
            if (method != null) {
                method.isAccessible = true
                return method
            }
            c = c.superclass
        }
        return null
    }

    private fun refreshConversationList() {
        mainHandler.post {
            runCatching {
                val storage = resolveConversationStorage() ?: return@runCatching
                val method = notifyMethod ?: resolveNotifyMethod(storage.javaClass)?.also {
                    notifyMethod = it
                } ?: return@runCatching
                method.invoke(storage, 5, storage, "")
            }.onFailure { Log2.d { "[$TAG] refresh conversation list failed: ${it.message}" } }
        }
    }

    private fun resolveConversationStorage(): Any? {
        convStorage?.let { return it }
        val getter = Symbols.convStorageGetter ?: return null
        val serviceGet = Symbols.serviceGet ?: return null
        return runCatching {
            getter.isAccessible = true
            serviceGet.isAccessible = true
            val service = serviceGet.invoke(null, getter.declaringClass) ?: return null
            val storage = getter.invoke(service) ?: return null
            convStorage = storage
            notifyMethod = resolveNotifyMethod(storage.javaClass)
            storage
        }.onFailure { Log2.d { "[$TAG] resolve conversation storage failed: ${it.message}" } }.getOrNull()
    }

    private fun resolveNotifyMethod(storageClass: Class<*>): Method? {
        var c: Class<*>? = storageClass.superclass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            val method = c.declaredMethods.firstOrNull { m ->
                !m.isSynthetic &&
                    m.parameterTypes.size == 3 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[1] == c &&
                    m.parameterTypes[2] == Any::class.java &&
                    m.returnType == Void.TYPE
            }
            if (method != null) {
                runCatching { method.isAccessible = true }
                return method
            }
            c = c.superclass
            depth++
        }
        return null
    }

    private fun hookOnCreateFinish(
        loader: ClassLoader,
        className: String,
        extraKey: String,
        surface: () -> Boolean,
    ) {
        val clazz = runCatching { Class.forName(className, false, loader) }.getOrNull() ?: return
        val onCreate = clazz.declaredMethods.firstOrNull {
            it.name == "onCreate" && it.parameterTypes.size == 1
        } ?: return
        runCatching {
            Hooks.hookMethod(onCreate, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!surface()) return
                    val activity = param.thisObject as? android.app.Activity ?: return
                    if (activity.isFinishing) return
                    val wxId = activity.intent?.getStringExtra(extraKey) ?: return
                    if (!isHiddenNow(wxId)) return
                    activity.finish()
                }
            })
        }.onFailure { Log2.d { "[$TAG] hook $className.onCreate failed: ${it.message}" } }
    }

    private fun resolve(loader: ClassLoader, data: org.luckypray.dexkit.result.MethodData): Method? =
        runCatching { Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader) }.getOrNull()

    private fun findFieldByName(clazz: Class<*>, name: String): Field? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            c.declaredFields.firstOrNull { it.name == name }?.let {
                it.isAccessible = true
                return it
            }
            c = c.superclass
        }
        return null
    }

    private fun findFieldByType(clazz: Class<*>, predicate: (Class<*>) -> Boolean): Field? {
        var c: Class<*>? = clazz
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                if (predicate(f.type)) {
                    f.isAccessible = true
                    return f
                }
            }
            c = c.superclass
        }
        return null
    }
}
