package com.stay.hook

import android.app.Activity
import android.content.Context
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.stay.core.Core
import com.stay.core.HookCallback
import com.stay.core.HookParam
import com.stay.core.Hooks
import com.stay.core.Log2
import com.stay.core.Prefs
import com.stay.dex.Descriptor
import com.stay.dex.DexKit
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

 





object MomentsForwardHook {

    private const val TAG = "MomentsForward"
    internal const val ITEM_FORWARD = 0x53544631
    internal const val ITEM_QUICK = 0x53544632

    private const val SNS_INFO_CLASS = "com.tencent.mm.plugin.sns.storage.SnsInfo"
    private const val TIMELINE_CLASS = "com.tencent.mm.protocal.protobuf.TimeLineObject"
    private const val SNS_UPLOAD_UI = "com.tencent.mm.plugin.sns.ui.SnsUploadUI"

    private val bindings = Collections.synchronizedMap(WeakHashMap<MenuItem, SnsSnapshot>())
    private val pending = Collections.synchronizedMap(HashMap<Int, SnsSnapshot>())

    @Volatile
    private var installed = false

    internal data class SnsSnapshot(
        val activity: Activity?,
        val snsInfo: Any?,
        val timeline: Any?,
        val localId: String?,
        val source: Any? = null,
    )

    internal class Symbols {
        var snsInfoClass: Class<*>? = null
        var timelineClass: Class<*>? = null
        var mediaClass: Class<*>? = null
        var contentObjClass: Class<*>? = null
        var snsUploadUiClass: Class<*>? = null

        var getSnsInfoStorage: Method? = null
        var getByLocalId: Method? = null
        var getAccSnsPath: Method? = null
        var getMediaFilePath: Method? = null
        var getSnsBigName: Method? = null
        var getSnsThumbName: Method? = null
        var getSnsVideoFullPath: Method? = null
        var getSnsVideoPath: Method? = null
        var getSnsVideoThumbImagePath: Method? = null
        var isDownloadFinish: Method? = null
        var genCdnMediaId: Method? = null
        var getSnsDownManager: Method? = null
        var addDownLoadSns: Method? = null
        var decodeElementCtor: Constructor<*>? = null
        var getSnsVideoService: Method? = null
        var addSnsVideoTask: Method? = null
        var uploadCtor: Constructor<*>? = null
        var uploadCommit: Method? = null
        var uploadSetContentDes: Method? = null
        var uploadAddImage: Method? = null
        var uploadAddSight: Method? = null
        var uploadSetUploadList: Method? = null
        var uploadElementClass: Class<*>? = null
        var vfsInputStream: Method? = null
        var vfsExists: Method? = null
        var vfsLength: Method? = null
        var livePhotoMediaClass: Class<*>? = null
        var livePhotoMediaCtor: Constructor<*>? = null
        var downloadScene: Any? = null
        var sendAppMsg: Method? = null
        var sendImagePath: Method? = null
        var videoParamsCtor: Constructor<*>? = null
        var videoElementCtor: Constructor<*>? = null
        var videoOptionCtor: Constructor<*>? = null
        var videoGalleryConst: Any? = null
        var videoCreateTask: Method? = null
        var videoFilename: Method? = null
        var videoSubmit: Method? = null
        var videoSubmitOwner: Any? = null
    }

    internal val symbols = Symbols()

    @Volatile
    internal var hostLoader: ClassLoader? = null

    fun install(loader: ClassLoader) {
        if (installed) return
        installed = true
        hostLoader = loader
        val bridge = DexKit.get(loader)
        if (bridge == null) {
            Log2.w("[$TAG] DexKit 不可用，跳过朋友圈转发")
            return
        }
        try {
            resolveSymbols(bridge, loader)
            val createMethods = locateCreateMethods(bridge, loader)
            val clickMethods = locateClickMethods(bridge, loader)
            if (createMethods.isEmpty() || clickMethods.isEmpty()) {
                Log2.w("[$TAG] 菜单锚点未命中 create=${createMethods.size} click=${clickMethods.size}")
                return
            }
            createMethods.forEach { hookMenuCreate(it) }
            clickMethods.forEach { hookMenuClick(it) }
        } catch (t: Throwable) {
            Log2.e("[$TAG] 安装异常", t)
        }
    }

