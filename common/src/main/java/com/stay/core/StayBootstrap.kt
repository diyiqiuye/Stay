package com.stay.core

import android.app.Application
import com.stay.aggregation.ConversationAggregation
import com.stay.dex.Resolver
import com.stay.dex.Symbols
import com.stay.hook.AutoViewOriginalHook
import com.stay.hook.AutoRawImageHook
import com.stay.hook.BizMessageListHook
import com.stay.hook.CenterProfileCardHook
import com.stay.hook.ChatNotice
import com.stay.hook.ContactDetailsHook
import com.stay.hook.CustomAvatars
import com.stay.hook.Db
import com.stay.hook.DisableHostHotUpdatesHook
import com.stay.hook.DisablePatHook
import com.stay.hook.DisableShareScreenshotToast
import com.stay.hook.EditMessageHook
import com.stay.hook.FakeLikes
import com.stay.hook.FakeScanCameraHook
import com.stay.hook.GameEmojiHook
import com.stay.hook.FakeLocationHook
import com.stay.hook.ForceNotifyUnlimitedHook
import com.stay.hook.ForwardMessagesHook
import com.stay.hook.NetworkAdHooks
import com.stay.hook.AutoSpeechToTextHook
import com.stay.hook.HideContactsHook
import com.stay.hook.MessageBlockHook
import com.stay.hook.RedirectDownloadPathHook
import com.stay.hook.SendMediaGroupHook
import com.stay.hook.RoundAvatarHook
import com.stay.hook.TypingStatusHook
import com.stay.hook.HideMeTabItemsHook
import com.stay.hook.HomeMenuHook
import com.stay.hook.MessageTimeHook
import com.stay.hook.MomentsCommentsHook
import com.stay.hook.MomentsDetailsHook
import com.stay.hook.MomentsEnhancements
import com.stay.hook.MomentsForwardHook
import com.stay.hook.MomentsForwardIconHook
import com.stay.hook.MomentsHook
import com.stay.hook.NeatTextPerfHook
import com.stay.hook.NotificationReplyHook
import com.stay.hook.ShanhaiHook
import com.stay.hook.SkipRewardedAdsHook
import com.stay.hook.SwipeMessageOps
import com.stay.hook.VoiceForwardHook
import com.stay.hook.WallpaperHook
import com.stay.liquidglass.LiquidGlassModule
import java.util.concurrent.atomic.AtomicBoolean

object StayBootstrap {

    private val started = AtomicBoolean(false)

    fun bootstrap(app: Application, loader: ClassLoader, modulePath: String?) {
        if (!started.compareAndSet(false, true)) return
        Core.attachApplication(app)
        if (!modulePath.isNullOrBlank()) {
            Core.modulePath = modulePath
        }
        if (Core.modulePath == null) {
            Core.modulePath = runCatching {
                app.packageManager.getApplicationInfo(Core.MODULE_PACKAGE, 0).sourceDir
            }.getOrNull()
        }
        Core.attachClassLoader(loader)
        if (Core.isPushProcess()) {
            Thread({ runPush(loader) }, "StayBootstrapPush").apply {
                isDaemon = true
                start()
            }
            return
        }
        if (Core.isAppbrandProcess()) {
            Thread({ runAppbrand(loader) }, "StayBootstrapAppBrand").apply {
                isDaemon = true
                start()
            }
            return
        }
        CustomAvatars.installContactBridge()
        Thread({ run(loader) }, "StayBootstrap").apply {
            isDaemon = true
            start()
        }
    }

    private fun runPush(loader: ClassLoader) {
        try {
            Hooks.initBackend()
            Hooks.initRemotePreferences()
            Log2.verbose = Prefs.verbose()
            NotificationReplyHook.install(loader)
        } catch (t: Throwable) {
            Log2.e("push bootstrap 异常", t)
        }
    }

    private fun runAppbrand(loader: ClassLoader) {
        try {
            Hooks.initBackend()
            Hooks.initRemotePreferences()
            SkipRewardedAdsHook.install(loader)
        } catch (t: Throwable) {
            Log2.e("appbrand bootstrap 异常", t)
        }
    }

    private fun run(loader: ClassLoader) {
        try {
            Hooks.initBackend()
            Hooks.initRemotePreferences()
            WallpaperHook.install(loader)
            Log2.verbose = Prefs.verbose()
            NotificationReplyHook.install(loader)
            LiquidGlassModule.install(loader)
            RecallStore.init()
            CenterProfileCardHook.install(loader)
            HideMeTabItemsHook.install(loader)
            AutoRawImageHook.install(loader)
            ForceNotifyUnlimitedHook.install(loader)
            Resolver.resolve(loader)
            RoundAvatarHook.install()
            Db.install()
            MessageBlockHook.install()
            HideContactsHook.install(loader)
            TypingStatusHook.install()
            AutoSpeechToTextHook.install()
            AutoViewOriginalHook.install(loader)
            RedirectDownloadPathHook.install()
            SendMediaGroupHook.install(loader)
            ConversationAggregation.install(loader)
            FakeLocationHook.install(loader)
            DisablePatHook.install()
    DisableShareScreenshotToast.install()
            NetworkAdHooks.install(loader)
            DisableHostHotUpdatesHook.install(loader)
            HomeMenuHook.install()
            ShanhaiHook.install()
            MomentsHook.install(loader)
            MomentsEnhancements.install(loader)
            MomentsDetailsHook.install(loader)
            MomentsCommentsHook.install(loader)
            MomentsForwardHook.install(loader)
            MomentsForwardIconHook.install(loader)
            BizMessageListHook.install(loader)
            ChatNotice.install()
            MessageTimeHook.install()
            SwipeMessageOps.install()
            EditMessageHook.install(loader)
            ContactDetailsHook.install(loader)
            ForwardMessagesHook.install(loader)
            NeatTextPerfHook.install(loader)
            com.stay.group.ConversationGrouping.install(loader)
            FakeLikes.install(loader)
            VoiceForwardHook.install(loader)
            CustomAvatars.install(loader)
            GameEmojiHook.install(loader)
            SkipRewardedAdsHook.install(loader)
            FakeScanCameraHook.install(loader)
            Core.markBootstrapped()
        } catch (t: Throwable) {
            Log2.e("bootstrap 异常", t)
        }
    }
}
