package com.stay.hook

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Symbols
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

 






object NotificationReplyHook {

    private const val TAG = "NotificationReply"
    private const val CHANNEL = "message_channel_new_id"
    private const val RECEIVER = "com.tencent.mm.booter.NotifyReceiver"
    private const val ACTION_REPLY = "com.stay.action.NOTIFICATION_REPLY"
    private const val REMOTE_INPUT_KEY = "stay_notification_reply_text"
    private const val EXTRA_TALKER = "stay_notification_reply_talker"
    private const val EXTRA_MARK_TALKER = "stay_notification_reply_talker_mark"
    private const val ROUTE_SCHEME = "stay"
    private const val ROUTE_AUTHORITY = "notification-reply"
    private const val REPLY_LABEL = "回复"
    private const val REPLY_HINT = "输入回复内容"
    private const val SEND_TIMEOUT_MS = 5_000L
    private const val SEND_RETRY_MS = 250L

    private val receiverBridgeInstalled = AtomicBoolean(false)
    private val itemHookInstalled = AtomicBoolean(false)

    fun installReceiverBridge(loader: ClassLoader) {
        if (!Core.isMainProcess()) return
        if (!receiverBridgeInstalled.compareAndSet(false, true)) return
        val hook = runCatching {
            val coreFactory = runCatching {
                Class.forName("androidx.core.app.CoreComponentFactory", false, loader)
            }.getOrNull()
            val appFactory = runCatching {
                Class.forName("android.app.AppComponentFactory", false, loader)
            }.getOrNull()
            val candidates = listOfNotNull(coreFactory, appFactory).distinct()
            var installed = false
            for (cls in candidates) {
                val method = runCatching {
                    cls.getMethod(
                        "instantiateReceiver",
                        ClassLoader::class.java,
                        String::class.java,
                        Intent::class.java,
                    )
                }.getOrNull() ?: continue
                runCatching {
                    Hooks.hookMethod(method, object : HookCallback() {
                        override fun beforeHookedMethod(param: HookParam) {
                            val className = param.args.getOrNull(1) as? String
                            val intent = param.args.getOrNull(2) as? Intent
                            if (className != RECEIVER || intent == null || intent.action != ACTION_REPLY) return
                            val component = intent.component ?: return
                            if (component.packageName != Core.HOST_PACKAGE || component.className != RECEIVER) return
                            param.result = replyReceiver
                        }
                    })
                    installed = true
                }.onFailure { Log2.w("[$TAG] 挂钩 ${cls.name}.instantiateReceiver 失败：${it.message}") }
                if (installed) break
            }
            installed
        }.getOrElse {
            Log2.w("[$TAG] 安装通知回复接收器桥接失败：${it.message}")
            false
        }
        if (!hook) {
            receiverBridgeInstalled.set(false)
            Log2.w("[$TAG] 通知回复接收器桥接未安装")
        } else {
        }
    }

    fun install(loader: ClassLoader) {
        if (Core.isMainProcess()) installReceiverBridge(loader)
        installNotificationItemHook(loader)
    }

