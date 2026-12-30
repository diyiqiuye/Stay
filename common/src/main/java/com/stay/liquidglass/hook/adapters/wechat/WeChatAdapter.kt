package com.stay.liquidglass.hook.adapters.wechat

import android.view.View
import android.view.ViewGroup
import com.stay.liquidglass.compat.XC_MethodHook
import com.stay.liquidglass.compat.XposedBridge
import com.stay.liquidglass.compat.XposedHelpers
import com.stay.liquidglass.compat.callbacks.XC_LoadPackage
import com.stay.liquidglass.hook.HookCoordinator
import com.stay.liquidglass.hook.adapters.TargetAdapter
import com.stay.liquidglass.targets.TargetSpec

internal object WeChatAdapter : TargetAdapter {
    override val key = "wechat"
    override val glasmioTabLabels get() = targetSpec.entryLabels
    override val supportsNativeEnglishLocale = true
    override val allowRenderNodeRefresh = true
    override val skipBackdropStableDelay = true
    override val ownsHostNativeChrome = true
    override val hostLiftDp = 0f
    override val hasPerFrameScene = true
    override val navigationImmersionOverride = true
    override fun configureNavigationInsets(decor: View, enabled: Boolean) =
        WeChatChatInsets.configure(decor, enabled)
    override val contentAncestorMaxDepth = 2
    override val sourceParentVisibilityOnly = true
    override val sourceSwapGraceMs = 1_200L
    override val nativeNavigationDrawsInSourceSpace = true
    override val glasmioHostArtwork = true
    override val foregroundNavigationOverSelection = true
    override val foregroundUsesRenderedSelectionOutline = true
    override val foregroundMaskInsetDp = 0f
    override val usesNavigationOpticalMix = true
    override val persistentNavigationOpticalMix = true
    override val suppressPlatformElevation = true
    override val themeProbeIntervalMs = 80L
    override val usesContentDarkMode = true
    override val preserveNativeParentBackground = true
    override val preserveNativeSourceMetrics = true
    override val logNavigationHierarchy = true
    override val clearSourceSelectionSurfaces = true
    override fun hostBottomMarginPx(view: View, defaultGap: Int): Int {
        if (view.height <= 0) return defaultGap
        val root = view.rootView ?: return defaultGap
        if (root.height <= 0) return defaultGap
        val parentLocation = IntArray(2).also(view::getLocationInWindow)
        val rootLocation = IntArray(2).also(root::getLocationInWindow)
        val parentBottom = parentLocation[1] + view.height
        val rootBottom = rootLocation[1] + root.height
        return defaultGap - (rootBottom - parentBottom).coerceAtLeast(0)
    }
    private const val bottomTabClass = WeChatLauncherPages.TAB
    override val ownsNavigationFinding = true
    override fun findNavigation(root: View, spec: TargetSpec): com.stay.liquidglass.hook.NavigationCandidate? {
        WeChatUiStartup.onNavigationScan(root)
        val queue = ArrayDeque<View>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 4000) {
            val view = queue.removeFirst()
            if (view is ViewGroup) {
                if (view.javaClass.name == bottomTabClass && view.isShown && view.width > 0 && view.height > 0)
                    return com.stay.liquidglass.hook.NavigationCandidate(view, 4, 200)
                for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
            }
        }
        return null
    }
    override fun acceptsNavigationSource(navigation: ViewGroup): Boolean =
        navigation.javaClass.name == bottomTabClass

    override fun resolveNestedNavigation(navigation: ViewGroup): Pair<ViewGroup, Int>? {
        var owner = navigation.parent as? View
        repeat(10) {
            val candidate = owner as? ViewGroup ?: return@repeat
            if (candidate.javaClass.name == bottomTabClass) return candidate to 4
            owner = candidate.parent as? View
        }
        return null
    }
    override fun createNavigationState(context: android.content.Context): com.stay.liquidglass.hook.adapters.AppNavigationState =
        WeChatNavigationState()
    override val hasTransientPageVisibility = true
    override fun navigationSurfaceColor(activity: android.app.Activity?, source: View?, dark: Boolean): Int =
        WeChatSurfaceColor.resolve(activity, source, dark)

    override fun onConfigurationReady(context: android.content.Context, param: XC_LoadPackage.LoadPackageParam) {
        WeChatUiStartup.foreground = java.lang.ref.WeakReference(context as? android.app.Activity)
    }

    override fun installHooks(lpparam: XC_LoadPackage.LoadPackageParam, spec: TargetSpec) {
        WeChatUiStartup.start(lpparam.classLoader) { loader -> installPages(loader, spec) }
    }

    private fun installPages(loader: ClassLoader, spec: TargetSpec) {
        var failed = 0
        var changed = 0
        listOf<Pair<String, () -> Unit>>(
            "chat insets" to { WeChatChatInsets.install(loader) },
            "chat composer glass" to { WeChatChatComposerGlass.install(loader) },
            "chat attachment card" to { WeChatChatAttachmentCard.install(loader) },
            "chat header touch feedback" to { WeChatChatConversationHeader.installTouchObserver() },
            "top title touch feedback" to { WeChatTopActions.installTouchObserver() },
            "chat message menu glass" to { WeChatMessageMenuGlass.install() },
            "folder header glass insets" to { WeChatFolderHeaderGlass.install(loader) },
            "chat text bubble corners" to { WeChatMessageBubbleCorners.install(loader) },
            "chat voice bubble corners" to { WeChatMessageBubbleCorners.installVoice(loader) },
            "chat file bubble corners" to { WeChatMessageBubbleCorners.installFile(loader, preview = false) },
            "chat file preview bubble corners" to { WeChatMessageBubbleCorners.installFile(loader, preview = true) },
            "chat record bubble corners" to { WeChatMessageBubbleCorners.installRecord(loader) },
            "chat mini program bubble corners" to { WeChatMessageBubbleCorners.installMiniProgram() },
            "chat payment bubble corners" to { WeChatMessageBubbleCorners.installPayments(loader) },
            "chat tailed bubble corners" to { WeChatMessageBubbleCorners.installTailed(loader) },
            "status gradient" to { WeChatStatusGradientSurface.install(loader) },
            "chat toolbar gradient" to { WeChatChatToolbarGradient.install(loader) },
            "taskbar title" to { WeChatTaskbarTitleGuard.install(loader) },
            "moments top gradient" to { WeChatMomentsTopGradient.install(loader) },
            "header divider" to { WeChatHeaderDivider.install(loader) },
            "status masks" to { WeChatStatusMaskBinding.install(loader) },
            "main page top content" to { WeChatMainPageTopContent.install(loader) },
            "preference cards" to { WeChatPreferenceCards.install(loader) },
            "friend profile" to { WeChatFriendProfile.install(loader) },
            "group details" to { WeChatFriendProfile.installGroup(loader) },
            "contacts cards" to { WeChatContactsCards.install(loader) },
            "launcher pager transition" to { WeChatLauncherPages.installPagerTransition(loader) },
            "fold banner" to { WeChatFoldPresentation.install(loader) },
            "native frost" to { installWeChatNativeFrostSuppression(loader, spec) },
        ).forEach { (name, install) ->
            runCatching { if (WeChatUiHooks.bind(name, loader, install)) changed++ }.onFailure {
                failed++
                android.util.Log.e("LiquidTabWeChatTop", "WeChat $name contract installation failed", it)
                XposedBridge.log("[OfflineGlass][WeChat] optional $name hook failed: $it")
            }
        }
        XposedBridge.log("[LiquidTab][WeChat] UI registration changed=$changed exceptions=$failed")
    }

    private val frostProperties = listOf(
        Triple("getFrostedEnabled", "setFrostedEnabled", false),
        Triple("getFrostedColor", "setFrostedColor", 0),
        Triple("getBottomBlurAreaHeight", "setBottomBlurAreaHeight", 0),
        Triple("getTopBlurAreaHeight", "setTopBlurAreaHeight", 0),
    )

    private fun installWeChatNativeFrostSuppression(
        loader: ClassLoader,
        spec: TargetSpec,
    ) {
        val frostedClass = runCatching {
            WeChatUiHooks.findClass("com.tencent.mm.ui.FrostedContentView", loader)
        }.getOrNull() ?: return
        val clearBottomArea: (Any?) -> Unit = clear@ { rawView ->
            val view = rawView ?: return@clear
            if (!isWeChatLauncherPageFrost(view)) return@clear
            var changed = false
            for ((getter, setter, value) in frostProperties) {
                runCatching {
                    if (XposedHelpers.callMethod(view, getter) != value) {
                        XposedHelpers.callMethod(view, setter, value)
                        changed = true
                    }
                }
            }
            if (changed) (view as View).invalidate()
        }
        for ((_, setter, value) in frostProperties) {
            WeChatUiHooks.hookAllMethods(frostedClass, setter, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (isWeChatLauncherPageFrost(param.thisObject) && param.args.isNotEmpty()) {
                        param.args[0] = value
                    }
                }
            })
        }
        WeChatUiHooks.hookAllMethods(frostedClass, "dispatchDraw", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                clearBottomArea(param.thisObject)
            }
        })
        XposedBridge.log("[OfflineGlass][WeChatFrostHook] installed")
        android.util.Log.i("LiquidTabInject", "WECHAT-FROST-HOOKS-INSTALLED class=${frostedClass.name}")

        val tabViewClass = runCatching {
            WeChatUiHooks.findClass(
                bottomTabClass,
                loader,
            )
        }.getOrNull()
        if (tabViewClass != null) {
            WeChatUiHooks.hookAllMethods(tabViewClass, "onLayout", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? ViewGroup ?: return
                    HookCoordinator.onNavigationView(view, spec)

                }
            })
            XposedBridge.log("[OfflineGlass][WeChatTabView] onLayout hook installed")
        }
    }

    private fun isWeChatLauncherPageFrost(instance: Any?): Boolean =
        WeChatLauncherPages.owns(instance)
}