    private fun resolveSymbols(bridge: DexKitBridge, loader: ClassLoader) {
        symbols.snsInfoClass = cls(loader, SNS_INFO_CLASS)
        symbols.timelineClass = cls(loader, TIMELINE_CLASS)
        symbols.snsUploadUiClass = cls(loader, SNS_UPLOAD_UI)
        symbols.contentObjClass = runCatching {
            symbols.timelineClass?.getDeclaredField("ContentObj")?.type
        }.getOrNull()

        symbols.getSnsInfoStorage = find(bridge, loader, "getSnsInfoStorage", "com.tencent.mm.plugin.sns.model.SnsCore") {
            paramCount = 0
            modifiers = Modifier.PUBLIC or Modifier.STATIC
        }
        symbols.getByLocalId = find(bridge, loader, "getByLocalId", "com.tencent.mm.plugin.sns.storage.SnsInfoStorage") {
            paramTypes("java.lang.String")
            returnType = SNS_INFO_CLASS
        }
        symbols.getAccSnsPath = find(bridge, loader, "getAccSnsPath", "com.tencent.mm.plugin.sns.model.SnsCore") {
            paramCount = 0
            returnType = "java.lang.String"
        }
        symbols.getMediaFilePath = find(bridge, loader, "getMediaFilePath", "com.tencent.mm.plugin.sns.model.SnsPathHelper") {
            paramTypes("java.lang.String", "java.lang.String")
            returnType = "java.lang.String"
        }
        symbols.getSnsBigName = find(bridge, loader, "getSnsBigName", "com.tencent.mm.plugin.sns.data.SnsUtil") {
            paramCount = 1
            returnType = "java.lang.String"
        }
        symbols.getSnsThumbName = find(bridge, loader, "getSnsThumbName", "com.tencent.mm.plugin.sns.data.SnsUtil") {
            paramCount = 1
            returnType = "java.lang.String"
        }
        symbols.getSnsVideoFullPath = find(bridge, loader, "getSnsVideoFullPath", "com.tencent.mm.plugin.sns.model.SnsVideoLogic") {
            paramTypes("java.lang.String", null)
            returnType = "java.lang.String"
        }
        symbols.isDownloadFinish = find(bridge, loader, "isDownloadFinish", "com.tencent.mm.plugin.sns.model.SnsVideoLogic") {
            paramTypes("java.lang.String", null)
            returnType = "java.lang.String"
        }
        symbols.getSnsVideoPath = find(bridge, loader, "getSnsVideoPath", "com.tencent.mm.plugin.sns.model.SnsVideoLogic") {
            paramCount = 1
            returnType = "java.lang.String"
        }
        symbols.getSnsVideoThumbImagePath = find(bridge, loader, "getSnsVideoThumbImagePath", "com.tencent.mm.plugin.sns.model.SnsVideoLogic") {
            paramCount = 1
            returnType = "java.lang.String"
        }
        symbols.genCdnMediaId = find(bridge, loader, "genCdnMediaId", "com.tencent.mm.plugin.sns.model.SnsVideoLogic") {
            paramTypes("int", null)
            returnType = "java.lang.String"
        }
        symbols.getSnsDownManager = find(bridge, loader, "getSnsDownManager", "com.tencent.mm.plugin.sns.model.SnsCore") {
            paramCount = 0
            modifiers = Modifier.PUBLIC or Modifier.STATIC
        }
        symbols.addDownLoadSns = find(bridge, loader, "addDownLoadSns", "com.tencent.mm.plugin.sns.model.DownloadManager") {
            paramCount = 4
            returnType = "boolean"
        }
        symbols.mediaClass = symbols.addDownLoadSns?.parameterTypes?.firstOrNull()
        symbols.decodeElementCtor = runCatching {
            val decodeClass = bridge.findClass {
                matcher { usingEqStrings("getDecodeType", "com.tencent.mm.plugin.sns.data.SnsDecodeElment") }
            }.firstOrNull()?.name?.let { cls(loader, it) }
                ?: cls(loader, "com.tencent.mm.plugin.sns.data.SnsDecodeElment")
            val media = symbols.mediaClass
            decodeClass?.declaredConstructors?.firstOrNull { c ->
                media != null && c.parameterTypes.size == 1 && c.parameterTypes[0] == media
            }?.apply { isAccessible = true }
        }.getOrNull()

        symbols.downloadScene = findDownloadScene(loader)
        symbols.getSnsVideoService = find(bridge, loader, "getSnsVideoService", "com.tencent.mm.plugin.sns.model.SnsCore") {
            paramCount = 0
            modifiers = Modifier.PUBLIC or Modifier.STATIC
        }
        symbols.addSnsVideoTask = find(bridge, loader, "addSnsVideoTask", "com.tencent.mm.plugin.sns.model.SnsVideoService") {
            paramCount = 7
            returnType = "boolean"
        }


        val uploadClass = runCatching {
            bridge.findClass {
                matcher { usingEqStrings("MicroMsg.UploadPackHelper", "commit sns info ret %d, typeFlag %d sightMd5 %s") }
            }.firstOrNull()?.name?.let { cls(loader, it) }
        }.getOrNull()
        if (uploadClass != null) {
            symbols.uploadCtor = uploadClass.declaredConstructors.firstOrNull {
                it.parameterTypes.size == 2 && it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    Context::class.java.isAssignableFrom(it.parameterTypes[1])
            }?.apply { isAccessible = true }
            symbols.uploadCommit = findInClass(bridge, loader, uploadClass.name, "commit") {
                paramCount = 0
                returnType = "int"
            }
            symbols.uploadSetContentDes = findInClass(bridge, loader, uploadClass.name, "setContentDes") {
                paramTypes("java.lang.String")
            }
            symbols.uploadAddImage = findInClass(bridge, loader, uploadClass.name, "addImageMediaObjByPath") {
                paramTypes("java.lang.String", "java.lang.String")
                returnType = "boolean"
            }
            symbols.uploadAddSight = findInClass(bridge, loader, uploadClass.name, "addSightObjectByPath") {
                paramCount = 5
                returnType = "boolean"
            }
            symbols.uploadSetUploadList = findInClass(bridge, loader, uploadClass.name, "setUploadList") {
                paramCount = 1
                paramTypes("java.util.List")
                returnType = "void"
            }
        }

        symbols.uploadElementClass = runCatching {
            bridge.findClass {
                matcher { usingEqStrings("MicroMsg.SnsUploadElment", "path:%s model:%s") }
            }.firstOrNull()?.name?.let { cls(loader, it) }
        }.getOrNull() ?: cls(loader, "com.tencent.mm.plugin.sns.data.w0")


        val vfs = cls(loader, "com.tencent.mm.vfs.d7")
        symbols.vfsInputStream = vfs?.declaredMethods?.firstOrNull {
            Modifier.isStatic(it.modifiers) && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == String::class.java &&
                java.io.InputStream::class.java.isAssignableFrom(it.returnType)
        }?.apply { isAccessible = true }
        symbols.vfsExists = vfs?.declaredMethods?.firstOrNull {
            it.name == "j" && Modifier.isStatic(it.modifiers) && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == String::class.java && it.returnType == Boolean::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        symbols.vfsLength = vfs?.declaredMethods?.firstOrNull {
            it.name == "k" && Modifier.isStatic(it.modifiers) &&
                it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java &&
                it.returnType == Long::class.javaPrimitiveType
        }?.apply { isAccessible = true }


        symbols.livePhotoMediaClass = cls(loader, "com.tencent.mm.plugin.gallery.model.GalleryItem\$LivePhotoMediaItem")
        symbols.livePhotoMediaCtor = symbols.livePhotoMediaClass?.declaredConstructors?.firstOrNull {
            it.parameterTypes.size == 4 && it.parameterTypes[0] == Long::class.javaPrimitiveType &&
                it.parameterTypes[1] == String::class.java
        }?.apply { isAccessible = true }


        symbols.sendAppMsg = runCatching {
            bridge.findMethod {
                matcher {
                    declaredClass { usingStrings("MicroMsg.AppMsgLogic", "summerbig content url:") }
                    modifiers = Modifier.STATIC
                    returnType = "int"
                    paramTypes(
                        "com.tencent.mm.opensdk.modelmsg.WXMediaMessage",
                        "java.lang.String",
                        "java.lang.String",
                        "java.lang.String",
                        "int",
                        "java.lang.String",
                    )
                }
            }.firstOrNull()?.let {
                Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader)
            }?.apply { isAccessible = true }
        }.getOrNull()

        resolveChatMediaSymbols(bridge, loader)
    }

     
    private fun resolveChatMediaSymbols(bridge: DexKitBridge, loader: ClassLoader) {

        runCatching {
            bridge.findMethod {
                matcher {
                    usingStrings("sendImg: args error")
                    returnType = "void"
                    paramCount = 9
                }
            }.mapNotNull { data ->
                runCatching {
                    Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
                }.getOrNull()
            }.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 9 && Context::class.java.isAssignableFrom(p[0]) &&
                    p[1] == String::class.java && p[2] == String::class.java &&
                    (p[3] == Int::class.javaPrimitiveType || p[3] == Integer::class.java) &&
                    p[4] == String::class.java && p[5] == String::class.java &&
                    p[6] == String::class.java
            }?.apply { isAccessible = true }
        }
            .getOrNull()?.let { symbols.sendImagePath = it }