    private fun installNotificationItemHook(loader: ClassLoader) {
        if (!itemHookInstalled.compareAndSet(false, true)) return
        val ok = runCatching {
            val cls = Class.forName("com.tencent.mm.booter.notification.NotificationItem", false, loader)
            val methods = cls.declaredMethods.filter { method ->
                !method.isSynthetic &&
                    method.returnType == Void.TYPE &&
                    method.parameterTypes.size == 1 &&
                    method.parameterTypes[0] == Context::class.java
            }
            val postMethod = methods.firstOrNull { it.name == "a" } ?: methods.firstOrNull()
            val talkerField = cls.declaredFields.firstOrNull { field ->
                !Modifier.isStatic(field.modifiers) && field.type == String::class.java
            }
            val notificationField = cls.declaredFields.firstOrNull { field ->
                !Modifier.isStatic(field.modifiers) && Notification::class.java.isAssignableFrom(field.type)
            }
            if (postMethod == null || talkerField == null || notificationField == null) {
                error("NotificationItem 字段/方法不完整 post=${postMethod != null} talker=${talkerField != null} notification=${notificationField != null}")
            }
            postMethod.isAccessible = true
            talkerField.isAccessible = true
            notificationField.isAccessible = true
            Hooks.hookMethod(postMethod, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    if (!prefBool(Prefs.NOTIFICATION_REPLY_ENABLED, false)) return
                    val item = param.thisObject ?: return
                    val talker = runCatching { talkerField.get(item) as? String }.getOrNull() ?: return
                    val notification = runCatching { notificationField.get(item) as? Notification }.getOrNull() ?: return
                    val context = (param.args.getOrNull(0) as? Context) ?: Core.app ?: return
                    runCatching { injectReplyAction(context, talker, notification) }
                        
                }
            })
            true
        }.getOrElse {
            Log2.w("[$TAG] 安装通知回复按钮 hook 失败：${it.message}")
            false
        }
        if (!ok) itemHookInstalled.set(false)
    }

    @Suppress("DEPRECATION")
    private fun injectReplyAction(context: Context, talker: String, notification: Notification) {
        if (talker.isBlank()) return
        if (notification.channelId != CHANNEL) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val existing = notification.actions
        if (existing != null && existing.any { action ->
                action?.remoteInputs?.any { input -> input?.allowFreeFormInput == true } == true
            }) return
        if (existing != null && existing.any { action ->
                action?.remoteInputs?.any { input -> input?.resultKey == REMOTE_INPUT_KEY } == true
            }) return

        val route = Uri.Builder()
            .scheme(ROUTE_SCHEME)
            .authority(ROUTE_AUTHORITY)
            .appendPath(talker)
            .build()
        val replyIntent = Intent(ACTION_REPLY)
            .setComponent(ComponentName(Core.HOST_PACKAGE, RECEIVER))
            .setData(route)
            .putExtra(EXTRA_TALKER, talker)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val input = RemoteInput.Builder(REMOTE_INPUT_KEY)
            .setLabel(REPLY_HINT)
            .setAllowFreeFormInput(true)
            .build()
        val actionIcon = Icon.createWithResource("android", android.R.drawable.ic_menu_send)
        val action = Notification.Action.Builder(
            actionIcon,
            REPLY_LABEL,
            pendingIntent,
        )
            .addRemoteInput(input)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(false)
            .setAuthenticationRequired(false)
            .build()

        val actions = existing?.toMutableList() ?: mutableListOf()
        actions.add(action)
        notification.actions = actions.toTypedArray()
        val extras = notification.extras ?: Bundle().also { notification.extras = it }
        extras.putString(EXTRA_MARK_TALKER, talker)
    }

    private val replyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_REPLY) return
            val talker = intent.getStringExtra(EXTRA_TALKER).orEmpty()
            if (talker.isBlank()) return
            val data = intent.data
            if (data?.scheme != ROUTE_SCHEME ||
                data.authority != ROUTE_AUTHORITY ||
                data.lastPathSegment != talker
            ) {
                Log2.w("[$TAG] 忽略路由不匹配的通知回复")
                return
            }
            val text = RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence(REMOTE_INPUT_KEY)
                ?.toString()
                ?.trim()
                .orEmpty()
            if (text.isEmpty()) return
            val pending = runCatching { goAsync() }.getOrNull()
            val appContext = runCatching { context.applicationContext }.getOrNull() ?: context
            Thread({
                try {
                    handleReply(appContext, talker, text)
                } finally {
                    runCatching { pending?.finish() }
                }
            }, "Stay-NotificationReply").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handleReply(context: Context, talker: String, text: String) {
        if (!prefBool(Prefs.NOTIFICATION_REPLY_ENABLED, false)) {
            Log2.w("[$TAG] 通知回复已禁用，忽略本次回复")
            return
        }
        val sent = sendTextWithRetry(talker, text)
        val manager = runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull()
        if (!sent) {
            Log2.w("[$TAG] 通知回复发送失败 talker=$talker")
            if (manager != null) refreshForTalker(context, manager, talker)
            return
        }
        val closeOnSend = prefBool(Prefs.NOTIFICATION_REPLY_CLOSE_ON_SEND, true)
        val markRead = prefBool(Prefs.NOTIFICATION_REPLY_MARK_READ, true)
        val snapshots = if (!closeOnSend && manager != null) {
            activeForTalker(manager, talker).mapNotNull { status ->
                val copy = runCatching { status.notification.clone() }.getOrNull() ?: return@mapNotNull null
                ReplySnapshot(status.tag, status.id, copy)
            }
        } else {
            emptyList()
        }
        if (markRead) {
            runCatching { markAsRead(talker) }
                
        }
        if (manager == null) return
        if (closeOnSend) {
            cancelForTalker(manager, talker)
        } else {
            val active = activeForTalker(manager, talker)
            if (active.isNotEmpty()) {
                active.forEach { status ->
                    runCatching { status.notification.clone() }.getOrNull()?.let { original ->
                        repost(context, manager, status.tag, status.id, original)
                    }
                }
            } else {
                snapshots.forEach { snapshot ->
                    repost(context, manager, snapshot.tag, snapshot.id, snapshot.notification)
                }
            }
        }
    }

    private data class ReplySnapshot(val tag: String?, val id: Int, val notification: Notification)

    private fun prefBool(key: String, default: Boolean): Boolean {
        if (Core.bootstrapped) return Prefs.getBool(key, default)
        return runCatching {
            Hooks.readRemoteBoolean(Core.MODULE_PREFS_NAME, key, Prefs.getBool(key, default))
        }.getOrDefault(Prefs.getBool(key, default))
    }

    private fun sendTextWithRetry(talker: String, text: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + SEND_TIMEOUT_MS
        while (true) {
            if (Symbols.sendMsgParamClass != null && Symbols.sendMsgParamFactory != null) {
                val ok = runCatching { ForwardMessagesHook.sendTextMessage(talker, text) }
                    
                    .getOrDefault(false)
                if (ok) return true
            }
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0L) return false
            try {
                Thread.sleep(minOf(SEND_RETRY_MS, remaining))
            } catch (_: InterruptedException) {
                return false
            }
        }
    }

    private fun markAsRead(talker: String): Boolean {
        val update = Symbols.convUpdateUnread ?: return false
        val getter = Symbols.convStorageGetter ?: return false
        val serviceGet = Symbols.serviceGet ?: return false
        return runCatching {
            update.isAccessible = true
            getter.isAccessible = true
            serviceGet.isAccessible = true
            val service = serviceGet.invoke(null, getter.declaringClass) ?: return false
            val storage = getter.invoke(service) ?: return false
            update.invoke(storage, talker)
            true
        }.getOrDefault(false)
    }

    private fun activeForTalker(manager: NotificationManager, talker: String): List<StatusBarNotification> {
        return runCatching {
            manager.activeNotifications.filter { status ->
                runCatching {
                    status.notification?.extras?.getString(EXTRA_MARK_TALKER) == talker
                }.getOrDefault(false)
            }
        }.getOrDefault(emptyList())
    }

    private fun cancelForTalker(manager: NotificationManager, talker: String) {
        activeForTalker(manager, talker).forEach { status ->
            runCatching {
                val tag = status.tag
                if (tag == null) manager.cancel(status.id) else manager.cancel(tag, status.id)
            }
        }
    }

    private fun refreshForTalker(context: Context, manager: NotificationManager, talker: String) {
        activeForTalker(manager, talker).forEach { status ->
            runCatching { status.notification.clone() }.getOrNull()?.let { original ->
                repost(context, manager, status.tag, status.id, original)
            }
        }
    }

    private fun repost(
        context: Context,
        manager: NotificationManager,
        tag: String?,
        id: Int,
        original: Notification,
    ) {
        runCatching {
            val updated = Notification.Builder.recoverBuilder(context, original)
                .setOnlyAlertOnce(true)
                .build()
            if (tag == null) {
                manager.notify(id, updated)
            } else {
                manager.notify(tag, id, updated)
            }
        }
    }
}
