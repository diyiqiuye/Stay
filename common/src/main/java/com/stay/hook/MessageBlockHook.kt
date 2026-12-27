package com.stay.hook

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.ContextMenu
import android.view.MenuItem
import android.widget.AdapterView
import android.widget.Toast
import com.stay.core.CONVERSATION_FOLDER_PREFIX
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import org.json.JSONArray
import java.lang.reflect.Field
import java.lang.reflect.Modifier

object MessageBlockHook {

    private const val TAG = "MessageBlock"
    private const val TABLE_MESSAGE = "message"
    private const val MENU_ID = 777021
    private const val MENU_TITLE_BLOCK = "屏蔽消息"
    private const val MENU_TITLE_UNBLOCK = "取消屏蔽"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        Db.addInsertFilter(object : Db.InsertFilter {
            override fun allowInsert(table: String, values: ContentValues): Boolean =
                allowMessageInsert(table, values)
        })
        installConversationMenuHook()
        Log2.i("[$TAG] installed enabled=${Prefs.messageBlockEnabled()} blocked=${Prefs.blockedMessageTalkers().size}")
    }

    private fun allowMessageInsert(table: String, values: ContentValues): Boolean {
        if (table != TABLE_MESSAGE) return true
        if (!Prefs.messageBlockEnabled()) return true
        val blocked = Prefs.blockedMessageTalkers()
        if (blocked.isEmpty()) return true

        if (intValue(values, "isSend") != 0) return true
        val talker = values.getAsString("talker") ?: return true
        if (talker !in blocked) return true

        val type = intValue(values, "type")
        val svrId = longValue(values, "msgSvrId")
        Log2.i("[$TAG] blocked incoming message talker=$talker type=$type msgSvrId=$svrId")
        return false
    }

    private fun installConversationMenuHook() {
        val menuMethod = Symbols.convLongClickMenu
        val selectMethod = Symbols.convLongClickSelect
        if (menuMethod == null || selectMethod == null) {
            Log2.w("[$TAG] conversation menu symbols missing menu=${menuMethod != null} select=${selectMethod != null}")
            return
        }
        runCatching { menuMethod.isAccessible = true; selectMethod.isAccessible = true }
        runCatching {
            Hooks.hookMethod(menuMethod, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    val menu = param.args.getOrNull(0) as? ContextMenu ?: return
                    val info = param.args.getOrNull(2) as? AdapterView.AdapterContextMenuInfo
                    val groupId = info?.position ?: 0
                    val context = resolveMenuContext(param.thisObject ?: return) ?: return
                    if (context.talker.isEmpty() || context.talker.startsWith(CONVERSATION_FOLDER_PREFIX)) return
                    val blocked = context.talker in Prefs.blockedMessageTalkers()
                    if (!Prefs.messageBlockEnabled() && !blocked) return
                    runCatching {
                        menu.removeItem(MENU_ID)
                        menu.add(
                            groupId,
                            MENU_ID,
                            0,
                            if (blocked) MENU_TITLE_UNBLOCK else MENU_TITLE_BLOCK,
                        )
                    }.onFailure { Log2.d { "[$TAG] add block menu failed: ${it.message}" } }
                }
            })
            Hooks.hookMethod(selectMethod, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    val item = param.args.getOrNull(0) as? MenuItem ?: return
                    if (item.itemId != MENU_ID) return
                    param.result = null
                    val outer = resolveConversationListener(param.thisObject ?: return) ?: return
                    val context = resolveMenuContext(outer) ?: return
                    if (context.talker.isEmpty()) return
                    toggleTalker(context.activity, context.talker)
                }
            })
            Log2.i("[$TAG] conversation long-press menu hook installed")
        }.onFailure { Log2.w("[$TAG] hook conversation menu failed: ${it.message}") }
    }

    private fun toggleTalker(activity: Activity?, talker: String) {
        val current = Prefs.blockedMessageTalkers()
        val blocked = talker in current
        val next = if (blocked) current - talker else current + talker
        Prefs.setRemoteStringSet(Prefs.MESSAGE_BLOCK_TALKERS, next)
        broadcastTalkers(next)
        Log2.i("[$TAG] menu toggle talker=$talker blocked=${!blocked} total=${next.size}")
        toast(activity, if (blocked) "已取消屏蔽该会话消息" else "已屏蔽该会话消息")
    }

    private fun broadcastTalkers(talkers: Set<String>) {
        val app = Core.app ?: return
        val array = JSONArray()
        talkers.forEach { array.put(it) }
        runCatching {
            app.sendBroadcast(
                Intent(Core.ACTION_UPDATE_MESSAGE_BLOCK_TALKERS)
                    .setPackage(Core.MODULE_PACKAGE)
                    .putExtra(Core.EXTRA_MESSAGE_BLOCK_TALKERS, array.toString()),
            )
        }.onFailure { Log2.w("[$TAG] broadcast talkers failed: ${it.message}") }
    }

    private class MenuContext(val activity: Activity?, val talker: String)

    private fun resolveMenuContext(listener: Any): MenuContext? {
        val activity = findField(listener.javaClass) { Activity::class.java.isAssignableFrom(it.type) }
            ?.let { runCatching { it.isAccessible = true; it.get(listener) }.getOrNull() as? Activity }
        val talkerField = findField(listener.javaClass) { field ->
            field.type == String::class.java && !Modifier.isFinal(field.modifiers)
        } ?: findField(listener.javaClass) { it.type == String::class.java }
        val talker = talkerField?.let {
            runCatching { it.isAccessible = true; it.get(listener) as? String }.getOrNull()
        }.orEmpty()
        if (activity == null && talker.isEmpty()) return null
        return MenuContext(activity, talker)
    }

    private fun resolveConversationListener(selectListener: Any): Any? {
        val outerType = Symbols.convLongClickMenu?.declaringClass ?: return null
        if (outerType.isInstance(selectListener)) return selectListener
        return findField(selectListener.javaClass) { outerType.isAssignableFrom(it.type) }
            ?.let { runCatching { it.isAccessible = true; it.get(selectListener) }.getOrNull() }
    }

    private fun findField(clazz: Class<*>, predicate: (Field) -> Boolean): Field? {
        var c: Class<*>? = clazz
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            c.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && predicate(it) }?.let { return it }
            c = c.superclass
            depth++
        }
        return null
    }

    private fun toast(activity: Activity?, text: String) {
        mainHandler.post {
            runCatching {
                Toast.makeText(activity ?: Core.app, text, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun intValue(values: ContentValues, key: String): Int = when (val v = values.get(key)) {
        is Number -> v.toInt()
        is Boolean -> if (v) 1 else 0
        is String -> v.toIntOrNull() ?: 0
        else -> 0
    }

    private fun longValue(values: ContentValues, key: String): Long = when (val v = values.get(key)) {
        is Number -> v.toLong()
        is Boolean -> if (v) 1L else 0L
        is String -> v.toLongOrNull() ?: 0L
        else -> 0L
    }
}
