package com.stay.hook

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import android.widget.ImageView
import com.stay.core.Core
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.aggregation.ConversationAggregation
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import com.stay.dex.DexKitLoader
import com.stay.group.GroupResolver
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import org.json.JSONArray
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

object CustomAvatars {

    private const val TAG = "CustomAvatars"

    @Volatile
    private var installed = false

    @Volatile
    private var loadedRevision = Long.MIN_VALUE

    @Volatile
    private var avatarMap: Map<String, String> = emptyMap()

    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true

        installContactBridge()

        val methods = resolveAvatarMethods(loader)
        var hooked = 0
        methods.forEach { method ->
            runCatching {
                Hooks.hookMethod(method, object : HookCallback() {
                    override fun beforeHookedMethod(param: HookParam) {
                        runCatching { applyAvatar(param) }
                            
                    }
                })
                hooked++
            }.onFailure { Log2.w("hook 头像加载失败：${it.message}") }
        }
    }

    private fun applyAvatar(param: HookParam) {
        val imageView = param.args.getOrNull(0) as? ImageView ?: return
        var username = param.args.getOrNull(1) as? String ?: return
        if (ConversationAggregation.isAggregationFolderId(username)) {
            avatarFor(username)?.let { base64 ->
                val bitmap = decode(base64, username) ?: return
                imageView.scaleType = ImageView.ScaleType.FIT_XY
                imageView.setImageBitmap(bitmap)
                imageView.invalidate()
                param.result = null
                return
            }
            val fallback = ConversationAggregation.fallbackAvatarMember(username) ?: return
            val fallbackBase64 = avatarFor(fallback)
            if (fallbackBase64 != null) {
                val bitmap = decode(fallbackBase64, fallback) ?: return
                imageView.scaleType = ImageView.ScaleType.FIT_XY
                imageView.setImageBitmap(bitmap)
                imageView.invalidate()
                param.result = null
                return
            }
            username = fallback
            param.args[1] = username
        }
        if (!Prefs.customAvatarEnabled()) return
        val base64 = avatarFor(username) ?: return
        val bitmap = decode(base64, username) ?: return

        imageView.scaleType = ImageView.ScaleType.FIT_XY
        imageView.setImageBitmap(bitmap)
        imageView.invalidate()

        param.result = null
    }

    private fun avatarFor(username: String): String? {
        refreshMap()
        return avatarMap[username]
    }

    private fun refreshMap() {
        val revision = Prefs.getString(Core.CUSTOM_AVATAR_REVISION)?.toLongOrNull() ?: 0L
        if (revision == loadedRevision && avatarMap.isNotEmpty()) return
        synchronized(this) {
            if (revision == loadedRevision && avatarMap.isNotEmpty()) return
            val raw = Prefs.getString(Core.CUSTOM_AVATARS).orEmpty()
            val parsed = LinkedHashMap<String, String>()
            if (raw.isNotBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    obj.keys().forEach { key ->
                        val value = obj.optString(key)
                        if (key.isNotBlank() && value.isNotBlank()) parsed[key] = value
                    }
                }.onFailure { Log2.w("解析自定义头像配置失败：${it.message}") }
            }
            avatarMap = parsed
            loadedRevision = revision
            bitmapCache.clear()
        }
    }

    private fun decode(base64: String, username: String): Bitmap? {
        val roundEnabled = Prefs.roundAvatarEnabled()
        val radiusFactor = if (roundEnabled) Prefs.roundAvatarRadiusFactor() else 0f
        val key = "$username|${base64.hashCode()}|$radiusFactor"
        bitmapCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return null
        val raw = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return null
        val bitmap = if (roundEnabled) RoundAvatarHook.roundBitmap(raw, radiusFactor) else raw
        bitmapCache[key] = bitmap
        return bitmap
    }

    private val contactBridgeRegistered = java.util.concurrent.atomic.AtomicBoolean(false)

    fun installContactBridge() {
        if (!contactBridgeRegistered.compareAndSet(false, true)) return
        val app = Core.app
        if (app == null) {
            contactBridgeRegistered.set(false)
            return
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val requestId = intent.getStringExtra(Core.EXTRA_REQUEST_ID) ?: return
                Thread {
                    val includeGroups = intent.getBooleanExtra(Core.EXTRA_CONTACTS_INCLUDE_GROUPS, false)
                    val deadline = android.os.SystemClock.uptimeMillis() + 8_000L
                    while (!Db.ready() && android.os.SystemClock.uptimeMillis() < deadline) {
                        runCatching { Thread.sleep(100L) }
                    }
                    val rows = runCatching {
                        if (includeGroups) GroupResolver.allBlockTargets() else GroupResolver.allFriends()
                    }.getOrDefault(emptyList())
                    val array = JSONArray()
                    rows.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("username", row.username)
                                .put("display", row.display),
                        )
                    }
                    val reply = Intent(Core.ACTION_CONTACTS_RESULT)
                        .setPackage(Core.MODULE_PACKAGE)
                        .putExtra(Core.EXTRA_REQUEST_ID, requestId)
                        .putExtra(Core.EXTRA_CONTACTS, array.toString())
                    runCatching { app.sendBroadcast(reply) }
                        
                }.apply {
                    name = "ShanhaiContacts"
                    isDaemon = true
                    start()
                }
            }
        }

        runCatching {
            val filter = IntentFilter(Core.ACTION_REQUEST_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                app.registerReceiver(receiver, filter)
            }
        }.onFailure {
            contactBridgeRegistered.set(false)
            Log2.w("注册好友列表广播失败：${it.message}")
        }
    }

    private fun resolveAvatarMethods(loader: ClassLoader): List<Method> {
        if (!DexKitLoader.ensureLoaded()) {
            Log2.w("DexKit 不可用，跳过自定义头像挂点")
            return emptyList()
        }
        val bridge = DexKit.get(loader) ?: run {
            Log2.e("头像解析：DexKit 不可用", null)
            return emptyList()
        }

        val methods = LinkedHashSet<Method>()

        fun add(data: MethodData?) {
            data ?: return
            runCatching {
                val descriptor = Descriptor.of(data.className, data.methodName, data.methodSign)
                methods.add(Descriptor(descriptor).method(loader))
            }
        }

        try {

            bridge.findMethod {
                searchPackages("com.tencent.mm.pluginsdk.ui")
                matcher {
                    usingEqStrings("MicroMsg.AvatarDrawable", "imageView is null")
                    paramTypes("android.widget.ImageView", "java.lang.String", "float", "boolean")
                    returnType = "void"
                    addInvoke {
                        declaredClass = "android.view.View"
                        name = "invalidate"
                    }
                }
            }.firstOrNull().let(::add)

            bridge.findMethod {
                matcher {
                    paramTypes(
                        "android.widget.ImageView",
                        "java.lang.String",
                        "java.lang.String",
                        "float",
                    )
                    returnType = "void"
                    usingEqStrings("MicroMsg.AvatarGetContactServiceHelper", "put stack into pool: ")
                }
            }.firstOrNull().let(::add)

            bridge.findMethod {
                matcher {
                    declaredClass {
                        usingEqStrings("MicroMsg.AvatarGetContactServiceHelper", "put stack into pool: ")
                    }
                    usingEqStrings("imageView")
                    paramTypes("android.widget.ImageView", "java.lang.String")
                    returnType = "void"
                    usingNumbers(30000)
                }
            }.firstOrNull().let(::add)

            val avatarClass = bridge.findClass {
                searchPackages("com.tencent.mm.feature.avatar")
                matcher {
                    usingEqStrings("MicroMsg.AvatarDrawable", "imageView is null", "?access_token=")
                }
            }.firstOrNull()?.name
            if (avatarClass != null) {
                val simple = runCatching {
                    bridge.findMethod {
                        matcher {
                            declaredClass(avatarClass)
                            paramTypes("android.widget.ImageView", "java.lang.String")
                            returnType = "void"
                            usingNumbers(0.5f)
                        }
                    }.firstOrNull()
                }.getOrNull() ?: runCatching {
                    bridge.findMethod {
                        matcher {
                            declaredClass(avatarClass)
                            paramTypes("android.widget.ImageView", "java.lang.String")
                            returnType = "void"
                            addInvoke {
                                declaredClass = "android.view.View"
                                name = "invalidate"
                            }
                        }
                    }.firstOrNull()
                }.getOrNull()
                add(simple)
            }

            bridge.findMethod {
                searchPackages("com.tencent.mm.pluginsdk.ui")
                matcher {
                    paramTypes("android.widget.ImageView", "java.lang.String")
                    returnType = "void"
                    usingEqStrings("MicroMsg.AvatarDrawable")
                }
            }.firstOrNull().let(::add)

        } catch (t: Throwable) {
            Log2.e("头像挂点解析异常", t)
        }

        return methods.toList()
    }
}
