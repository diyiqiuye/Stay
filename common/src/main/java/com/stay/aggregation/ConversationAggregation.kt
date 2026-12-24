package com.stay.aggregation

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.Adapter
import android.widget.AdapterView
import android.widget.Toast
import com.stay.core.ConversationFolder
import com.stay.core.ConversationFolderStore
import com.stay.core.ConversationFolderType
import com.stay.core.CONVERSATION_FOLDER_PREFIX
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import com.stay.liquidglass.hook.adapters.wechat.WeChatFolderHeaderGlass
import com.stay.group.ConversationItem
import com.stay.hook.Db
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object ConversationAggregation {

    private const val TAG = "StayAggregation"

    const val FOLDER_PREFIX = CONVERSATION_FOLDER_PREFIX

    private const val FOLDER_CONFIG_MENU_ID = 0x0721C0DE
    private const val REMOVE_FROM_FOLDER_MENU_ID = 777020
    private const val ADD_TO_FOLDER_MENU_ID = 777019
    private const val REMOVE_FROM_FOLDER_MENU_ORDER = 1000

    private const val FLAG_TIME_MASK = 0x00FFFFFFFFFFFFFFL
    private const val FLAG_HIGH_MASK = FLAG_TIME_MASK.inv()
    private const val ATTR_FLAG_MUTE_BIT = 2097152

    private const val CONTAINER_UI_NAME = "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI"
    private const val INTENT_EXTRA_INTERNAL = "stay_aggregation_internal"

    private const val REFRESH_DEBOUNCE_MS = 250L
    private const val SQLITE_BIND_CHUNK_SIZE = 900
    private val REFRESH_TASK_TOKEN = Any()

    @Volatile
    private var installed = false

    @Volatile
    private var activeFolderId: String? = null

    @Volatile
    private var folderSchemaReady: Boolean? = null

    @Volatile
    private var convStorage: Any? = null

    @Volatile
    private var notifyMethod: Method? = null

    @Volatile
    private var lastEnabled = false

    @Volatile
    private var lastFoldersRaw: String? = null

    @Volatile
    private var disabledCleanupDone = false

    private val folderMembersCache = ConcurrentHashMap<String, List<String>>()

    @Volatile
    private var membersByFolder: Map<String, List<String>> = emptyMap()

    @Volatile
    private var folderByMember: Map<String, String> = emptyMap()

    private val pendingRefreshMembers = ConcurrentHashMap.newKeySet<String>()
    private val pendingRefreshLock = Any()
    private val refreshAllFolders = AtomicBoolean(false)

    @Volatile
    private var refreshThread: HandlerThread? = null

    @Volatile
    private var refreshHandler: Handler? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    private val dbInsertListener = object : Db.InsertListener {
        override fun onInsert(table: String, values: ContentValues) {
            if (!Prefs.conversationAggregationEnabled()) return
            if (table != ConversationTable.NAME) return
            val username = values.getAsString(ConversationTable.USERNAME) ?: return
            if (isFolderId(username)) return
            scheduleRefresh(username)
        }
    }

    private val dbUpdateListener = object : Db.UpdateListener {
        override fun onUpdate(
            table: String,
            values: ContentValues,
            whereClause: String?,
            whereArgs: Array<String>?,
            conflictAlgorithm: Int,
        ) {
            if (!Prefs.conversationAggregationEnabled()) return
            if (table != ConversationTable.NAME) return
            val targetUsername = values.getAsString(ConversationTable.USERNAME)
                ?: whereArgs?.singleOrNull()?.takeIf {
                    whereClause?.contains(ConversationTable.USERNAME, ignoreCase = true) == true
                }
            if (targetUsername != null && isFolderId(targetUsername)) return
            scheduleRefresh(targetUsername)
        }
    }

    private val configListener = Runnable { onConfigChanged() }

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true

        ConversationFolderStore.bind(object : ConversationFolderStore.Backend {
            override fun read(): String? = Prefs.getString(Core.CONVERSATION_FOLDERS_KEY)

            override fun write(raw: String) {
                val app = Core.app ?: return
                runCatching {
                    app.sendBroadcast(
                        Intent(Core.ACTION_UPDATE_CONVERSATION_FOLDERS)
                            .setPackage(Core.MODULE_PACKAGE)
                            .putExtra(Core.EXTRA_FOLDERS_JSON, raw),
                    )
                }.onFailure { Log2.w("[$TAG] persist folders broadcast failed: ${it.message}") }
            }
        })

        lastEnabled = Prefs.conversationAggregationEnabled()
        lastFoldersRaw = Prefs.getString(Core.CONVERSATION_FOLDERS_KEY)
        Prefs.addConfigListener(configListener)

        Db.queryRewriter = { sql -> onQuery(sql) }
        Db.addInsertListener(dbInsertListener)
        Db.addUpdateListener(dbUpdateListener)

        startRefreshThread()
        installStartActivityHook(loader)
        hookMainUiRefresh(loader)
        hookOpenFolder(loader)
        hookConversationPages(loader)
        hookFolderContextMenu()
        hookSelectConversationUi()
        hookMvvmContactListItemClick()
        hookConversationStorageParentQuery()
        hookConversationStorageUpdateUnread()
        hookConversationLongClickMenu()
        installContactBridge()

        if (lastEnabled && dbReady()) {
            syncFoldersToDatabase()
        }
        Thread {
            var waited = 0
            while (!dbReady() && waited < 60_000) {
                runCatching { Thread.sleep(500) }
                waited += 500
            }
            if (!dbReady()) return@Thread
            if (Prefs.conversationAggregationEnabled()) {
                syncFoldersToDatabase()
            } else {
                cleanupDisabledOnce()
            }
        }.apply {
            name = "StayFolderDbWait"
            isDaemon = true
            start()
        }
        Log2.i(
            "[$TAG] installed enabled=$lastEnabled aggregationReady=${Symbols.aggregationReady()} " +
                "popup=${Symbols.popupMenuShow != null} select=${Symbols.selectConvClickUser != null} " +
                "mvvm=${Symbols.mvvmMainClick != null}/${Symbols.mvvmSearchClick != null}",
        )
    }


    private fun onConfigChanged() {
        val enabled = Prefs.conversationAggregationEnabled()
        val raw = Prefs.getString(Core.CONVERSATION_FOLDERS_KEY)
        if (enabled == lastEnabled && raw == lastFoldersRaw) return
        lastEnabled = enabled
        lastFoldersRaw = raw
        ConversationFolderStore.invalidate()
        folderMembersCache.clear()
        disabledCleanupDone = false
        if (enabled) {
            syncFoldersToDatabase()
        } else {
            runCatching { releaseAllFolders() }
        }
    }

    private fun dbReady(): Boolean = Db.ready() && Db.databaseReady()

    private fun startRefreshThread() {
        val thread = HandlerThread("stay-folder-refresh").also {
            it.start()
            refreshThread = it
        }
        refreshHandler = Handler(thread.looper)
    }

    private fun syncFoldersToDatabase() {
        if (!Prefs.conversationAggregationEnabled()) return
        val handler = refreshHandler ?: return
        handler.post { runCatching { reconcileFolders(ConversationFolderStore.folders()) } }
    }

    private fun releaseAllFolders() {
        if (!dbReady()) return
        runCatching {
            if (!isFolderSchemaReady()) return
            val folders = ConversationFolderStore.folders()
            persistChangedPinFlags(folders, readStoredFolderRows().mapValues { it.value.flag })
            Db.transaction { clearStaleFolderMappings() }
            membersByFolder = emptyMap()
            folderByMember = emptyMap()
            folderMembersCache.clear()
            reloadConversations()
            Log2.i("[$TAG] released all folders")
        }.onFailure { Log2.w("[$TAG] failed to release folders: ${it.message}") }
    }

    private fun cleanupDisabledOnce() {
        if (disabledCleanupDone) return
        disabledCleanupDone = true
        releaseAllFolders()
    }

    private fun scheduleRefresh(username: String?) {
        val handler = refreshHandler ?: return
        if (!Prefs.conversationAggregationEnabled()) return
        if (ConversationFolderStore.folders().isEmpty()) return
        if (username == null) {
            refreshAllFolders.set(true)
        } else {
            synchronized(pendingRefreshLock) { pendingRefreshMembers += username }
        }
        handler.removeCallbacksAndMessages(REFRESH_TASK_TOKEN)
        handler.postAtTime(
            ::doRefreshFolderSummaries,
            REFRESH_TASK_TOKEN,
            SystemClock.uptimeMillis() + REFRESH_DEBOUNCE_MS,
        )
    }

    private fun doRefreshFolderSummaries() {
        if (!dbReady() || !Prefs.conversationAggregationEnabled()) return
        val folders = ConversationFolderStore.folders()
        if (folders.isEmpty()) return
        val changedMembers = synchronized(pendingRefreshLock) {
            pendingRefreshMembers.toSet().also { pendingRefreshMembers.clear() }
        }
        val refreshAll = refreshAllFolders.getAndSet(false)

        if (folders.any { it.type == ConversationFolderType.SQL } ||
            changedMembers.any { it !in folderByMember } && folders.any { it.type != ConversationFolderType.MANUAL }
        ) {
            reconcileFolders(folders)
            return
        }

        val affectedFolderIds = if (refreshAll) {
            membersByFolder.keys
        } else {
            changedMembers.mapNotNullTo(linkedSetOf()) { folderByMember[it] }
        }
        if (affectedFolderIds.isEmpty()) return

        runCatching {
            val startedAt = SystemClock.elapsedRealtime()
            if (!isFolderSchemaReady()) return
            val affectedMembers = membersByFolder.filterKeys { it in affectedFolderIds }
            Db.transaction {
                affectedMembers.forEach { (folderId, members) ->
                    reanchorFolderMembers(folderId, members)
                }
                val summaries = readFolderSummaries(affectedMembers)
                affectedFolderIds.forEach { folderId ->
                    writeFolderSummaryRow(folderId, summaries[folderId] ?: FolderSummary())
                }
            }
            reloadConversations()
            Log2.d {
                "[$TAG] refreshed ${affectedFolderIds.size} folders for ${changedMembers.size} members in " +
                    "${SystemClock.elapsedRealtime() - startedAt}ms"
            }
        }.onFailure { Log2.w("[$TAG] failed to refresh folder summaries: ${it.message}") }
    }


    private fun installStartActivityHook(loader: ClassLoader) {
        listOf(Activity::class.java, ContextWrapper::class.java).forEach { clazz ->
            clazz.declaredMethods.forEach { method ->
                if (method.name != "startActivity" && method.name != "startActivityForResult") return@forEach
                if (method.isSynthetic || Modifier.isAbstract(method.modifiers)) return@forEach
                runCatching {
                    Hooks.hookMethod(method, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            runCatching { handleStartActivity(param) }
                                .onFailure { Log2.d { "[$TAG] startActivity hook failed: ${it.message}" } }
                        }
                    })
                }
            }
        }
    }

    private fun handleStartActivity(param: HookParam) {
        if (!Prefs.conversationAggregationEnabled()) return
        val intent = param.args.getOrNull(0) as? Intent
            ?: param.args.getOrNull(1) as? Intent
            ?: return
        if (intent.getBooleanExtra(INTENT_EXTRA_INTERNAL, false)) return
        val folderId = readFolderIdFromIntent(intent) ?: return
        val context = param.thisObject as? Context ?: return
        val component = intent.component?.className
        if (component != CONTAINER_UI_NAME) {
            activeFolderId = folderId
            runCatching { intent.setClassName(context, CONTAINER_UI_NAME) }
        }
        applyFolderContainerIntent(intent, folderId)
        intent.putExtra(INTENT_EXTRA_INTERNAL, true)
    }

    private fun hookMainUiRefresh(loader: ClassLoader) {
        val mainUi = runCatching {
            Class.forName("com.tencent.mm.ui.conversation.MainUI", false, loader)
        }.getOrNull() ?: return
        val onResume = findMethod(mainUi, "onResume") { it.parameterTypes.isEmpty() } ?: return
        runCatching {
            Hooks.hookMethod(onResume, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (Prefs.conversationAggregationEnabled()) syncFoldersToDatabase()
                    else cleanupDisabledOnce()
                }
            })
        }.onFailure { Log2.w("[$TAG] hook MainUI.onResume failed: ${it.message}") }
    }

    private fun hookOpenFolder(loader: ClassLoader) {
        listOf(
            "com.tencent.mm.ui.LauncherUI",
            "com.tencent.mm.ui.conversation.BaseConversationUI",
        ).forEach { className ->
            val clazz = runCatching { Class.forName(className, false, loader) }.getOrNull() ?: return@forEach
            clazz.declaredMethods.forEach { method ->
                if (method.name != "startChatting" || method.parameterTypes.isEmpty() ||
                    method.parameterTypes[0] != String::class.java
                ) return@forEach
                runCatching {
                    Hooks.hookMethod(method, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            if (!Prefs.conversationAggregationEnabled()) return
                            val username = param.args.getOrNull(0) as? String ?: return
                            if (!isFolderId(username)) return
                            activeFolderId = username
                            launchFolderContainer(param.thisObject, username)
                            param.result = null
                        }
                    })
                }.onFailure { Log2.w("[$TAG] hook startChatting failed: ${it.message}") }
            }
        }
    }

    private fun launchFolderContainer(source: Any?, folderId: String) {
        val context = source as? Context ?: return
        val intent = Intent().apply {
            setClassName(context, CONTAINER_UI_NAME)
            putExtra(INTENT_EXTRA_INTERNAL, true)
        }
        applyFolderContainerIntent(intent, folderId)
        runCatching { context.startActivity(intent) }
            .onFailure { Log2.w("[$TAG] launch folder container failed: ${it.message}") }
    }

    private fun applyFolderContainerIntent(intent: Intent, folderId: String) {
        intent.putExtra("Contact_User", folderId)
        intent.putExtra("Contact_ChatRoomId", folderId)
        intent.putExtra("room_name", folderId)
    }

    private fun hookConversationPages(loader: ClassLoader) {
        val boxClass = runCatching {
            Class.forName("com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI", false, loader)
        }.getOrNull()
        boxClass?.let { clazz ->
            findMethod(clazz, "onCreate") {
                it.parameterTypes.size == 1 && it.parameterTypes[0].name == "android.os.Bundle"
            }?.let { onCreate ->
                runCatching {
                    Hooks.hookMethod(onCreate, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            val activity = param.thisObject as? Activity ?: return
                            val folderId = readFolderIdFromIntent(activity.intent)
                            if (folderId != null) activeFolderId = folderId
                        }
                    })
                }.onFailure { Log2.w("[$TAG] hook ConvBox.onCreate failed: ${it.message}") }
            }
        }

        val baseClass = runCatching {
            Class.forName("com.tencent.mm.ui.conversation.BaseConversationUI", false, loader)
        }.getOrNull() ?: return
        findMethod(baseClass, "onResume") { it.parameterTypes.isEmpty() }?.let { onResume ->
            runCatching {
                Hooks.hookMethod(onResume, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        val folderId = readFolderIdFromIntent(activity.intent) ?: activeFolderId ?: return
                        if (isFolderId(folderId)) {
                            activeFolderId = folderId
                            configureFolderActivity(activity, folderId)
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook BaseConversationUI.onResume failed: ${it.message}") }
        }
        findMethod(baseClass, "onDestroy") { it.parameterTypes.isEmpty() }?.let { onDestroy ->
            runCatching {
                Hooks.hookMethod(onDestroy, object : HookCallback() {
                    override fun afterHookedMethod(param: HookParam) {
                        (param.thisObject as? Activity)?.let(WeChatFolderHeaderGlass::release)
                        activeFolderId = null
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook BaseConversationUI.onDestroy failed: ${it.message}") }
        }
    }

    private fun configureFolderActivity(activity: Activity, folderId: String) {
        val folder = ConversationFolderStore.byId(folderId) ?: return
        val setTitle = findMethod(activity.javaClass, "setTitle") { m ->
            m.parameterTypes.size == 1 &&
                (m.parameterTypes[0] == String::class.java ||
                    m.parameterTypes[0] == CharSequence::class.java)
        }
        runCatching {
            setTitle?.isAccessible = true
            if (setTitle?.parameterTypes?.getOrNull(0) == String::class.java) {
                setTitle?.invoke(activity, folder.name)
            } else {
                setTitle?.invoke(activity, folder.name as CharSequence)
            }
        }.onFailure { Log2.d { "[$TAG] set folder title failed: ${it.message}" } }
        runCatching { WeChatFolderHeaderGlass.bind(activity) }
            .onFailure { Log2.d { "[$TAG] bind folder glass header failed: ${it.message}" } }
    }

    private fun hookFolderContextMenu() {
        val method = Symbols.popupMenuShow ?: return
        val selectCallbackInterface = method.parameterTypes.getOrNull(4) ?: return
        runCatching { method.isAccessible = true }
        runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.conversationAggregationEnabled()) return
                    val folderId = activeFolderId ?: return
                    val folder = ConversationFolderStore.byId(folderId) ?: return
                    if (folder.type != ConversationFolderType.MANUAL) return
                    val createListener = param.args.getOrNull(3) as? View.OnCreateContextMenuListener ?: return
                    val originalSelect = param.args.getOrNull(4) ?: return
                    val position = param.args.getOrNull(1) as? Int ?: return
                    val talker = runCatching { extractFolderTalker(createListener, position) }
                        .onFailure { Log2.d { "[$TAG] resolve folder talker failed: ${it.message}" } }
                        .getOrNull() ?: return
                    if (talker !in folder.members) return

                    param.args[3] = View.OnCreateContextMenuListener { menu, view, menuInfo ->
                        createListener.onCreateContextMenu(menu, view, menuInfo)
                        runCatching {
                            menu.add(
                                0,
                                REMOVE_FROM_FOLDER_MENU_ID,
                                REMOVE_FROM_FOLDER_MENU_ORDER,
                                "移出文件夹",
                            )
                        }.onFailure { Log2.w("[$TAG] add folder menu failed: ${it.message}") }
                    }
                    param.args[4] = Proxy.newProxyInstance(
                        selectCallbackInterface.classLoader,
                        arrayOf(selectCallbackInterface),
                    ) { _, m, mArgs ->
                        val params = mArgs ?: emptyArray()
                        if (m.name == "onMMMenuItemSelected") {
                            val menuItem = params.getOrNull(0) as? MenuItem
                            if (menuItem?.itemId == REMOVE_FROM_FOLDER_MENU_ID) {
                                runCatching { removeMemberFromFolder(folderId, talker) }
                                    .onFailure { Log2.w("[$TAG] remove from folder failed: ${it.message}") }
                                return@newProxyInstance null
                            }
                        }
                        m.invoke(originalSelect, *params)
                    }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook popup menu failed: ${it.message}") }
    }

    private fun extractFolderTalker(createListener: Any, position: Int): String? {
        val longClickListener = findField(createListener.javaClass) { field ->
            AdapterView.OnItemLongClickListener::class.java.isAssignableFrom(field.type)
        }?.let { field ->
            runCatching { field.isAccessible = true; field.get(createListener) }.getOrNull()
        } ?: return null

        val fragment = findField(longClickListener.javaClass) { field ->
            field.type.name.endsWith("ConvBoxServiceConversationFmUI")
        }?.let { field ->
            runCatching { field.isAccessible = true; field.get(longClickListener) }.getOrNull()
        } ?: return null

        val adapter = findField(fragment.javaClass) { field ->
            Adapter::class.java.isAssignableFrom(field.type)
        }?.let { field ->
            runCatching { field.isAccessible = true; field.get(fragment) }.getOrNull() as? Adapter
        } ?: return null

        if (position < 0 || position >= adapter.count) return null
        val conversation = adapter.getItem(position) ?: return null
        return ConversationItem.usernameOf(conversation)
    }

    private fun hookSelectConversationUi() {
        val method = Symbols.selectConvClickUser ?: return
        runCatching { method.isAccessible = true }
        runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.conversationAggregationEnabled()) return
                    val username = param.args.firstOrNull() as? String ?: return
                    if (!isFolderId(username)) return
                    val folder = ConversationFolderStore.byId(username) ?: return
                    val context = param.thisObject as? Context ?: return
                    param.result = null
                    showFolderMemberPicker(context, folder) { selected ->
                        runCatching { param.proceed(arrayOf(selected)) }
                            .onFailure { Log2.w("[$TAG] forward to $selected failed: ${it.message}") }
                    }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook SelectConversationUI failed: ${it.message}") }
    }

    private fun hookMvvmContactListItemClick() {
        listOf(Symbols.mvvmMainClick, Symbols.mvvmSearchClick).forEach { method ->
            method ?: return@forEach
            runCatching { method.isAccessible = true }
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        if (!Prefs.conversationAggregationEnabled()) return
                        val data = param.args.getOrNull(1) ?: return
                        val folderField = findFolderIdField(data) ?: return
                        val folderId = runCatching {
                            folderField.isAccessible = true
                            folderField.get(data) as? String
                        }.getOrNull() ?: return
                        val folder = ConversationFolderStore.byId(folderId) ?: return
                        val context = (param.args.getOrNull(0) as? View)?.context ?: return
                        param.result = null
                        showFolderMemberPicker(context, folder) { selected ->
                            runCatching {
                                folderField.set(data, selected)
                                try {
                                    param.proceed()
                                } finally {
                                    folderField.set(data, folderId)
                                }
                            }.onFailure { Log2.w("[$TAG] forward folder tap failed: ${it.message}") }
                        }
                    }
                })
            }.onFailure { Log2.w("[$TAG] hook MVVM contact click failed: ${it.message}") }
        }
    }

    private fun findFolderIdField(data: Any): Field? {
        var c: Class<*>? = data.javaClass
        var depth = 0
        while (c != null && c != Any::class.java && depth < 12) {
            for (field in c.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                if (field.type != String::class.java) continue
                val value = runCatching { field.isAccessible = true; field.get(data) as? String }.getOrNull()
                if (value != null && isFolderId(value)) return field
            }
            c = c.superclass
            depth++
        }
        return null
    }

    private fun showFolderMemberPicker(
        context: Context,
        folder: ConversationFolder,
        onMemberSelected: (String) -> Unit,
    ) {
        val members = getFolderMembers(folder).filterNot(::isFolderId).distinct()
        if (members.isEmpty()) {
            toast(context, "该文件夹暂无可用对话")
            return
        }
        val names = displayNamesFor(members)
        val labels = members.map { names[it] ?: it }.toTypedArray()
        val activityContext = findActivity(context) ?: context
        mainHandler.post {
            runCatching {
                AlertDialog.Builder(activityContext)
                    .setTitle("选择转发对象")
                    .setItems(labels) { _, which -> onMemberSelected(members[which]) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }.onFailure { Log2.w("[$TAG] show forward picker failed: ${it.message}") }
        }
    }

    private fun hookConversationStorageParentQuery() {
        val method = Symbols.convQueryByParent ?: return
        runCatching { method.isAccessible = true }
        runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    captureConversationStorage(param.thisObject)
                    if (!Prefs.conversationAggregationEnabled()) return
                    val folderId = activeFolderId ?: return
                    val parentRef = param.args.getOrNull(2) as? String ?: return
                    if (parentRef == WeChatFolderPlaceholder.CONVERSATION_BOX ||
                        parentRef == WeChatFolderPlaceholder.MESSAGE_FOLD
                    ) {
                        param.args[2] = folderId
                    }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook conversation parent query failed: ${it.message}") }
    }

    private fun hookConversationStorageUpdateUnread() {
        val method = Symbols.convUpdateUnread ?: return
        runCatching { method.isAccessible = true }
        runCatching {
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    captureConversationStorage(param.thisObject)
                    val username = param.args.firstOrNull() as? String ?: return
                    if (isFolderId(username)) param.result = true
                }
            })
        }.onFailure { Log2.w("[$TAG] hook updateUnreadByTalker failed: ${it.message}") }
    }

    private fun captureConversationStorage(storage: Any?) {
        if (storage == null) return
        if (convStorage == null) {
            convStorage = storage
            notifyMethod = resolveNotifyMethod(storage.javaClass)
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
            captureConversationStorage(storage)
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

    private fun reloadConversations() {
        mainHandler.post {
            runCatching {
                val storage = resolveConversationStorage() ?: return@runCatching
                val method = notifyMethod ?: resolveNotifyMethod(storage.javaClass)?.also {
                    notifyMethod = it
                } ?: return@runCatching
                method.invoke(storage, 5, storage, "")
            }.onFailure { Log2.w("[$TAG] reload conversations failed: ${it.message}") }
        }
    }

    private fun hookConversationLongClickMenu() {
        val menuMethod = Symbols.convLongClickMenu ?: return
        val selectMethod = Symbols.convLongClickSelect ?: return
        runCatching { menuMethod.isAccessible = true; selectMethod.isAccessible = true }
        runCatching {
            Hooks.hookMethod(menuMethod, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    if (!Prefs.conversationAggregationEnabled() ||
                        !Prefs.conversationAddToFolderEnabled()
                    ) return
                    val menu = param.args.getOrNull(0) as? ContextMenu ?: return
                    val info = param.args.getOrNull(2) as? AdapterView.AdapterContextMenuInfo
                    val groupId = info?.position ?: 0
                    val context = resolveConversationMenuContext(param.thisObject ?: return) ?: return
                    if (context.talker.isEmpty() || isFolderId(context.talker)) return
                    runCatching {
                        menu.add(groupId, ADD_TO_FOLDER_MENU_ID, 0, "加入文件夹")
                    }.onFailure { Log2.d { "[$TAG] add conversation menu failed: ${it.message}" } }
                }
            })
            Hooks.hookMethod(selectMethod, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!Prefs.conversationAggregationEnabled() ||
                        !Prefs.conversationAddToFolderEnabled()
                    ) return
                    val item = param.args.getOrNull(0) as? MenuItem ?: return
                    if (item.itemId != ADD_TO_FOLDER_MENU_ID) return
                    param.result = null
                    val outer = resolveConversationListener(param.thisObject ?: return) ?: return
                    val context = resolveConversationMenuContext(outer) ?: return
                    if (context.talker.isEmpty()) return
                    showAddToFolderPicker(context.activity, context.talker)
                }
            })
        }.onFailure { Log2.w("[$TAG] hook conversation long click failed: ${it.message}") }
    }

    private class MenuContext(val activity: Activity, val talker: String)

    private fun resolveConversationMenuContext(listener: Any): MenuContext? {
        val activity = findField(listener.javaClass) { Activity::class.java.isAssignableFrom(it.type) }
            ?.let { runCatching { it.isAccessible = true; it.get(listener) }.getOrNull() as? Activity }
            ?: return null
        val talkerField = findField(listener.javaClass) { field ->
            field.type == String::class.java && !Modifier.isFinal(field.modifiers)
        } ?: findField(listener.javaClass) { it.type == String::class.java }
        val talker = talkerField?.let {
            runCatching { it.isAccessible = true; it.get(listener) as? String }.getOrNull()
        }.orEmpty()
        return MenuContext(activity, talker)
    }

    private fun resolveConversationListener(selectListener: Any): Any? {
        val outerType = Symbols.convLongClickMenu?.declaringClass ?: return null
        if (outerType.isInstance(selectListener)) return selectListener
        return findField(selectListener.javaClass) { outerType.isAssignableFrom(it.type) }
            ?.let { runCatching { it.isAccessible = true; it.get(selectListener) }.getOrNull() }
    }

    private fun showAddToFolderPicker(activity: Activity, talker: String) {
        if (!Prefs.conversationAggregationEnabled()) {
            toast(activity, "请先启用对话归拢")
            return
        }
        val folders = ConversationFolderStore.folders()
        if (folders.isEmpty()) {
            toast(activity, "暂无文件夹，请先在 Stay 中创建")
            return
        }
        val labels = folders.map { it.name }.toTypedArray()
        mainHandler.post {
            runCatching {
                AlertDialog.Builder(activity)
                    .setTitle("加入文件夹")
                    .setItems(labels) { _, which ->
                        val folder = folders[which]
                        if (folder.type != ConversationFolderType.MANUAL) {
                            toast(activity, "自动规则的文件夹不能手动添加")
                            return@setItems
                        }
                        if (addToFolder(folder.id, talker)) {
                            toast(activity, "已加入「${folder.name}」")
                            if (Prefs.conversationAddToFolderOpenConfig()) {
                                showAddToFolderDialog(activity, folder.id, talker)
                            }
                        } else {
                            toast(activity, "加入失败")
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }.onFailure { Log2.w("[$TAG] show add folder picker failed: ${it.message}") }
        }
    }

    private fun showAddToFolderDialog(context: Context, folderId: String, talker: String) {
        val folder = ConversationFolderStore.byId(folderId) ?: return
        val activity = findActivity(context) ?: return
        val members = getFolderMembers(folder).filterNot(::isFolderId).distinct()
        mainHandler.post {
            runCatching {
                AlertDialog.Builder(activity)
                    .setTitle(folder.name)
                    .setMessage("已加入文件夹，共 ${members.size} 个对话")
                    .setPositiveButton(android.R.string.ok, null)
                    .setNeutralButton("移出该对话") { _, _ ->
                        removeMemberFromFolder(folderId, talker)
                    }
                    .show()
            }.onFailure { Log2.w("[$TAG] show folder dialog failed: ${it.message}") }
        }
    }


    fun isAggregationFolderId(username: String): Boolean = isFolderId(username)

    fun aggregationFolders(): List<ConversationFolder> = ConversationFolderStore.folders()

    fun folderMembers(folderId: String): List<String> =
        ConversationFolderStore.byId(folderId)?.let(::getFolderMembers).orEmpty()

    fun addToFolder(folderId: String, talker: String): Boolean {
        val folder = ConversationFolderStore.byId(folderId) ?: return false
        if (folder.type != ConversationFolderType.MANUAL) return false
        if (talker !in folder.members) {
            val updated = folder.copy(members = (folder.members + talker).distinct().sorted())
            ConversationFolderStore.save(
                ConversationFolderStore.folders().map { if (it.id == updated.id) updated else it },
            )
            syncFoldersToDatabase()
        }
        return true
    }

    private fun removeMemberFromFolder(folderId: String, talker: String) {
        val folder = ConversationFolderStore.byId(folderId) ?: return
        if (folder.type != ConversationFolderType.MANUAL || talker !in folder.members) {
            toast(Core.app, "该对话不在手动文件夹中")
            return
        }
        val updated = folder.copy(members = folder.members.filterNot { it == talker })
        ConversationFolderStore.save(
            ConversationFolderStore.folders().map { if (it.id == updated.id) updated else it },
        )
        syncFoldersToDatabase()
        toast(Core.app, "已移出「${folder.name}」")
    }

    fun fallbackAvatarMember(folderId: String): String? {
        val folder = ConversationFolderStore.byId(folderId) ?: return null
        val members = getFolderMembers(folder).filterNot(::isFolderId).distinct()
        if (members.isEmpty()) return null
        return latestActiveMember(members) ?: members.firstOrNull()
    }

    private fun getFolderMembers(folder: ConversationFolder): List<String> {
        if (folder.type == ConversationFolderType.MANUAL) return folder.members
        folderMembersCache[folder.id]?.let { return it }
        if (!dbReady()) return emptyList()
        val resolved = resolveFolderMembers(folder)
        if (resolved.isNotEmpty()) folderMembersCache[folder.id] = resolved
        return resolved
    }

    private fun resolveFolderMembers(folder: ConversationFolder): List<String> = when (folder.type) {
        ConversationFolderType.MANUAL -> folder.members
        ConversationFolderType.PRESET_GROUPS -> runCatching {
            Db.queryRows("SELECT r.username AS username FROM rcontact r WHERE r.username LIKE '%@chatroom'")
                .mapNotNull { it["username"]?.takeIf { value -> value.isNotBlank() } }
        }.onFailure { Log2.w("[$TAG] query groups failed: ${it.message}") }.getOrDefault(emptyList())

        ConversationFolderType.PRESET_OFFICIALS -> runCatching {
            Db.queryRows("SELECT r.username AS username FROM rcontact r WHERE r.username LIKE 'gh_%'")
                .mapNotNull { it["username"]?.takeIf { value -> value.isNotBlank() } }
        }.onFailure { Log2.w("[$TAG] query officials failed: ${it.message}") }.getOrDefault(emptyList())

        ConversationFolderType.SQL -> runCatching {
            val select = folder.selectFields.ifBlank { "r.username" }
            val where = folder.whereClause.ifBlank { "1=1" }
            val sql = "SELECT $select FROM rcontact r " +
                "LEFT JOIN img_flag i ON r.username = i.username " +
                "LEFT JOIN rconversation c ON r.username = c.username WHERE $where"
            Db.queryRows(sql).mapNotNull { row ->
                row["username"]?.takeIf { it.isNotBlank() }
                    ?: row.values.firstOrNull()?.takeIf { it.isNotBlank() }
            }
        }.onFailure { Log2.w("[$TAG] query custom sql failed: ${it.message}") }.getOrDefault(emptyList())
    }

    private fun latestActiveMember(members: List<String>): String? {
        if (members.isEmpty() || !dbReady()) return null
        return runCatching {
            val placeholders = placeholders(members.size)
            Db.rawQuery(
                "SELECT ${ConversationTable.USERNAME} FROM ${ConversationTable.NAME} " +
                    "WHERE ${ConversationTable.USERNAME} IN ($placeholders) AND " +
                    "${ConversationTable.CONVERSATION_TIME} > 0 " +
                    "ORDER BY ${ConversationTable.CONVERSATION_TIME} DESC LIMIT 1",
                members.toTypedArray(),
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        }.onFailure { Log2.w("[$TAG] resolve latest active member failed: ${it.message}") }.getOrNull()
    }

    private fun displayNamesFor(members: List<String>): Map<String, String> {
        val result = HashMap<String, String>()
        members.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            val placeholders = placeholders(chunk.size)
            runCatching {
                Db.rawQuery(
                    "SELECT c.username AS username, c.conRemark AS remark, c.nickname AS nickname, " +
                        "ch.displayname AS roomname FROM rcontact c " +
                        "LEFT JOIN chatroom ch ON ch.chatroomname = c.username " +
                        "WHERE c.username IN ($placeholders)",
                    chunk.toTypedArray(),
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val username = cursor.getStringOrEmpty("username")
                        if (username.isBlank()) continue
                        val roomname = cursor.getStringOrEmpty("roomname")
                        val remark = cursor.getStringOrEmpty("remark")
                        val nickname = cursor.getStringOrEmpty("nickname")
                        val display = if (username.endsWith("@chatroom")) {
                            listOf(roomname, remark, nickname).firstOrNull { it.isNotBlank() } ?: username
                        } else {
                            listOf(remark, nickname).firstOrNull { it.isNotBlank() } ?: username
                        }
                        result[username] = display
                    }
                }
            }.onFailure { Log2.d { "[$TAG] load display names failed: ${it.message}" } }
        }
        return result
    }


    private fun onQuery(sql: String): String? {
        if (!Prefs.conversationAggregationEnabled()) return null
        val folderId = activeFolderId ?: return null
        return rewriteContainerSql(sql, folderId).takeIf { it != sql }
    }

    private fun rewriteContainerSql(sql: String, folderId: String): String {
        if (!sql.contains(ConversationTable.NAME, ignoreCase = true) ||
            !sql.contains(ConversationTable.PARENT_REF, ignoreCase = true)
        ) return sql
        if (!sql.contains(WeChatFolderPlaceholder.CONVERSATION_BOX) &&
            !sql.contains(WeChatFolderPlaceholder.MESSAGE_FOLD)
        ) return sql
        return sql
            .replace(WeChatFolderPlaceholder.CONVERSATION_BOX, folderId)
            .replace(WeChatFolderPlaceholder.MESSAGE_FOLD, folderId)
    }

    private fun reconcileFolders(folders: List<ConversationFolder>) {
        if (!dbReady()) return
        val startedAt = SystemClock.elapsedRealtime()
        var databaseChanged = false
        runCatching {
            if (!isFolderSchemaReady()) return
            folderMembersCache.clear()
            val desiredMembers = resolveOwnedMembers(folders)
            val desiredOwners = reverseMemberIndex(desiredMembers)
            val currentOwners = readCurrentMemberOwners()
            val storedRows = readStoredFolderRows()
            val liveFlags = storedRows.mapValues { it.value.flag }
            persistChangedPinFlags(folders, liveFlags)

            val desiredFolderIds = folders.mapTo(linkedSetOf()) { it.id }
            val storedFolderIds = readStoredFolderIds()
            val removedFolderIds = storedFolderIds - desiredFolderIds
            val changedOwnerMembers = currentOwners.filter { (member, owner) ->
                desiredOwners[member] != owner
            }.keys
            val removedMembers = changedOwnerMembers.filterTo(linkedSetOf()) { it !in desiredOwners }
            val changedBindings = desiredOwners.filter { (member, owner) ->
                currentOwners[member] != owner
            }
            val existingContacts = readFolderContactNames(desiredFolderIds)
            val existingAvatarRows = readExistingAvatarRows(desiredFolderIds)
            val summaries = readFolderSummaries(desiredMembers, storedRows)
            val changedSummaries = folders.mapNotNull { folder ->
                val summary = summaries[folder.id] ?: FolderSummary()
                val stored = storedRows[folder.id]
                if (stored == null ||
                    stored.summary != summary ||
                    stored.attrFlag != summary.attrFlag ||
                    stored.flag and FLAG_TIME_MASK != summary.conversationTime and FLAG_TIME_MASK
                ) folder.id to summary else null
            }
            databaseChanged = changedBindings.isNotEmpty() || changedSummaries.isNotEmpty() ||
                removedMembers.isNotEmpty() || removedFolderIds.isNotEmpty() ||
                folders.any { it.id !in storedRows || existingContacts[it.id] != it.name } ||
                desiredFolderIds.any { it !in existingAvatarRows }

            if (databaseChanged) {
                Db.transaction {
                    deleteEmptyPlaceholderRows(removedMembers)
                    unbindMembers(removedMembers)
                    ensureManualMemberRows(folders, changedBindings.keys)
                    bindMembers(changedBindings)
                    deleteStoredFolders(removedFolderIds)
                    folders.forEach { folder ->
                        if (folder.id !in storedRows) ensureFolderConversationRow(folder)
                        if (existingContacts[folder.id] != folder.name) writeFolderContact(folder)
                        if (folder.id !in existingAvatarRows) writeFolderAvatar(folder.id)
                    }
                    changedSummaries.forEach { (folderId, summary) ->
                        writeFolderSummaryRow(folderId, summary)
                    }
                }
            }

            membersByFolder = desiredMembers
            folderByMember = desiredOwners
            desiredMembers.forEach { (folderId, members) ->
                folderMembersCache[folderId] = members
            }
            Log2.i(
                "[$TAG] reconciled ${folders.size} folders: bindings=${changedBindings.size}, " +
                    "unbound=${removedMembers.size}, removed=${removedFolderIds.size}, " +
                    "elapsed=${SystemClock.elapsedRealtime() - startedAt}ms",
            )
            if (databaseChanged) reloadConversations()
        }.onFailure { Log2.w("[$TAG] sync folders failed: ${it.message}") }
    }

    private fun resolveOwnedMembers(folders: List<ConversationFolder>): Map<String, List<String>> {
        val candidates = linkedMapOf<String, List<String>>()
        val ownerByMember = linkedMapOf<String, String>()
        folders.forEach { folder ->
            val members = resolveFolderMembers(folder).filterNot(::isFolderId).distinct()
            candidates[folder.id] = members
            members.forEach { ownerByMember[it] = folder.id }
        }
        return candidates.mapValues { (folderId, members) ->
            members.filter { ownerByMember[it] == folderId }
        }
    }

    private fun reverseMemberIndex(byFolder: Map<String, List<String>>): Map<String, String> =
        buildMap { byFolder.forEach { (folderId, members) -> members.forEach { put(it, folderId) } } }

    private fun readCurrentMemberOwners(): Map<String, String> {
        val result = linkedMapOf<String, String>()
        Db.rawQuery(
            "SELECT ${ConversationTable.USERNAME}, ${ConversationTable.PARENT_REF} " +
                "FROM ${ConversationTable.NAME} WHERE ${ConversationTable.PARENT_REF} LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )?.use { cursor ->
            while (cursor.moveToNext()) result[cursor.getString(0)] = cursor.getString(1)
        }
        return result
    }

    private fun readStoredFolderRows(): Map<String, StoredFolderRow> {
        val result = linkedMapOf<String, StoredFolderRow>()
        Db.rawQuery(
            "SELECT ${ConversationTable.USERNAME}, ${ConversationTable.FLAG}, ${ConversationTable.DIGEST}, " +
                "${ConversationTable.DIGEST_USER}, ${ConversationTable.IS_SEND}, ${ConversationTable.STATUS}, " +
                "${ConversationTable.CONVERSATION_TIME}, ${ConversationTable.UNREAD_COUNT}, " +
                "${ConversationTable.UNREAD_MUTE_COUNT}, ${ConversationTable.CONTENT}, " +
                "${ConversationTable.MSG_TYPE}, ${ConversationTable.CHAT_MODE}, ${ConversationTable.ATTR_FLAG} " +
                "FROM ${ConversationTable.NAME} WHERE ${ConversationTable.USERNAME} LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = StoredFolderRow(
                    flag = cursor.getLongOrZero(ConversationTable.FLAG),
                    attrFlag = cursor.getIntOrZero(ConversationTable.ATTR_FLAG),
                    summary = FolderSummary(
                        digest = cursor.getStringOrEmpty(ConversationTable.DIGEST),
                        digestUser = cursor.getStringOrEmpty(ConversationTable.DIGEST_USER),
                        isSend = cursor.getIntOrZero(ConversationTable.IS_SEND),
                        status = cursor.getIntOrZero(ConversationTable.STATUS),
                        conversationTime = cursor.getLongOrZero(ConversationTable.CONVERSATION_TIME),
                        unreadCount = cursor.getIntOrZero(ConversationTable.UNREAD_COUNT),
                        unreadMuteCount = cursor.getIntOrZero(ConversationTable.UNREAD_MUTE_COUNT),
                        content = cursor.getStringOrEmpty(ConversationTable.CONTENT),
                        msgType = cursor.getStringOrEmpty(ConversationTable.MSG_TYPE),
                        chatMode = cursor.getIntOrZero(ConversationTable.CHAT_MODE),
                    ),
                )
            }
        }
        return result
    }

    private fun readStoredFolderIds(): Set<String> {
        val result = linkedSetOf<String>()
        listOf(ConversationTable.NAME, ContactTable.NAME, "img_flag").forEach { table ->
            Db.rawQuery(
                "SELECT username FROM $table WHERE username LIKE ?",
                arrayOf("$FOLDER_PREFIX%"),
            )?.use { cursor -> while (cursor.moveToNext()) result += cursor.getString(0) }
        }
        return result
    }

    private fun readFolderContactNames(folderIds: Set<String>): Map<String, String> {
        if (folderIds.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        folderIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { ids ->
            Db.rawQuery(
                "SELECT ${ContactTable.USERNAME}, ${ContactTable.NICKNAME} FROM ${ContactTable.NAME} " +
                    "WHERE ${ContactTable.USERNAME} IN (${placeholders(ids.size)})",
                ids.toTypedArray(),
            )?.use { cursor ->
                while (cursor.moveToNext()) result[cursor.getString(0)] = cursor.getString(1) ?: ""
            }
        }
        return result
    }

    private fun readExistingAvatarRows(folderIds: Set<String>): Set<String> {
        if (folderIds.isEmpty()) return emptySet()
        val result = linkedSetOf<String>()
        folderIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { ids ->
            Db.rawQuery(
                "SELECT username FROM img_flag WHERE username IN (${placeholders(ids.size)})",
                ids.toTypedArray(),
            )?.use { cursor -> while (cursor.moveToNext()) result += cursor.getString(0) }
        }
        return result
    }

    private fun persistChangedPinFlags(folders: List<ConversationFolder>, liveFlags: Map<String, Long>) {
        var changed = false
        val updated = folders.map { folder ->
            val liveHigh = liveFlags[folder.id]?.and(FLAG_HIGH_MASK) ?: return@map folder
            if (liveHigh == folder.pinFlag) return@map folder
            changed = true
            folder.copy(pinFlag = liveHigh)
        }
        if (changed) ConversationFolderStore.save(updated)
    }

    private fun clearStaleFolderMappings() {
        Db.execSQL(
            "DELETE FROM ${ConversationTable.NAME} WHERE ${ConversationTable.PARENT_REF} LIKE ? " +
                "AND ${ConversationTable.DIGEST}='' AND ${ConversationTable.CONTENT}='' " +
                "AND ${ConversationTable.UNREAD_COUNT}=0 AND ${ConversationTable.CONVERSATION_TIME}=0 " +
                "AND ${ConversationTable.FLAG}=0 AND ${ConversationTable.MSG_TYPE}='' " +
                "AND ${ConversationTable.STATUS}=0 AND ${ConversationTable.IS_SEND}=0",
            arrayOf("$FOLDER_PREFIX%"),
        )
        Db.execSQL(
            "UPDATE ${ConversationTable.NAME} SET ${ConversationTable.PARENT_REF}='' " +
                "WHERE ${ConversationTable.PARENT_REF} LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )
        Db.execSQL(
            "DELETE FROM ${ConversationTable.NAME} WHERE ${ConversationTable.USERNAME} LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )
        Db.execSQL(
            "DELETE FROM ${ContactTable.NAME} WHERE ${ContactTable.USERNAME} LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )
        Db.execSQL(
            "DELETE FROM img_flag WHERE username LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )
    }

    private fun placeholders(count: Int): String = List(count) { "?" }.joinToString(",")

    private fun deleteEmptyPlaceholderRows(members: Collection<String>) {
        members.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            Db.execSQL(
                "DELETE FROM ${ConversationTable.NAME} " +
                    "WHERE ${ConversationTable.USERNAME} IN (${placeholders(chunk.size)}) " +
                    "AND ${ConversationTable.PARENT_REF} LIKE ? " +
                    "AND ${ConversationTable.DIGEST}='' AND ${ConversationTable.CONTENT}='' " +
                    "AND ${ConversationTable.UNREAD_COUNT}=0 AND ${ConversationTable.CONVERSATION_TIME}=0 " +
                    "AND ${ConversationTable.FLAG}=0 AND ${ConversationTable.MSG_TYPE}='' " +
                    "AND ${ConversationTable.STATUS}=0 AND ${ConversationTable.IS_SEND}=0",
                arrayOf(*chunk.toTypedArray(), "$FOLDER_PREFIX%"),
            )
        }
    }

    private fun unbindMembers(members: Collection<String>) {
        members.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            Db.execSQL(
                "UPDATE ${ConversationTable.NAME} SET ${ConversationTable.PARENT_REF}='' " +
                    "WHERE ${ConversationTable.USERNAME} IN (${placeholders(chunk.size)}) " +
                    "AND ${ConversationTable.PARENT_REF} LIKE ?",
                arrayOf(*chunk.toTypedArray(), "$FOLDER_PREFIX%"),
            )
        }
    }

    private fun ensureManualMemberRows(folders: List<ConversationFolder>, changedMembers: Collection<String>) {
        val changed = changedMembers.toHashSet()
        folders.filter { it.type == ConversationFolderType.MANUAL }.forEach { folder ->
            folder.members.asSequence()
                .filter { it in changed && !isFolderId(it) }
                .distinct()
                .chunked(SQLITE_BIND_CHUNK_SIZE / 2)
                .forEach { chunk ->
                    val values = chunk.joinToString(",") { "(?, ?, '', '', 0, 0, 0, 0, 0, 0, '', '', 0)" }
                    val args: Array<Any?> = chunk.flatMap { listOf<Any?>(it, folder.id) }.toTypedArray()
                    Db.execSQL(
                        "INSERT OR IGNORE INTO ${ConversationTable.NAME} (" +
                            "${ConversationTable.USERNAME}, ${ConversationTable.PARENT_REF}, ${ConversationTable.DIGEST}, " +
                            "${ConversationTable.DIGEST_USER}, ${ConversationTable.IS_SEND}, ${ConversationTable.STATUS}, " +
                            "${ConversationTable.CONVERSATION_TIME}, ${ConversationTable.FLAG}, ${ConversationTable.UNREAD_COUNT}, " +
                            "${ConversationTable.UNREAD_MUTE_COUNT}, ${ConversationTable.CONTENT}, " +
                            "${ConversationTable.MSG_TYPE}, ${ConversationTable.CHAT_MODE}" +
                            ") VALUES $values",
                        args,
                    )
                }
        }
    }

    private fun bindMembers(bindings: Map<String, String>) {
        bindings.entries.groupBy({ it.value }, { it.key }).forEach { (folderId, members) ->
            members.chunked(SQLITE_BIND_CHUNK_SIZE - 1).forEach { chunk ->
                Db.execSQL(
                    "UPDATE ${ConversationTable.NAME} SET ${ConversationTable.PARENT_REF}=? " +
                        "WHERE ${ConversationTable.USERNAME} IN (${placeholders(chunk.size)})",
                    arrayOf<Any?>(folderId, *chunk.toTypedArray()),
                )
            }
        }
    }

    private fun deleteStoredFolders(folderIds: Set<String>) {
        folderIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            val where = "username IN (${placeholders(chunk.size)})"
            listOf(ConversationTable.NAME, ContactTable.NAME, "img_flag").forEach { table ->
                Db.execSQL("DELETE FROM $table WHERE $where", chunk.toTypedArray())
            }
        }
    }

    private fun ensureFolderConversationRow(folder: ConversationFolder) {
        Db.execSQL(
            "INSERT OR IGNORE INTO ${ConversationTable.NAME} (" +
                "${ConversationTable.USERNAME}, ${ConversationTable.PARENT_REF}, ${ConversationTable.FLAG}, " +
                "${ConversationTable.CONVERSATION_TIME}, ${ConversationTable.DIGEST}, ${ConversationTable.CONTENT}" +
                ") VALUES (?, '', ?, 0, '', '')",
            arrayOf<Any?>(folder.id, folder.pinFlag and FLAG_HIGH_MASK),
        )
    }

    private fun writeFolderContact(folder: ConversationFolder) {
        Db.execSQL(
            "REPLACE INTO ${ContactTable.NAME} (" +
                "${ContactTable.USERNAME}, ${ContactTable.NICKNAME}, ${ContactTable.TYPE}, ${ContactTable.VERIFY_FLAG}" +
                ") VALUES (?, ?, 3, 0)",
            arrayOf(folder.id, folder.name),
        )
    }

    private fun writeFolderAvatar(folderId: String) {
        Db.execSQL(
            "INSERT OR IGNORE INTO img_flag (username, imgflag, lastupdatetime, reserved1, reserved2) " +
                "VALUES (?, 3, ?, 0, ?)",
            arrayOf<Any?>(folderId, System.currentTimeMillis() / 1000, "http://stay.local/avatar/$folderId"),
        )
    }

    private fun writeFolderSummaryRow(folderId: String, summary: FolderSummary) {
        Db.execSQL(
            "UPDATE ${ConversationTable.NAME} SET " +
                "${ConversationTable.DIGEST}=?, ${ConversationTable.DIGEST_USER}=?, " +
                "${ConversationTable.IS_SEND}=?, ${ConversationTable.STATUS}=?, " +
                "${ConversationTable.CONVERSATION_TIME}=?, " +
                "${ConversationTable.FLAG}=(${ConversationTable.FLAG} & ?) | ?, " +
                "${ConversationTable.UNREAD_COUNT}=?, ${ConversationTable.UNREAD_MUTE_COUNT}=?, " +
                "${ConversationTable.CONTENT}=?, ${ConversationTable.MSG_TYPE}=?, " +
                "${ConversationTable.CHAT_MODE}=?, ${ConversationTable.ATTR_FLAG}=? " +
                "WHERE ${ConversationTable.USERNAME}=?",
            arrayOf<Any?>(
                summary.digest,
                summary.digestUser,
                summary.isSend,
                summary.status,
                summary.conversationTime,
                FLAG_HIGH_MASK,
                summary.conversationTime and FLAG_TIME_MASK,
                summary.unreadCount,
                summary.unreadMuteCount,
                summary.content,
                summary.msgType,
                summary.chatMode,
                summary.attrFlag,
                folderId,
            ),
        )
    }

    private fun reanchorFolderMembers(folderId: String, members: List<String>) {
        if (members.isEmpty()) return
        members.chunked(SQLITE_BIND_CHUNK_SIZE - 1).forEach { chunk ->
            Db.execSQL(
                "UPDATE ${ConversationTable.NAME} SET ${ConversationTable.PARENT_REF}=? " +
                    "WHERE ${ConversationTable.USERNAME} IN (${placeholders(chunk.size)}) " +
                    "AND (${ConversationTable.PARENT_REF} IS NULL OR ${ConversationTable.PARENT_REF}='')",
                arrayOf<Any?>(folderId, *chunk.toTypedArray()),
            )
        }
    }

    private fun readFolderSummaries(
        byFolder: Map<String, List<String>>,
        storedRows: Map<String, StoredFolderRow> = emptyMap(),
    ): Map<String, FolderSummary> {
        val ownerByMember = reverseMemberIndex(byFolder)
        val states = byFolder.mapValuesTo(linkedMapOf()) { SummaryAccumulator() }
        val members = ownerByMember.keys.toList()

        members.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            Db.rawQuery(
                "SELECT r.${ConversationTable.USERNAME}, r.${ConversationTable.DIGEST}, " +
                    "r.${ConversationTable.DIGEST_USER}, r.${ConversationTable.IS_SEND}, " +
                    "r.${ConversationTable.STATUS}, r.${ConversationTable.CONVERSATION_TIME}, " +
                    "r.${ConversationTable.UNREAD_COUNT}, r.${ConversationTable.CONTENT}, " +
                    "r.${ConversationTable.MSG_TYPE}, r.${ConversationTable.CHAT_MODE}, " +
                    "c.${ContactTable.TYPE}, c.${ContactTable.LV_BUFF}, " +
                    "c.${ContactTable.CON_REMARK}, c.${ContactTable.NICKNAME} " +
                    "FROM ${ConversationTable.NAME} r " +
                    "LEFT JOIN ${ContactTable.NAME} c ON c.${ContactTable.USERNAME}=r.${ConversationTable.USERNAME} " +
                    "WHERE r.${ConversationTable.USERNAME} IN (${placeholders(chunk.size)})",
                chunk.toTypedArray(),
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val username = cursor.getStringOrEmpty(ConversationTable.USERNAME)
                    val folderId = ownerByMember[username] ?: continue
                    val state = states.getValue(folderId)
                    val unread = cursor.getIntOrZero(ConversationTable.UNREAD_COUNT).coerceAtLeast(0)
                    if (unread > 0) {
                        val muted = if (username.endsWith("@chatroom")) {
                            val index = cursor.getColumnIndex(ContactTable.LV_BUFF)
                            val lvBuff = if (index >= 0 && !cursor.isNull(index)) cursor.getBlob(index) else null
                            parseChatRoomNotify(lvBuff) == 0
                        } else {
                            cursor.getIntOrZero(ContactTable.TYPE) and 512 != 0
                        }
                        if (muted) state.mutedUnread += unread else state.normalUnread += unread
                    }

                    val time = cursor.getLongOrZero(ConversationTable.CONVERSATION_TIME)
                    if (state.latest == null || time > state.latest!!.conversationTime) {
                        val nickname = cursor.getStringOrEmpty(ContactTable.NICKNAME)
                        val remark = cursor.getStringOrEmpty(ContactTable.CON_REMARK)
                        val displayName = if (username.endsWith("@chatroom")) nickname else remark.ifBlank { nickname }
                        state.latest = MemberSummaryRow(
                            digest = prefixWithConversationName(
                                displayName.takeIf { it.isNotBlank() && it != username },
                                cursor.getStringOrEmpty(ConversationTable.DIGEST),
                            ),
                            digestUser = cursor.getStringOrEmpty(ConversationTable.DIGEST_USER),
                            isSend = cursor.getIntOrZero(ConversationTable.IS_SEND),
                            status = cursor.getIntOrZero(ConversationTable.STATUS),
                            conversationTime = time,
                            content = cursor.getStringOrEmpty(ConversationTable.CONTENT),
                            msgType = cursor.getStringOrEmpty(ConversationTable.MSG_TYPE),
                            chatMode = cursor.getIntOrZero(ConversationTable.CHAT_MODE),
                        )
                    }
                }
            }
        }

        return states.mapValues { (folderId, state) ->
            val latest = state.latest
            if (latest == null) {
                FolderSummary(
                    conversationTime = storedRows[folderId]?.summary?.conversationTime
                        ?: System.currentTimeMillis(),
                )
            } else {
                FolderSummary(
                    digest = latest.digest,
                    digestUser = latest.digestUser,
                    isSend = latest.isSend,
                    status = latest.status,
                    conversationTime = latest.conversationTime.takeIf { it > 0L }
                        ?: storedRows[folderId]?.summary?.conversationTime
                        ?: System.currentTimeMillis(),
                    unreadCount = state.normalUnread,
                    unreadMuteCount = state.mutedUnread,
                    content = latest.content,
                    msgType = latest.msgType,
                    chatMode = latest.chatMode,
                )
            }
        }
    }

    private fun prefixWithConversationName(displayName: String?, digest: String): String {
        if (digest.isBlank() || displayName.isNullOrBlank()) return digest
        return "$displayName: $digest"
    }

    private fun parseChatRoomNotify(lvbuff: ByteArray?): Int? {
        if (lvbuff == null || lvbuff.size < 2 || lvbuff[0].toInt() != 0x7B) return null
        return runCatching {
            val buf = ByteBuffer.wrap(lvbuff).order(ByteOrder.BIG_ENDIAN)
            buf.position(1)
            fun skipStr() {
                val len = buf.short.toInt() and 0xFFFF
                buf.position(buf.position() + len)
            }
            buf.int
            buf.int
            skipStr()
            buf.long
            buf.int
            skipStr()
            skipStr()
            buf.int
            buf.int
            skipStr()
            skipStr()
            buf.int
        }.getOrNull()
    }

    private fun isFolderSchemaReady(): Boolean {
        folderSchemaReady?.let { return it }
        val result = runCatching {
            val conversationColumns = tableColumns(ConversationTable.NAME)
            val contactColumns = tableColumns(ContactTable.NAME)
            val missingConversationColumns = ConversationTable.REQUIRED_COLUMNS - conversationColumns
            val missingContactColumns = ContactTable.REQUIRED_COLUMNS - contactColumns
            if (missingConversationColumns.isNotEmpty() || missingContactColumns.isNotEmpty()) {
                Log2.w(
                    "[$TAG] schema mismatch: rconversation missing=${missingConversationColumns.joinToString()}, " +
                        "rcontact missing=${missingContactColumns.joinToString()}",
                )
                false
            } else {
                true
            }
        }.onFailure { Log2.w("[$TAG] inspect schema failed: ${it.message}") }.getOrNull()
        if (result != null) folderSchemaReady = result
        return result == true
    }

    private fun tableColumns(table: String): Set<String> {
        val columns = linkedSetOf<String>()
        Db.rawQuery("PRAGMA table_info($table)", emptyArray())?.use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIndex >= 0) columns += cursor.getString(nameIndex)
            }
        }
        return columns
    }

    private fun readFolderIdFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        return WeChatIntentExtra.ALL.asSequence()
            .mapNotNull { intent.getStringExtra(it) }
            .firstOrNull(::isFolderId)
    }

    private fun isFolderId(value: String): Boolean = value.startsWith(FOLDER_PREFIX)


    private fun installContactBridge() {
        val app = Core.app ?: return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Core.ACTION_REQUEST_CONVERSATIONS -> {
                        val requestId = intent.getStringExtra(Core.EXTRA_REQUEST_ID) ?: return
                        Thread {
                            val rows = runCatching { conversationRows() }.getOrDefault(emptyList())
                            val array = JSONArray()
                            rows.forEach { (username, display) ->
                                array.put(
                                    JSONObject()
                                        .put("username", username)
                                        .put("display", display),
                                )
                            }
                            runCatching {
                                app.sendBroadcast(
                                    Intent(Core.ACTION_CONVERSATIONS_RESULT)
                                        .setPackage(Core.MODULE_PACKAGE)
                                        .putExtra(Core.EXTRA_REQUEST_ID, requestId)
                                        .putExtra(Core.EXTRA_CONVERSATIONS, array.toString()),
                                )
                            }
                        }.apply {
                            name = "StayConversations"
                            isDaemon = true
                            start()
                        }
                    }

                    Core.ACTION_RELOAD_CONVERSATION_FOLDERS -> {
                        ConversationFolderStore.invalidate()
                        folderMembersCache.clear()
                        folderSchemaReady = null
                        lastFoldersRaw = Prefs.getString(Core.CONVERSATION_FOLDERS_KEY)
                        if (Prefs.conversationAggregationEnabled()) syncFoldersToDatabase()
                        else runCatching { releaseAllFolders() }
                    }
                }
            }
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Core.ACTION_REQUEST_CONVERSATIONS)
                addAction(Core.ACTION_RELOAD_CONVERSATION_FOLDERS)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                app.registerReceiver(receiver, filter)
            }
        }.onFailure { Log2.w("[$TAG] register folder bridge failed: ${it.message}") }
    }

    private fun conversationRows(): List<Pair<String, String>> {
        val rows = Db.queryRows(
            "SELECT c.username AS username, c2.conRemark AS remark, c2.nickname AS nickname, " +
                "ch.displayname AS roomname FROM rconversation c " +
                "LEFT JOIN rcontact c2 ON c2.username = c.username " +
                "LEFT JOIN chatroom ch ON ch.chatroomname = c.username " +
                "WHERE c.username NOT LIKE ?",
            arrayOf("$FOLDER_PREFIX%"),
        )
        val result = LinkedHashMap<String, String>()
        rows.forEach { row ->
            val username = row["username"]?.takeIf { it.isNotBlank() } ?: return@forEach
            if (username == "message_fold" || username == "conversationboxservice") return@forEach
            val roomname = row["roomname"].orEmpty()
            val remark = row["remark"].orEmpty()
            val nickname = row["nickname"].orEmpty()
            val display = if (username.endsWith("@chatroom")) {
                listOf(roomname, remark, nickname).firstOrNull { it.isNotBlank() } ?: username
            } else {
                listOf(remark, nickname).firstOrNull { it.isNotBlank() } ?: username
            }
            result[username] = display
        }
        return result.entries
            .map { it.key to it.value }
            .sortedBy { it.second.lowercase() }
    }


    private fun toast(context: Context?, text: String) {
        if (context == null) return
        mainHandler.post {
            runCatching { Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        var depth = 0
        while (current != null && depth < 8) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
            depth++
        }
        return null
    }

    private fun findMethod(
        clazz: Class<*>,
        name: String,
        predicate: (Method) -> Boolean,
    ): Method? {
        var c: Class<*>? = clazz
        var depth = 0
        while (c != null && c != Any::class.java && depth < 16) {
            c.declaredMethods.firstOrNull { !it.isSynthetic && it.name == name && predicate(it) }?.let { return it }
            c = c.superclass
            depth++
        }
        return null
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

    private data class StoredFolderRow(
        val flag: Long,
        val attrFlag: Int,
        val summary: FolderSummary,
    )

    private data class MemberSummaryRow(
        val digest: String,
        val digestUser: String,
        val isSend: Int,
        val status: Int,
        val conversationTime: Long,
        val content: String,
        val msgType: String,
        val chatMode: Int,
    )

    private class SummaryAccumulator {
        var latest: MemberSummaryRow? = null
        var normalUnread: Int = 0
        var mutedUnread: Int = 0
    }

    private data class FolderSummary(
        val digest: String = "",
        val digestUser: String = "",
        val isSend: Int = 0,
        val status: Int = 0,
        val conversationTime: Long = System.currentTimeMillis(),
        val unreadCount: Int = 0,
        val unreadMuteCount: Int = 0,
        val content: String = "",
        val msgType: String = "",
        val chatMode: Int = 0,
    ) {
        val attrFlag: Int
            get() = if (unreadCount == 0 && unreadMuteCount > 0) ATTR_FLAG_MUTE_BIT else 0
    }

    private object ConversationTable {
        const val NAME = "rconversation"
        const val USERNAME = "username"
        const val PARENT_REF = "parentRef"
        const val DIGEST = "digest"
        const val DIGEST_USER = "digestUser"
        const val IS_SEND = "isSend"
        const val STATUS = "status"
        const val CONVERSATION_TIME = "conversationTime"
        const val FLAG = "flag"
        const val UNREAD_COUNT = "unReadCount"
        const val UNREAD_MUTE_COUNT = "unReadMuteCount"
        const val CONTENT = "content"
        const val MSG_TYPE = "msgType"
        const val CHAT_MODE = "chatmode"
        const val ATTR_FLAG = "attrflag"

        val REQUIRED_COLUMNS = setOf(
            USERNAME, PARENT_REF, DIGEST, DIGEST_USER, IS_SEND, STATUS,
            CONVERSATION_TIME, FLAG, UNREAD_COUNT, UNREAD_MUTE_COUNT,
            CONTENT, MSG_TYPE, CHAT_MODE, ATTR_FLAG,
        )
    }

    private object ContactTable {
        const val NAME = "rcontact"
        const val USERNAME = "username"
        const val NICKNAME = "nickname"
        const val CON_REMARK = "conRemark"
        const val LV_BUFF = "lvbuff"
        const val TYPE = "type"
        const val VERIFY_FLAG = "verifyFlag"

        val REQUIRED_COLUMNS = setOf(USERNAME, NICKNAME, TYPE, CON_REMARK, LV_BUFF, VERIFY_FLAG)
    }

    private object WeChatIntentExtra {
        const val CONTACT_USER = "Contact_User"
        const val CONTACT_CHAT_ROOM_ID = "Contact_ChatRoomId"
        const val ROOM_NAME = "room_name"
        const val CHAT_USER = "Chat_User"

        val ALL = listOf(CONTACT_USER, CONTACT_CHAT_ROOM_ID, ROOM_NAME, CHAT_USER)
    }

    private object WeChatFolderPlaceholder {
        const val CONVERSATION_BOX = "conversationboxservice"
        const val MESSAGE_FOLD = "message_fold"
    }

    private fun Cursor.getStringOrEmpty(column: String): String {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getString(index) ?: "" else ""
    }

    private fun Cursor.getIntOrZero(column: String): Int {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getInt(index) else 0
    }

    private fun Cursor.getLongOrZero(column: String): Long {
        val index = getColumnIndex(column)
        return if (index >= 0 && !isNull(index)) getLong(index) else 0L
    }
}