        var stage = "paramsClass"
        runCatching {
            val rawParamsClasses = bridge.findClass {
                matcher { usingStrings("VideoSendParams(toUser='") }
            }.mapNotNull { runCatching { cls(loader, it.name) }.getOrNull() }.distinct()
            val paramsClass = rawParamsClasses.firstOrNull { c ->
                c.declaredConstructors.count { ctor ->
                    val p = ctor.parameterTypes
                    p.size == 4 && p[0] == String::class.java &&
                        p[2] == Boolean::class.javaPrimitiveType
                } == 1
            } ?: error("paramsClass candidates=${rawParamsClasses.size}")
            stage = "paramsCtor"
            val paramsCtor = paramsClass.declaredConstructors.firstOrNull { ctor ->
                val p = ctor.parameterTypes
                p.size == 4 && p[0] == String::class.java &&
                    p[2] == Boolean::class.javaPrimitiveType
            }?.apply { isAccessible = true } ?: error("paramsCtor")
            val pt = paramsCtor.parameterTypes
            stage = "elementCtor"
            val elementCtor = pt[1].declaredConstructors.firstOrNull { ctor ->
                val p = ctor.parameterTypes
                p.size == 9 && p[0] == String::class.java && p[1] == String::class.java &&
                    p[2] == String::class.java && p[3] == Boolean::class.javaPrimitiveType &&
                    p[4] == Int::class.javaPrimitiveType && p[7] == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true } ?: error("elementCtor class=${pt[1].name}")
            stage = "optionCtor"
            val optionCtor = pt[3].declaredConstructors.firstOrNull { ctor ->
                ctor.parameterCount == 1 && ctor.parameterTypes[0].isEnum
            }?.apply { isAccessible = true } ?: error("optionCtor class=${pt[3].name}")
            val gallery = optionCtor.parameterTypes[0].enumConstants?.firstOrNull {
                (it as? Enum<*>)?.name == "FromGallery"
            } ?: error("FromGallery")
            stage = "submit"
            val rawSubmit = bridge.findMethod {
                matcher {
                    usingStrings("MicroMsg.video.VideoSendFeatureServicesendAsync only support SendVideoTask Type")
                }
            }.mapNotNull { data ->
                runCatching {
                    Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
                }.getOrNull()
            }
            val submit = rawSubmit.filter { m ->
                !Modifier.isStatic(m.modifiers) && m.parameterCount == 1
            }.distinctBy { it.toGenericString() }.singleOrNull()
                ?: error("submit raw=${rawSubmit.size}")
            stage = "createTask"
            val submitParam = submit.parameterTypes[0]
            val createTask = submit.declaringClass.declaredMethods.firstOrNull { m ->
                !Modifier.isStatic(m.modifiers) && m.parameterCount == 1 &&
                    m.parameterTypes[0] == paramsClass && m.returnType != Void.TYPE &&
                    submitParam.isAssignableFrom(m.returnType)
            } ?: error("createTask service=${submit.declaringClass.name} param=${submitParam.name}")
            stage = "filename"
            val rawFilename = bridge.findMethod {
                matcher {
                    usingStrings("yyMMddHHmmss", "@")
                    returnType = "java.lang.String"
                    paramTypes("java.lang.String")
                }
            }.mapNotNull { data ->
                runCatching {
                    Descriptor(Descriptor.of(data.className, data.methodName, data.methodSign)).method(loader)
                }.getOrNull()
            }.filter { m ->
                Modifier.isStatic(m.modifiers) && m.returnType == String::class.java &&
                    m.parameterTypes.contentEquals(arrayOf(String::class.java))
            }.distinctBy { it.toGenericString() }
            val filename = rawFilename.singleOrNull()
                ?: error("filename candidates=${rawFilename.joinToString(",") { it.declaringClass.name + "." + it.name }}")
            val ownerField = submit.declaringClass.declaredFields.firstOrNull {
                Modifier.isStatic(it.modifiers) && it.type == submit.declaringClass
            }
            val owner = ownerField?.let { f ->
                runCatching {
                    f.isAccessible = true
                    f.get(null)
                }.getOrNull()
            }
            submit.isAccessible = true
            createTask.isAccessible = true
            filename.isAccessible = true
            symbols.videoParamsCtor = paramsCtor
            symbols.videoElementCtor = elementCtor
            symbols.videoOptionCtor = optionCtor
            symbols.videoGalleryConst = gallery
            symbols.videoCreateTask = createTask
            symbols.videoFilename = filename
            symbols.videoSubmit = submit
            symbols.videoSubmitOwner = owner
        }.onFailure { Log2.w("[$TAG] resolve video send 失败 stage=$stage: ${it.message}") }
    }

    private fun findDownloadScene(loader: ClassLoader): Any? {
        val cls = cls(loader, "com.tencent.mm.storage.t7") ?: return null
        for (f in cls.declaredFields) {
            if (!Modifier.isStatic(f.modifiers)) continue
            f.isAccessible = true
            val value = runCatching { f.get(null) }.getOrNull() ?: continue
            val name = runCatching {
                value.javaClass.getDeclaredField("a").apply { isAccessible = true }.get(value) as? String
            }.getOrNull()
            if (name == "timeline") return value
        }
        return null
    }

    private fun cls(loader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    private fun find(
        bridge: DexKitBridge,
        loader: ClassLoader,
        marker: String,
        className: String,
        extra: org.luckypray.dexkit.query.matchers.MethodMatcher.() -> Unit = {},
    ): Method? = runCatching {
        bridge.findMethod {
            matcher {
                usingEqStrings(marker, className)
                extra()
            }
        }.firstOrNull()?.let { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }
    }.getOrNull()

    private fun findInClass(
        bridge: DexKitBridge,
        loader: ClassLoader,
        className: String,
        marker: String,
        extra: org.luckypray.dexkit.query.matchers.MethodMatcher.() -> Unit = {},
    ): Method? = runCatching {
        bridge.findMethod {
            matcher {
                usingEqStrings(marker, "com.tencent.mm.plugin.sns.model.UploadPackHelper")
                extra()
            }
        }.firstOrNull { it.className.replace('/', '.') == className }
            ?.let { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }
    }.getOrNull()

    private fun locateCreateMethods(bridge: DexKitBridge, loader: ClassLoader): List<Method> =
        runCatching {
            bridge.findMethod {
                searchPackages("com.tencent.mm.plugin.sns.")
                matcher {
                    usingEqStrings("MicroMsg.TimelineOnCreateContextMenuListener", "onMMCreateContextMenu error")
                    name = "onCreateContextMenu"
                    paramTypes("android.view.ContextMenu", "android.view.View", "android.view.ContextMenu\$ContextMenuInfo")
                }
            }.mapNotNull { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }
                .filter { !Modifier.isAbstract(it.modifiers) }
        }.onFailure { Log2.w("[$TAG] 定位菜单创建失败：${it.message}") }.getOrDefault(emptyList())

    private fun locateClickMethods(bridge: DexKitBridge, loader: ClassLoader): List<Method> {
        val out = LinkedHashSet<Method>()
        val anchors = listOf(
            "delete comment fail!!! snsInfo is null",
            "com.tencent.mm.plugin.sns.ui.improve.item.click.BaseImproveClick\$register\$4",
            "com.tencent.mm.plugin.sns.ui.improve.item.click.BaseImproveClick\$register\$3",
            "com.tencent.mm.plugin.sns.ui.improve.item.click.ImproveMultiPhotoClick\$register\$1\$1\$1",
        )
        for (anchor in anchors) {
            runCatching {
                bridge.findMethod {
                    searchPackages("com.tencent.mm.plugin.sns.")
                    matcher {
                        usingStrings("onMMMenuItemSelected", anchor)
                        name = "onMMMenuItemSelected"
                        paramTypes("android.view.MenuItem", "int")
                    }
                }.mapNotNull { Descriptor(Descriptor.of(it.className, it.methodName, it.methodSign)).method(loader) }
                    .filter { !Modifier.isAbstract(it.modifiers) }
                    .forEach { out += it }
            }
        }
        return out.toList()
    }

    private fun hookMenuCreate(method: Method) {
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(method, object : HookCallback() {
                override fun afterHookedMethod(param: HookParam) {
                    runCatching { handleCreate(param) }.onFailure {
                        Log2.w("[$TAG] create menu failed: ${it.message}", it)
                    }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook create ${method.declaringClass.name}.${method.name} 失败：${it.message}") }
    }

    private fun hookMenuClick(method: Method) {
        runCatching {
            method.isAccessible = true
            Hooks.hookMethod(method, object : HookCallback() {
                override fun beforeHookedMethod(param: HookParam) {
                    runCatching { handleClick(param) }.onFailure {
                        Log2.w("[$TAG] click menu failed: ${it.message}", it)
                    }
                }
            })
        }.onFailure { Log2.w("[$TAG] hook click ${method.declaringClass.name}.${method.name} 失败：${it.message}") }
    }

    private fun handleCreate(param: HookParam) {
        if (!Prefs.momentsForward()) return
        val menu = param.args.getOrNull(0) as? ContextMenu ?: return
        val anchor = param.args.getOrNull(1) as? View
        val snapshot = resolveSnapshot(param.thisObject, anchor) ?: return
        if (menu.findItem(ITEM_FORWARD) != null) return
        val ctx = anchor?.context ?: Core.app ?: return
        val iconId = ctx.resources.getIdentifier("icons_filled_share", "drawable", "com.tencent.mm")
        val forward = menu.add(0, ITEM_FORWARD, 0, "转发")
        val quick = menu.add(0, ITEM_QUICK, 0, "一键转发")
        if (iconId != 0) {
            runCatching { forward.setIcon(iconId) }
            runCatching { quick.setIcon(iconId) }
        }
        bindings[forward] = snapshot
        bindings[quick] = snapshot
        pending[ITEM_FORWARD] = snapshot
        pending[ITEM_QUICK] = snapshot
    }

    private fun handleClick(param: HookParam) {
        if (!Prefs.momentsForward()) return
        val item = param.args.getOrNull(0) as? MenuItem ?: return
        val id = item.itemId
        if (id != ITEM_FORWARD && id != ITEM_QUICK) return
        val snapshot = bindings.remove(item) ?: pending.remove(id) ?: resolveSnapshot(param.thisObject, null)
        param.result = if (param.method is Method &&
            (param.method as Method).returnType == Boolean::class.javaPrimitiveType
        ) true else null
        val app = Core.app ?: return
        if (snapshot == null) {
            Toast.makeText(app, "无法读取该朋友圈内容", Toast.LENGTH_SHORT).show()
            return
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (id == ITEM_FORWARD) MomentsForwardMedia.repost(snapshot, symbols)
            else MomentsForwardMedia.quickRepost(snapshot, symbols)
        }
    }

     
    private fun resolveSnapshot(listener: Any?, anchor: View?): SnsSnapshot? {
        val snsClass = symbols.snsInfoClass
        val tlClass = symbols.timelineClass
        if (snsClass == null && tlClass == null) return null
        var snsInfo: Any? = null
        var timeline: Any? = null
        var activity: Activity? = null
        var localId: String? = null
        var tableId: String? = null
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())

        fun inspect(obj: Any?, depth: Int) {
            if (obj == null || depth > 4 || !visited.add(obj)) return
            if (obj is Activity && activity == null) activity = obj
            if (snsClass != null && snsClass.isInstance(obj) && snsInfo == null) snsInfo = obj
            if (tlClass != null && tlClass.isInstance(obj) && timeline == null) timeline = obj
            if (obj is View) {
                runCatching { obj.tag }.getOrNull()?.let { inspect(it, depth + 1) }
                if (obj.parent is View) inspect(obj.parent, depth + 1)
                if (obj.context is Activity && activity == null) activity = obj.context as Activity
                return
            }
            if (obj is String) {
                if (tableId == null && (obj.startsWith("sns_table_") || obj.startsWith("ad_table_"))) {
                    tableId = obj
                }
                if (localId == null && obj.isNotBlank() && !obj.startsWith("MicroMsg.") &&
                    !obj.contains(" ") && obj.length <= 40
                ) localId = obj
                return
            }
            if (obj.javaClass.name.startsWith("java.") || obj.javaClass.name.startsWith("android.")) return
            var c: Class<*>? = obj.javaClass
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    runCatching {
                        f.isAccessible = true
                        f.get(obj)
                    }.getOrNull()?.let { inspect(it, depth + 1) }
                }
                c = c.superclass
            }
        }

        inspect(listener, 0)
        inspect(anchor, 0)
        if (snsInfo == null && timeline == null && localId == null) return null
        if (snsInfo == null) snsInfo = lookupSnsInfo(tableId ?: localId, timeline)
        if (timeline == null && snsInfo != null) {
            timeline = runCatching {
                snsInfo.javaClass.getMethod("getTimeLine").invoke(snsInfo)
            }.getOrNull()
        }
        return SnsSnapshot(activity, snsInfo, timeline, localId, listener)
    }

    private fun lookupSnsInfo(localId: String?, timeline: Any?): Any? {
        val storageGetter = symbols.getSnsInfoStorage ?: return null
        val byLocalId = symbols.getByLocalId ?: return null
        val storage = runCatching { storageGetter.invoke(null) }.getOrNull() ?: return null
        if (localId != null) {
            runCatching { byLocalId.invoke(storage, localId) }.getOrNull()?.let { return it }
        }
        val tlId = timeline?.let { runCatching { it.javaClass.getField("Id").get(it)?.toString() }.getOrNull() }
        if (tlId != null) {
            val numeric = runCatching { java.math.BigInteger(tlId).toLong() }.getOrNull()
            if (numeric != null) {
                for (m in storage.javaClass.methods) {
                    if (m.parameterTypes.size == 1 && m.parameterTypes[0] == Long::class.javaPrimitiveType &&
                        symbols.snsInfoClass?.isAssignableFrom(m.returnType) == true
                    ) {
                        runCatching { m.invoke(storage, numeric) }.getOrNull()?.let { return it }
                    }
                }
            }
        }
        return null
    }
}
