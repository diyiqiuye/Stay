package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import com.stay.StayApp
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stay.R
import com.stay.core.Core
import com.stay.core.Prefs
import com.stay.core.UpdateCenter
import com.stay.core.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.HorizontalSplit
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Location
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Reset
import top.yukonga.miuix.kmp.icon.extended.Stopwatch
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private enum class MiuixSubPage {
    MAIN,
    CHAT,
    UPDATE_SETTINGS,
    ABOUT_STAY,
    UPDATE_HISTORY,
}

class MainActivity : ComponentActivity() {

    private val status = mutableStateOf(ModuleStatus())
    private val openFakeLocationRequest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureFeatureDefaults()
        status.value = readStatus()
        openFakeLocationRequest.value =
            intent?.getBooleanExtra(Core.EXTRA_OPEN_FAKE_LOCATION, false) == true
        UpdateCenter.init(applicationContext)
        UpdateCenter.checkAuto(applicationContext)
        setContent {
            var uiStyle by remember { mutableStateOf(UiStyleStore.read(this@MainActivity)) }
            when (uiStyle) {
                UiStyle.MIUIX -> MiuixAppTheme {
                    ModuleHome(
                        moduleStatus = status.value,
                        uiStyle = uiStyle,
                        openFakeLocation = openFakeLocationRequest.value,
                        onOpenFakeLocationHandled = { openFakeLocationRequest.value = false },
                        onStyleSelected = { style ->
                            UiStyleStore.write(this@MainActivity, style)
                            uiStyle = style
                        },
                    )
                }
                UiStyle.COUI -> CouiAppTheme {
                    CouiModuleHome(
                        moduleStatus = status.value,
                        uiStyle = uiStyle,
                        openFakeLocation = openFakeLocationRequest.value,
                        onOpenFakeLocationHandled = { openFakeLocationRequest.value = false },
                        onRestartWeChat = { restartWeChat() },
                        onStyleSelected = { style ->
                            UiStyleStore.write(this@MainActivity, style)
                            uiStyle = style
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(Core.EXTRA_OPEN_FAKE_LOCATION, false)) {
            openFakeLocationRequest.value = true
        }
    }

    override fun onResume() {
        super.onResume()
        status.value = readStatus()
        StayApp.setActivationListener {
            runOnUiThread { status.value = readStatus() }
        }
    }

    override fun onPause() {
        StayApp.setActivationListener(null)
        super.onPause()
    }

    private fun readStatus(): ModuleStatus = uiReadModuleStatus(this)

    private fun restartWeChat() = uiRestartWeChat(this)

    @Composable
    private fun MiuixAppTheme(content: @Composable () -> Unit) {
        val controller = remember { ThemeController(ColorSchemeMode.System) }
        MiuixTheme(controller = controller, content = content)
    }

    @Composable
    private fun ModuleHome(
        moduleStatus: ModuleStatus,
        uiStyle: UiStyle,
        openFakeLocation: Boolean,
        onOpenFakeLocationHandled: () -> Unit,
        onStyleSelected: (UiStyle) -> Unit,
    ) {
        val navigationItems = listOf(
            NavigationItem(stringResource(R.string.tab_home), MiuixIcons.HorizontalSplit),
            NavigationItem(stringResource(R.string.tab_features), MiuixIcons.GridView),
            NavigationItem(stringResource(R.string.tab_about), MiuixIcons.Info),
        )
        val pagerState = rememberPagerState(pageCount = { navigationItems.size })
        val scope = rememberCoroutineScope()
        val topAppBarScrollBehavior = MiuixScrollBehavior()

        var restartTick by remember { mutableIntStateOf(0) }
        val restartRotation by animateFloatAsState(
            targetValue = restartTick * 360f,
            animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            label = "restart-rotation",
        )

        fun switchTo(index: Int) {
            if (pagerState.currentPage == index) return
            scope.launch {
                pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                )
            }
        }

        var subPage by remember { mutableStateOf(MiuixSubPage.MAIN) }

        LaunchedEffect(openFakeLocation) {
            if (openFakeLocation && pagerState.currentPage != 1) {
                pagerState.animateScrollToPage(
                    page = 1,
                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                )
            }
        }

        BackHandler(enabled = subPage != MiuixSubPage.MAIN) {
            subPage = when (subPage) {
                MiuixSubPage.ABOUT_STAY -> MiuixSubPage.UPDATE_SETTINGS
                MiuixSubPage.UPDATE_HISTORY -> MiuixSubPage.ABOUT_STAY
                else -> MiuixSubPage.MAIN
            }
        }
        BackHandler(enabled = subPage == MiuixSubPage.MAIN && pagerState.currentPage != 0) {
            switchTo(0)
        }

        AnimatedContent(
            targetState = subPage,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val direction = if (forward) 1 else -1
                (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it * direction / 3 } +
                    fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it * direction / 3 } +
                        fadeOut(tween(180)))
            },
            label = "miuix-page",
        ) { page ->
            when (page) {
                MiuixSubPage.CHAT -> MiuixChatPage(
                    onBack = { subPage = MiuixSubPage.MAIN },
                )
                MiuixSubPage.UPDATE_SETTINGS -> MiuixUpdateSettingsPage(
                    onBack = { subPage = MiuixSubPage.MAIN },
                    onOpenAboutStay = { subPage = MiuixSubPage.ABOUT_STAY },
                )
                MiuixSubPage.ABOUT_STAY -> MiuixAboutStayPage(
                    onBack = { subPage = MiuixSubPage.UPDATE_SETTINGS },
                    onOpenHistory = { subPage = MiuixSubPage.UPDATE_HISTORY },
                )
                MiuixSubPage.UPDATE_HISTORY -> MiuixUpdateHistoryPage(
                    onBack = { subPage = MiuixSubPage.ABOUT_STAY },
                )
                MiuixSubPage.MAIN -> Scaffold(
                    topBar = {
                        TopAppBar(
                            title = navigationItems[pagerState.currentPage].label,
                            scrollBehavior = topAppBarScrollBehavior,
                            actions = {
                                IconButton(
                                    onClick = {
                                        restartTick++
                                        restartWeChat()
                                    },
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Reset,
                                        contentDescription = stringResource(R.string.action_restart_wechat),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                        modifier = Modifier.graphicsLayer { rotationZ = restartRotation },
                                    )
                                }
                            },
                        )
                    },
                    bottomBar = {
                        FloatingNavigationBar(
                            mode = FloatingNavigationBarDisplayMode.IconAndText,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                navigationItems.forEachIndexed { index, item ->
                                    FloatingNavigationBarItem(
                                        selected = pagerState.currentPage == index,
                                        onClick = { switchTo(index) },
                                        icon = item.icon,
                                        label = item.label,
                                    )
                                }
                            }
                        }
                    },
                ) { padding ->
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.Top,
                    ) { index ->
                        when (index) {
                            0 -> HomePage(
                                status = moduleStatus,
                                padding = padding,
                                scrollBehavior = topAppBarScrollBehavior,
                                onOpenUpdateSettings = { subPage = MiuixSubPage.UPDATE_SETTINGS },
                            )
                            1 -> FeaturesPage(
                                padding = padding,
                                scrollBehavior = topAppBarScrollBehavior,
                                openFakeLocation = openFakeLocation,
                                onOpenFakeLocationHandled = onOpenFakeLocationHandled,
                                onOpenChat = { subPage = MiuixSubPage.CHAT },
                            )
                            else -> AboutPage(
                                padding = padding,
                                scrollBehavior = topAppBarScrollBehavior,
                                uiStyle = uiStyle,
                                onStyleSelected = onStyleSelected,
                                onOpenUpdateSettings = { subPage = MiuixSubPage.UPDATE_SETTINGS },
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun HomePage(
        status: ModuleStatus,
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        onOpenUpdateSettings: () -> Unit,
    ) {
        PageList(padding, scrollBehavior) {
            item {
                AnimatedVisibility(
                    visible = UpdateCenter.hasUpdate,
                    enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.9f, animationSpec = tween(220)),
                    exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.9f, animationSpec = tween(160)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MiuixTheme.colorScheme.primary)
                                .clickable(onClick = onOpenUpdateSettings)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.update_new_version_pill),
                                style = MiuixTheme.textStyles.body2,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    BasicComponent(
                        title = stringResource(
                            if (status.active) R.string.status_active else R.string.status_inactive
                        ),
                        summary = stringResource(
                            if (status.active) R.string.status_active_summary
                            else R.string.status_inactive_summary
                        ),
                        startAction = {
                            Icon(
                                imageVector = if (status.active) MiuixIcons.Ok else MiuixIcons.Close,
                                contentDescription = null,
                                tint = if (status.active) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.error
                                },
                            )
                        },
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
            item {
                Image(
                    painter = painterResource(R.drawable.home_anime),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .aspectRatio(16f / 9f),
                )
            }
            item { Spacer(Modifier.height(12.dp)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    BasicComponent(
                        title = stringResource(R.string.label_wechat_version),
                        summary = status.wechatVersion,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Messages,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.label_activation_time),
                        summary = status.activatedAt ?: stringResource(R.string.value_unknown),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Stopwatch,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.label_module_version),
                        summary = status.moduleVersion,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Info,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun FeaturesPage(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        openFakeLocation: Boolean,
        onOpenFakeLocationHandled: () -> Unit,
        onOpenChat: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        val primary = remember { primaryFeatures() }
        val chat = remember { chatFeatures() }
        val groups = remember { featureGroups() }

        val allFeatures = remember(primary, groups, chat) {
            primary + chat + groups.flatMap { it.features }
        }
        val states = remember(allFeatures, prefs) {
            mutableStateMapOf<String, Boolean>().apply {
                allFeatures.forEach { spec ->
                    put(spec.key, prefs.getBoolean(spec.key, spec.default))
                }
            }
        }

        fun setFeature(spec: FeatureSpec, checked: Boolean) {
            states[spec.key] = checked
            prefs.edit().putBoolean(spec.key, checked).apply()
        }

        var showGroupDialog by remember { mutableStateOf(false) }
        var activeGroup by remember { mutableStateOf<FeatureGroup?>(null) }
        var showAvatarDialog by remember { mutableStateOf(false) }
        var returnToGroupAfterAvatar by remember { mutableStateOf(false) }
        var returnToGroupAfterFakeLocation by remember { mutableStateOf(false) }
        var showBeautifyDialog by remember { mutableStateOf(false) }
        var showCenterProfileDialog by remember { mutableStateOf(false) }
        var showHideMeDialog by remember { mutableStateOf(false) }
        var showLiquidGlassDialog by remember { mutableStateOf(false) }
        var showFakeLocationDialog by remember { mutableStateOf(false) }
        var showRoundAvatarDialog by remember { mutableStateOf(false) }
        var showHomeQuickPanelDialog by remember { mutableStateOf(false) }
        var showGroupingDialog by remember { mutableStateOf(false) }
        var showConversationFoldersDialog by remember { mutableStateOf(false) }

        LaunchedEffect(openFakeLocation) {
            if (openFakeLocation) {
                showFakeLocationDialog = true
                onOpenFakeLocationHandled()
            }
        }

        PageList(padding, scrollBehavior) {
            item { SmallTitle(text = stringResource(R.string.section_primary)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    primary.forEachIndexed { index, spec ->
                        FeatureSwitch(
                            titleRes = spec.titleRes,
                            icon = spec.icon,
                            checked = states[spec.key] ?: spec.default,
                        ) { setFeature(spec, it) }
                        if (index != primary.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            item { SmallTitle(text = stringResource(R.string.section_more_settings)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.section_chat),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Messages,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = onOpenChat,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    groups.forEach { group ->
                        SuperArrow(
                            title = stringResource(group.titleRes),
                            startAction = {
                                Icon(
                                    imageVector = group.icon,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = {
                                if (group.titleRes == R.string.section_beautify) {
                                    showBeautifyDialog = true
                                } else {
                                    activeGroup = group
                                    showGroupDialog = true
                                }
                            },
                        )
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                    }
                }
            }
        }

        val group = activeGroup
        SuperDialog(
            show = showGroupDialog,
            title = group?.let { stringResource(it.titleRes) } ?: "",
            onDismissRequest = { showGroupDialog = false },
            onDismissFinished = {
                if (!showGroupDialog && !showAvatarDialog && !showFakeLocationDialog) activeGroup = null
            },
        ) {
            if (group != null) {
                Column {
                    if (group.titleRes == R.string.section_grouping) {
                        group.features.forEachIndexed { index, spec ->
                            val checked = states[spec.key] ?: spec.default
                            val summaryRes = if (spec.key == Prefs.CONVERSATION_AGGREGATION_ENABLED) {
                                R.string.conversation_aggregation_summary
                            } else {
                                R.string.feature_grouping_summary
                            }
                            BasicComponent(
                                title = stringResource(spec.titleRes),
                                summary = stringResource(summaryRes),
                                startAction = {
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                },
                                endActions = {
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                    )
                                },
                                onClick = {
                                    showGroupDialog = false
                                    if (spec.key == Prefs.CONVERSATION_AGGREGATION_ENABLED) {
                                        showConversationFoldersDialog = true
                                    } else {
                                        showGroupingDialog = true
                                    }
                                },
                            )
                            if (index != group.features.lastIndex) {
                                HorizontalDivider(Modifier.padding(start = 16.dp))
                            }
                        }
                    } else {
                        group.features.forEachIndexed { index, spec ->
                            FeatureSwitch(
                                titleRes = spec.titleRes,
                                icon = spec.icon,
                                checked = states[spec.key] ?: spec.default,
                            ) { setFeature(spec, it) }
                            if (index != group.features.lastIndex) {
                                HorizontalDivider(Modifier.padding(start = 16.dp))
                            }
                        }
                    }
                    if (group.titleRes == R.string.section_other) {
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        SuperArrow(
                            title = stringResource(R.string.feature_fake_location),
                            summary = stringResource(R.string.message_time_row_summary),
                            startAction = {
                                Icon(
                                    imageVector = MiuixIcons.Location,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = {
                                returnToGroupAfterFakeLocation = true
                                showGroupDialog = false
                                showFakeLocationDialog = true
                            },
                        )
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        SuperArrow(
                            title = stringResource(R.string.avatar_title),
                            startAction = {
                                Icon(
                                    imageVector = MiuixIcons.Contacts,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            },
                            onClick = {
                                returnToGroupAfterAvatar = true
                                showGroupDialog = false
                                showAvatarDialog = true
                            },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.dialog_done),
                        onClick = { showGroupDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        AvatarManagerDialog(
            show = showAvatarDialog,
            onDismiss = {
                showAvatarDialog = false
                if (returnToGroupAfterAvatar) {
                    returnToGroupAfterAvatar = false
                    showGroupDialog = true
                }
            },
        )

        BeautifyDialog(
            show = showBeautifyDialog,
            onDismiss = { showBeautifyDialog = false },
            onOpenLiquidGlass = {
                showBeautifyDialog = false
                showLiquidGlassDialog = true
            },
            onOpenCenterProfile = {
                showBeautifyDialog = false
                showCenterProfileDialog = true
            },
            onOpenHideMe = {
                showBeautifyDialog = false
                showHideMeDialog = true
            },
            onOpenRoundAvatar = {
                showBeautifyDialog = false
                showRoundAvatarDialog = true
            },
            onOpenHomeQuickPanel = {
                showBeautifyDialog = false
                showHomeQuickPanelDialog = true
            },
        )

        LiquidGlassDialog(
            show = showLiquidGlassDialog,
            onDismiss = {
                showLiquidGlassDialog = false
                showBeautifyDialog = true
            },
        )

        HomeQuickPanelDialog(
            show = showHomeQuickPanelDialog,
            onDismiss = {
                showHomeQuickPanelDialog = false
                showBeautifyDialog = true
            },
        )

        CenterProfileCardDialog(
            show = showCenterProfileDialog,
            onDismiss = {
                showCenterProfileDialog = false
                showBeautifyDialog = true
            },
        )

        HideMeTabDialog(
            show = showHideMeDialog,
            onDismiss = {
                showHideMeDialog = false
                showBeautifyDialog = true
            },
        )

        FakeLocationDialog(
            show = showFakeLocationDialog,
            onDismiss = {
                showFakeLocationDialog = false
                if (returnToGroupAfterFakeLocation) {
                    returnToGroupAfterFakeLocation = false
                    showGroupDialog = true
                }
            },
        )

        RoundAvatarDialog(
            show = showRoundAvatarDialog,
            onDismiss = {
                showRoundAvatarDialog = false
                showBeautifyDialog = true
            },
        )

        MiuixGroupingDetailDialog(
            show = showGroupingDialog,
            onDismiss = { showGroupingDialog = false },
        )

        MiuixConversationFoldersDialog(
            show = showConversationFoldersDialog,
            onDismiss = { showConversationFoldersDialog = false },
        )
    }

    @Composable
    private fun RoundAvatarDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var enabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false))
        }
        var radius by remember(show) {
            mutableStateOf(
                prefs.getFloat(Prefs.ROUND_AVATAR_RADIUS, Prefs.DEFAULT_ROUND_AVATAR_RADIUS)
                    .coerceIn(0.1f, 0.5f),
            )
        }

        SuperDialog(
            show = show,
            title = stringResource(R.string.feature_round_avatar),
            onDismissRequest = onDismiss,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SuperSwitch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        prefs.edit().putBoolean(Prefs.ROUND_AVATAR_ENABLED, it).apply()
                    },
                    title = stringResource(R.string.round_avatar_enabled),
                    summary = stringResource(R.string.round_avatar_enabled_summary),
                )
                GlassSectionTitle(R.string.round_avatar_radius_section)
                MiuixGlassSlider(
                    labelRes = R.string.round_avatar_radius,
                    summaryRes = R.string.round_avatar_radius_summary,
                    value = radius,
                    valueText = formatGlassPercent(radius),
                    range = 0.1f..0.5f,
                    onChange = {
                        radius = it
                        prefs.edit().putFloat(Prefs.ROUND_AVATAR_RADIUS, it).apply()
                    },
                )
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun FakeLocationDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var settings by remember(show) { mutableStateOf(loadFakeLocationSettings(prefs)) }
        var latText by remember(show) {
            mutableStateOf(formatFakeCoordinate(loadFakeLocationSettings(prefs).latitude))
        }
        var lngText by remember(show) {
            mutableStateOf(formatFakeCoordinate(loadFakeLocationSettings(prefs).longitude))
        }
        var radiusText by remember(show) {
            mutableStateOf(loadFakeLocationSettings(prefs).randomRadiusM.toString())
        }
        var intervalText by remember(show) {
            mutableStateOf(loadFakeLocationSettings(prefs).randomIntervalSec.toString())
        }
        var showOsmPicker by remember { mutableStateOf(false) }

        fun updateCoordinates(latitude: Float, longitude: Float) {
            settings = settings.copy(latitude = latitude, longitude = longitude)
            latText = formatFakeCoordinate(latitude)
            lngText = formatFakeCoordinate(longitude)
            saveFakeLocationCoordinates(prefs, latitude, longitude)
            Toast.makeText(context, R.string.fake_location_selected, Toast.LENGTH_SHORT).show()
        }

        DisposableEffect(show) {
            if (!show) return@DisposableEffect onDispose {}
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val result = uiReadFakeLocationResult(intent) ?: return
                    updateCoordinates(result.first, result.second)
                }
            }
            uiRegisterFakeLocationResultReceiver(context, receiver)
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }

        SuperDialog(
            show = show,
            title = stringResource(R.string.feature_fake_location),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SuperSwitch(
                    checked = settings.enabled,
                    onCheckedChange = {
                        settings = settings.copy(enabled = it)
                        saveFakeLocationEnabled(prefs, it)
                    },
                    title = stringResource(R.string.fake_location_enabled),
                    summary = stringResource(R.string.fake_location_enabled_summary),
                )
                GlassSectionTitle(R.string.fake_location_current)
                MiuixDialogField(
                    label = stringResource(R.string.fake_location_latitude),
                    value = latText,
                    onValueChange = { latText = it },
                    useLabelAsPlaceholder = false,
                )
                MiuixDialogField(
                    label = stringResource(R.string.fake_location_longitude),
                    value = lngText,
                    onValueChange = { lngText = it },
                    useLabelAsPlaceholder = false,
                )
                TextButton(
                    text = stringResource(R.string.fake_location_apply),
                    onClick = {
                        val parsed = parseFakeCoordinatePair(latText, lngText)
                        if (parsed == null) {
                            Toast.makeText(
                                context,
                                R.string.fake_location_invalid,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            updateCoordinates(parsed.first, parsed.second)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                GlassSectionTitle(R.string.fake_location_random_title)
                SuperSwitch(
                    checked = settings.randomEnabled,
                    onCheckedChange = {
                        settings = settings.copy(randomEnabled = it)
                        saveFakeLocationRandom(
                            prefs, it,
                            radiusText.trim().toIntOrNull()?.coerceIn(10, 2000) ?: settings.randomRadiusM,
                            intervalText.trim().toIntOrNull()?.coerceIn(5, 600) ?: settings.randomIntervalSec,
                        )
                    },
                    title = stringResource(R.string.fake_location_random_enabled),
                    summary = stringResource(R.string.fake_location_random_enabled_summary),
                )
                MiuixDialogField(
                    label = stringResource(R.string.fake_location_random_radius),
                    value = radiusText,
                    onValueChange = {
                        radiusText = it
                        val v = it.trim().toIntOrNull()
                        if (v != null && v in 10..2000) {
                            settings = settings.copy(randomRadiusM = v)
                            saveFakeLocationRandom(prefs, settings.randomEnabled, v, settings.randomIntervalSec)
                        }
                    },
                    useLabelAsPlaceholder = false,
                )
                MiuixDialogField(
                    label = stringResource(R.string.fake_location_random_interval),
                    value = intervalText,
                    onValueChange = {
                        intervalText = it
                        val v = it.trim().toIntOrNull()
                        if (v != null && v in 5..600) {
                            settings = settings.copy(randomIntervalSec = v)
                            saveFakeLocationRandom(prefs, settings.randomEnabled, settings.randomRadiusM, v)
                        }
                    },
                    useLabelAsPlaceholder = false,
                )
                GlassSectionTitle(R.string.fake_location_pick_title)
                SuperArrow(
                    title = stringResource(R.string.fake_location_pick_wechat),
                    summary = stringResource(R.string.fake_location_wechat_summary),
                    startAction = {
                        Icon(
                            imageVector = MiuixIcons.Location,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    },
                    onClick = { uiLaunchWechatLocationPicker(context) },
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
                SuperArrow(
                    title = stringResource(R.string.fake_location_pick_osm),
                    summary = stringResource(R.string.fake_location_osm_summary),
                    startAction = {
                        Icon(
                            imageVector = MiuixIcons.GridView,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    },
                    onClick = { showOsmPicker = true },
                )
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (show && showOsmPicker) {
            FakeLocationOsmPickerDialog(
                initialLatitude = settings.latitude.toDouble(),
                initialLongitude = settings.longitude.toDouble(),
                onDismiss = { showOsmPicker = false },
                onLocationSelected = { lat, lng ->
                    showOsmPicker = false
                    updateCoordinates(lat.toFloat(), lng.toFloat())
                },
            )
        }
    }

    @Composable
    private fun BeautifyDialog(
        show: Boolean,
        onDismiss: () -> Unit,
        onOpenLiquidGlass: () -> Unit,
        onOpenCenterProfile: () -> Unit,
        onOpenHideMe: () -> Unit,
        onOpenRoundAvatar: () -> Unit,
        onOpenHomeQuickPanel: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var homePanelEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, false))
        }
        var glassEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false))
        }
        var centerEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_CARD_ENABLED, false))
        }
        var hideMeEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_TAB_ENABLED, false))
        }
        var roundAvatarEnabled by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false))
        }

        SuperDialog(
            show = show,
            title = stringResource(R.string.section_beautify),
            onDismissRequest = onDismiss,
        ) {
            Column {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = stringResource(R.string.feature_liquid_glass),
                        summary = stringResource(R.string.message_time_row_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.HorizontalSplit,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        endActions = {
                            Switch(
                                checked = glassEnabled,
                                onCheckedChange = {
                                    glassEnabled = it
                                    prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, it).apply()
                                },
                            )
                        },
                        onClick = onOpenLiquidGlass,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.feature_center_profile_card),
                        summary = stringResource(R.string.message_time_row_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Contacts,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        endActions = {
                            Switch(
                                checked = centerEnabled,
                                onCheckedChange = {
                                    centerEnabled = it
                                    prefs.edit().putBoolean(Prefs.CENTER_PROFILE_CARD_ENABLED, it).apply()
                                },
                            )
                        },
                        onClick = onOpenCenterProfile,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.feature_hide_me_tab),
                        summary = stringResource(R.string.message_time_row_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Blocklist,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        endActions = {
                            Switch(
                                checked = hideMeEnabled,
                                onCheckedChange = {
                                    hideMeEnabled = it
                                    val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_TAB_ENABLED, it)
                                    if (!it) {
                                        editor.putBoolean(Prefs.HIDE_ME_MOMENTS, false)
                                        editor.putBoolean(Prefs.HIDE_ME_FINDER, false)
                                        editor.putBoolean(Prefs.HIDE_ME_CARDS, false)
                                        editor.putBoolean(Prefs.HIDE_ME_EMOJI, false)
                                    }
                                    editor.apply()
                                },
                            )
                        },
                        onClick = onOpenHideMe,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.feature_round_avatar),
                        summary = stringResource(R.string.message_time_row_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Contacts,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        endActions = {
                            Switch(
                                checked = roundAvatarEnabled,
                                onCheckedChange = {
                                    roundAvatarEnabled = it
                                    prefs.edit().putBoolean(Prefs.ROUND_AVATAR_ENABLED, it).apply()
                                },
                            )
                        },
                        onClick = onOpenRoundAvatar,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    BasicComponent(
                        title = stringResource(R.string.feature_home_quick_panel),
                        summary = stringResource(R.string.home_quick_panel_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.GridView,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        endActions = {
                            Switch(
                                checked = homePanelEnabled,
                                onCheckedChange = {
                                    homePanelEnabled = it
                                    prefs.edit().putBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, it).apply()
                                },
                            )
                        },
                        onClick = onOpenHomeQuickPanel,
                    )
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun GlassSectionTitle(titleRes: Int) {
        Text(
            text = stringResource(titleRes),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
        )
    }

    @Composable
    private fun MiuixGlassSlider(
        labelRes: Int,
        summaryRes: Int,
        value: Float,
        valueText: String,
        range: ClosedFloatingPointRange<Float>,
        onChange: (Float) -> Unit,
    ) {
        BasicComponent(
            title = stringResource(labelRes),
            summary = stringResource(summaryRes),
            endActions = {
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            },
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }

    @Composable
    private fun LiquidGlassDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var settings by remember(show) { mutableStateOf(loadLiquidGlassSettings(prefs)) }
        SuperDialog(
            show = show,
            title = stringResource(R.string.feature_liquid_glass),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                GlassSectionTitle(R.string.glass_section_basic)
                SuperSwitch(
                    checked = settings.solidBar,
                    onCheckedChange = { settings = settings.copy(solidBar = it) },
                    title = stringResource(R.string.glass_solid_bar),
                    summary = stringResource(R.string.glass_solid_bar_summary),
                )
                SuperSwitch(
                    checked = settings.outline,
                    onCheckedChange = { settings = settings.copy(outline = it) },
                    title = stringResource(R.string.glass_outline),
                    summary = stringResource(R.string.glass_outline_summary),
                )
                SuperSwitch(
                    checked = settings.classicNavigation,
                    onCheckedChange = { settings = settings.copy(classicNavigation = it) },
                    title = stringResource(R.string.glass_classic_navigation),
                    summary = stringResource(R.string.glass_classic_navigation_summary),
                )

                GlassSectionTitle(R.string.glass_section_wechat)
                SuperSwitch(
                    checked = settings.wechatRebuildMenu,
                    onCheckedChange = { settings = settings.copy(wechatRebuildMenu = it) },
                    title = stringResource(R.string.glass_wechat_rebuild_menu),
                    summary = stringResource(R.string.glass_wechat_rebuild_menu_summary),
                )
                Text(
                    text = stringResource(R.string.glass_message_menu_summary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )

                GlassSectionTitle(R.string.glass_section_appearance)
                Text(
                    text = stringResource(R.string.glass_theme_mode),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                val themeOptions = listOf(
                    LiquidGlassSettings.THEME_SYSTEM to R.string.glass_theme_system,
                    LiquidGlassSettings.THEME_LIGHT to R.string.glass_theme_light,
                    LiquidGlassSettings.THEME_DARK to R.string.glass_theme_dark,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    themeOptions.forEach { (mode, labelRes) ->
                        val selected = settings.themeMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                )
                                .clickable { settings = settings.copy(themeMode = mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MiuixTheme.textStyles.body2,
                                color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                SuperSwitch(
                    checked = settings.iconOnly,
                    onCheckedChange = { settings = settings.copy(iconOnly = it) },
                    title = stringResource(R.string.glass_icon_only),
                    summary = stringResource(R.string.glass_icon_only_summary),
                )
                SuperSwitch(
                    checked = settings.selectedAccent,
                    onCheckedChange = { settings = settings.copy(selectedAccent = it) },
                    title = stringResource(R.string.glass_selected_accent),
                    summary = stringResource(R.string.glass_selected_accent_summary),
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_icon_scale,
                    summaryRes = R.string.glass_icon_scale_summary,
                    value = settings.iconScale,
                    valueText = formatGlassPercent(settings.iconScale),
                    range = 0.8f..1.2f,
                    onChange = { settings = settings.copy(iconScale = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_text_size,
                    summaryRes = R.string.glass_text_size_summary,
                    value = settings.textSize,
                    valueText = "${formatGlassSp(settings.textSize)} sp",
                    range = 9f..14f,
                    onChange = { settings = settings.copy(textSize = it) },
                )

                GlassSectionTitle(R.string.glass_section_size)
                MiuixGlassSlider(
                    labelRes = R.string.glass_bar_height,
                    summaryRes = R.string.glass_bar_height_summary,
                    value = settings.barHeight,
                    valueText = "${formatGlassInt(settings.barHeight)} dp",
                    range = 56f..64f,
                    onChange = { settings = settings.copy(barHeight = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_tab_width,
                    summaryRes = R.string.glass_tab_width_summary,
                    value = settings.tabWidth,
                    valueText = "${formatGlassInt(settings.tabWidth)} dp",
                    range = 64f..92f,
                    onChange = { settings = settings.copy(tabWidth = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_bottom_padding,
                    summaryRes = R.string.glass_bottom_padding_summary,
                    value = settings.bottomPadding,
                    valueText = "${formatGlassInt(settings.bottomPadding)} dp",
                    range = 4f..28f,
                    onChange = { settings = settings.copy(bottomPadding = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_full_bar_side_margin,
                    summaryRes = R.string.glass_full_bar_side_margin_summary,
                    value = settings.fullBarSideMarginPercent,
                    valueText = formatGlassPercent(settings.fullBarSideMarginPercent / 100f),
                    range = 50f..200f,
                    onChange = { settings = settings.copy(fullBarSideMarginPercent = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_bottom_bar_margin,
                    summaryRes = R.string.glass_bottom_bar_margin_summary,
                    value = settings.bottomBarMarginPercent,
                    valueText = formatGlassPercent(settings.bottomBarMarginPercent / 100f),
                    range = 50f..200f,
                    onChange = { settings = settings.copy(bottomBarMarginPercent = it) },
                )

                GlassSectionTitle(R.string.glass_section_effect)
                MiuixGlassSlider(
                    labelRes = R.string.glass_blur_radius,
                    summaryRes = R.string.glass_blur_radius_summary,
                    value = settings.blurRadius,
                    valueText = formatGlassDecimal(settings.blurRadius),
                    range = 0f..16f,
                    onChange = { settings = settings.copy(blurRadius = it) },
                )
                MiuixGlassSlider(
                    labelRes = R.string.glass_dark_highlight,
                    summaryRes = R.string.glass_dark_highlight_summary,
                    value = settings.darkHighlightStrength,
                    valueText = formatGlassPercent(settings.darkHighlightStrength),
                    range = 0.5f..1.7f,
                    onChange = { settings = settings.copy(darkHighlightStrength = it) },
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.message_time_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.message_time_save),
                        onClick = {
                            saveLiquidGlassSettings(prefs, settings)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun HomeQuickPanelDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var settings by remember(show) { mutableStateOf(loadHomeQuickPanelSettings(prefs)) }
        SuperDialog(
            show = show,
            title = stringResource(R.string.feature_home_quick_panel),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SuperSwitch(
                    checked = settings.enabled,
                    onCheckedChange = { settings = settings.copy(enabled = it) },
                    title = stringResource(R.string.feature_home_quick_panel),
                    summary = stringResource(R.string.home_quick_panel_summary),
                )
                GlassSectionTitle(R.string.home_quick_panel_section_cards)
                SuperSwitch(
                    checked = settings.cardTime,
                    onCheckedChange = { settings = settings.copy(cardTime = it) },
                    title = stringResource(R.string.home_quick_panel_card_time),
                    summary = stringResource(R.string.home_quick_panel_card_time_summary),
                )
                SuperSwitch(
                    checked = settings.cardWallet,
                    onCheckedChange = { settings = settings.copy(cardWallet = it) },
                    title = stringResource(R.string.home_quick_panel_card_wallet),
                    summary = stringResource(R.string.home_quick_panel_card_wallet_summary),
                )
                SuperSwitch(
                    checked = settings.cardHitokoto,
                    onCheckedChange = { settings = settings.copy(cardHitokoto = it) },
                    title = stringResource(R.string.home_quick_panel_card_hitokoto),
                    summary = stringResource(R.string.home_quick_panel_card_hitokoto_summary),
                )
                GlassSectionTitle(R.string.home_quick_panel_section_actions)
                SuperSwitch(
                    checked = settings.actMarkRead,
                    onCheckedChange = { settings = settings.copy(actMarkRead = it) },
                    title = stringResource(R.string.home_quick_panel_act_mark_read),
                )
                SuperSwitch(
                    checked = settings.actScan,
                    onCheckedChange = { settings = settings.copy(actScan = it) },
                    title = stringResource(R.string.home_quick_panel_act_scan),
                )
                SuperSwitch(
                    checked = settings.actPay,
                    onCheckedChange = { settings = settings.copy(actPay = it) },
                    title = stringResource(R.string.home_quick_panel_act_pay),
                )
                SuperSwitch(
                    checked = settings.actAddFriend,
                    onCheckedChange = { settings = settings.copy(actAddFriend = it) },
                    title = stringResource(R.string.home_quick_panel_act_add_friend),
                )
                SuperSwitch(
                    checked = settings.actMoments,
                    onCheckedChange = { settings = settings.copy(actMoments = it) },
                    title = stringResource(R.string.home_quick_panel_act_moments),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.message_time_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.message_time_save),
                        onClick = {
                            saveHomeQuickPanelSettings(prefs, settings)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun CenterProfileCardDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var showName by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_NAME, true))
        }
        var showAlias by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_ALIAS, true))
        }
        var showSignature by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_SIGNATURE, true))
        }
        var nameText by remember(show) {
            mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_NAME_TEXT, "").orEmpty())
        }
        var aliasText by remember(show) {
            mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_ALIAS_TEXT, "").orEmpty())
        }
        var signatureText by remember(show) {
            mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_SIGNATURE_TEXT, "").orEmpty())
        }
        var avatarTopMargin by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.CENTER_PROFILE_AVATAR_TOP_MARGIN, Prefs.DEFAULT_PROFILE_AVATAR_TOP_MARGIN).toString(),
            )
        }
        var avatarSize by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.CENTER_PROFILE_AVATAR_SIZE, Prefs.DEFAULT_PROFILE_AVATAR_SIZE).toString(),
            )
        }
        var nameTopMargin by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.CENTER_PROFILE_NAME_TOP_MARGIN, Prefs.DEFAULT_PROFILE_NAME_TOP_MARGIN).toString(),
            )
        }
        var aliasTopMargin by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.CENTER_PROFILE_ALIAS_TOP_MARGIN, Prefs.DEFAULT_PROFILE_ALIAS_TOP_MARGIN).toString(),
            )
        }
        var signatureTopMargin by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.CENTER_PROFILE_SIGNATURE_TOP_MARGIN, Prefs.DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN).toString(),
            )
        }
        var lightBg by remember(show) {
            mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_LIGHT_BG, Prefs.DEFAULT_PROFILE_LIGHT_BG) ?: Prefs.DEFAULT_PROFILE_LIGHT_BG)
        }
        var darkBg by remember(show) {
            mutableStateOf(prefs.getString(Prefs.CENTER_PROFILE_DARK_BG, Prefs.DEFAULT_PROFILE_DARK_BG) ?: Prefs.DEFAULT_PROFILE_DARK_BG)
        }
        SuperDialog(
            show = show,
            title = stringResource(R.string.center_profile_title),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(R.string.center_profile_visibility),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                )
                SuperSwitch(
                    checked = showName,
                    onCheckedChange = { showName = it },
                    title = stringResource(R.string.center_profile_show_name),
                )
                SuperSwitch(
                    checked = showAlias,
                    onCheckedChange = { showAlias = it },
                    title = stringResource(R.string.center_profile_show_alias),
                )
                SuperSwitch(
                    checked = showSignature,
                    onCheckedChange = { showSignature = it },
                    title = stringResource(R.string.center_profile_show_signature),
                )
                Text(
                    text = stringResource(R.string.center_profile_replacements),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_custom_name),
                    value = nameText,
                    onValueChange = { nameText = it },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_custom_alias),
                    value = aliasText,
                    onValueChange = { aliasText = it },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_custom_signature),
                    value = signatureText,
                    onValueChange = { signatureText = it },
                )
                Text(
                    text = stringResource(R.string.center_profile_layout),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_avatar_top_margin),
                    value = avatarTopMargin,
                    onValueChange = { input -> avatarTopMargin = input.filter { it.isDigit() } },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_avatar_size),
                    value = avatarSize,
                    onValueChange = { input -> avatarSize = input.filter { it.isDigit() } },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_name_top_margin),
                    value = nameTopMargin,
                    onValueChange = { input -> nameTopMargin = input.filter { it.isDigit() } },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_alias_top_margin),
                    value = aliasTopMargin,
                    onValueChange = { input -> aliasTopMargin = input.filter { it.isDigit() } },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_signature_top_margin),
                    value = signatureTopMargin,
                    onValueChange = { input -> signatureTopMargin = input.filter { it.isDigit() } },
                )
                Text(
                    text = stringResource(R.string.center_profile_colors),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_light_bg),
                    value = lightBg,
                    onValueChange = { lightBg = it },
                )
                MiuixDialogField(
                    label = stringResource(R.string.center_profile_dark_bg),
                    value = darkBg,
                    onValueChange = { darkBg = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.message_time_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.message_time_save),
                        onClick = {
                            val avatarTop = avatarTopMargin.toIntOrNull()
                            val avatar = avatarSize.toIntOrNull()
                            val nameTop = nameTopMargin.toIntOrNull()
                            val aliasTop = aliasTopMargin.toIntOrNull()
                            val signatureTop = signatureTopMargin.toIntOrNull()
                            if (avatarTop == null || avatar == null || nameTop == null ||
                                aliasTop == null || signatureTop == null || avatar <= 0
                            ) {
                                Toast.makeText(
                                    context,
                                    R.string.message_time_invalid_number,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@TextButton
                            }
                            val validLight = lightBg.trim().takeIf {
                                runCatching { android.graphics.Color.parseColor(it) }.isSuccess
                            } ?: Prefs.DEFAULT_PROFILE_LIGHT_BG
                            val validDark = darkBg.trim().takeIf {
                                runCatching { android.graphics.Color.parseColor(it) }.isSuccess
                            } ?: Prefs.DEFAULT_PROFILE_DARK_BG
                            prefs.edit()
                                .putBoolean(Prefs.CENTER_PROFILE_SHOW_NAME, showName)
                                .putBoolean(Prefs.CENTER_PROFILE_SHOW_ALIAS, showAlias)
                                .putBoolean(Prefs.CENTER_PROFILE_SHOW_SIGNATURE, showSignature)
                                .putString(Prefs.CENTER_PROFILE_NAME_TEXT, nameText.trim())
                                .putString(Prefs.CENTER_PROFILE_ALIAS_TEXT, aliasText.trim())
                                .putString(Prefs.CENTER_PROFILE_SIGNATURE_TEXT, signatureText.trim())
                                .putInt(Prefs.CENTER_PROFILE_AVATAR_TOP_MARGIN, avatarTop.coerceIn(0, 200))
                                .putInt(Prefs.CENTER_PROFILE_AVATAR_SIZE, avatar.coerceIn(1, 200))
                                .putInt(Prefs.CENTER_PROFILE_NAME_TOP_MARGIN, nameTop.coerceIn(0, 200))
                                .putInt(Prefs.CENTER_PROFILE_ALIAS_TOP_MARGIN, aliasTop.coerceIn(0, 200))
                                .putInt(Prefs.CENTER_PROFILE_SIGNATURE_TOP_MARGIN, signatureTop.coerceIn(0, 200))
                                .putString(Prefs.CENTER_PROFILE_LIGHT_BG, validLight)
                                .putString(Prefs.CENTER_PROFILE_DARK_BG, validDark)
                                .apply()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun MiuixDialogField(
        label: String,
        value: String,
        onValueChange: (String) -> Unit,
        useLabelAsPlaceholder: Boolean = true,
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }

    @Composable
    private fun HideMeTabDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var hideMoments by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_MOMENTS, false))
        }
        var hideFinder by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_FINDER, false))
        }
        var hideCards by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_CARDS, false))
        }
        var hideEmoji by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_EMOJI, false))
        }
        SuperDialog(
            show = show,
            title = stringResource(R.string.hide_me_title),
            onDismissRequest = onDismiss,
        ) {
            Column {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        checked = hideMoments,
                        onCheckedChange = {
                            hideMoments = it
                            val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_MOMENTS, it)
                            if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                            editor.apply()
                        },
                        title = stringResource(R.string.hide_me_moments),
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    SuperSwitch(
                        checked = hideFinder,
                        onCheckedChange = {
                            hideFinder = it
                            val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_FINDER, it)
                            if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                            editor.apply()
                        },
                        title = stringResource(R.string.hide_me_works),
                        summary = stringResource(R.string.hide_me_works_summary),
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    SuperSwitch(
                        checked = hideCards,
                        onCheckedChange = {
                            hideCards = it
                            val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_CARDS, it)
                            if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                            editor.apply()
                        },
                        title = stringResource(R.string.hide_me_cards),
                        summary = stringResource(R.string.hide_me_cards_summary),
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    SuperSwitch(
                        checked = hideEmoji,
                        onCheckedChange = {
                            hideEmoji = it
                            val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_EMOJI, it)
                            if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                            editor.apply()
                        },
                        title = stringResource(R.string.hide_me_stickers),
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun AvatarManagerDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var avatars by remember { mutableStateOf(readAvatarMap(prefs)) }
        var names by remember { mutableStateOf(readAvatarNames(prefs)) }
        var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
        var requestNonce by remember { mutableIntStateOf(0) }
        var pending by remember { mutableStateOf<AvatarContact?>(null) }
        val searchState = remember { TextFieldState() }
        val query = searchState.text.toString()
        val scope = rememberCoroutineScope()

        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = pending
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            scope.launch {
                val base64 = withContext(Dispatchers.IO) { encodeAvatar(context, uri) }
                if (base64.isNullOrBlank()) {
                    Log.e("ShanhaiAvatar", "encode failed, uri=$uri")
                    Toast.makeText(context, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    saveCustomAvatar(context, target.username, target.display, base64)
                }
                Log.i("ShanhaiAvatar", "avatar saved for ${target.username}, base64=${base64.length}")
                avatars = readAvatarMap(prefs)
                names = readAvatarNames(prefs)
                Toast.makeText(context, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
            }
        }

        DisposableEffect(show, requestNonce) {
            if (!show) return@DisposableEffect onDispose {}
            val requestId = UUID.randomUUID().toString()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    if (intent.getStringExtra(Core.EXTRA_REQUEST_ID) != requestId) return
                    val raw = intent.getStringExtra(Core.EXTRA_CONTACTS) ?: return
                    contacts = runCatching {
                        val array = JSONArray(raw)
                        buildList {
                            for (i in 0 until array.length()) {
                                val item = array.optJSONObject(i) ?: continue
                                val username = item.optString("username")
                                if (username.isBlank()) continue
                                val display = item.optString("display").ifBlank { username }
                                add(AvatarContact(username, display))
                            }
                        }
                    }.getOrDefault(emptyList())
                    Log.i("ShanhaiAvatar", "收到好友列表：${contacts.size} 条")
                }
            }
            val filter = IntentFilter(Core.ACTION_CONTACTS_RESULT)
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(receiver, filter)
            }
            context.sendBroadcast(
                Intent(Core.ACTION_REQUEST_CONTACTS)
                    .setPackage(Core.HOST_PACKAGE)
                    .putExtra(Core.EXTRA_REQUEST_ID, requestId),
            )
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }

        val filtered = remember(query, contacts) {
            if (query.isBlank()) {
                contacts
            } else {
                contacts.filter {
                    it.display.contains(query, ignoreCase = true) ||
                        it.username.contains(query, ignoreCase = true)
                }
            }
        }

        SuperDialog(
            show = show,
            title = stringResource(R.string.avatar_title),
            onDismissRequest = onDismiss,
        ) {
            Column {
                TextField(
                    state = searchState,
                    label = stringResource(R.string.avatar_search),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                    if (avatars.isNotEmpty()) {
                        items(avatars.keys.toList(), key = { "configured-$it" }) { username ->
                            BasicComponent(
                                title = names[username] ?: username,
                                summary = username,
                                endActions = {
                                    TextButton(
                                        text = stringResource(R.string.avatar_clear),
                                        onClick = {
                                            removeCustomAvatar(context, username)
                                            avatars = readAvatarMap(prefs)
                                            names = readAvatarNames(prefs)
                                        },
                                    )
                                },
                            )
                        }
                        item(key = "configured-divider") {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            BasicComponent(title = stringResource(R.string.avatar_no_contacts))
                        }
                        item(key = "retry") {
                            TextButton(
                                text = stringResource(R.string.avatar_retry),
                                onClick = { requestNonce++ },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        items(filtered, key = { "contact-${it.username}" }) { contact ->
                            BasicComponent(
                                title = contact.display,
                                summary = contact.username,
                                endActions = {
                                    if (avatars.containsKey(contact.username)) {
                                        Text(
                                            text = stringResource(R.string.avatar_set),
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                    }
                                },
                                onClick = {
                                    pending = contact
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.dialog_done),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun FeatureSwitch(
        titleRes: Int,
        icon: ImageVector,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
    ) {
        SuperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = stringResource(titleRes),
            startAction = {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                )
            },
        )
    }

    @Composable
    private fun AboutPage(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        uiStyle: UiStyle,
        onStyleSelected: (UiStyle) -> Unit,
        onOpenUpdateSettings: () -> Unit,
    ) {
        val context = LocalContext.current
        var showThemeDialog by remember { mutableStateOf(false) }
        var showLogDialog by remember { mutableStateOf(false) }

        PageList(padding, scrollBehavior) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.drawable.developer_avatar),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.developer_name),
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.developer_role),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.graphicsLayer { alpha = 0.6f },
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.update_settings_title)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.update_settings_title),
                        summary = stringResource(R.string.update_settings_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Notes,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = onOpenUpdateSettings,
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.section_appearance)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.theme_title),
                        summary = uiStyle.displayName,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Tune,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { showThemeDialog = true },
                    )
                }
            }
            item { SmallTitle(text = stringResource(R.string.log_title)) }
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SuperArrow(
                        title = stringResource(R.string.log_title),
                        summary = stringResource(R.string.log_summary),
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Notes,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                        onClick = { showLogDialog = true },
                    )
                }
            }
        }

        SuperDialog(
            show = showThemeDialog,
            title = stringResource(R.string.theme_title),
            onDismissRequest = { showThemeDialog = false },
        ) {
            Column {
                UiStyle.entries.forEachIndexed { index, style ->
                    BasicComponent(
                        title = style.displayName,
                        onClick = {
                            showThemeDialog = false
                            if (style != uiStyle) onStyleSelected(style)
                        },
                        endActions = {
                            if (style == uiStyle) {
                                Icon(
                                    imageVector = MiuixIcons.Ok,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                        },
                    )
                    if (index != UiStyle.entries.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                    }
                }
            }
        }

        SuperDialog(
            show = showLogDialog,
            title = stringResource(R.string.log_title),
            onDismissRequest = { showLogDialog = false },
        ) {
            Column {
                TextButton(
                    text = stringResource(R.string.log_export),
                    onClick = {
                        showLogDialog = false
                        Thread {
                            val path = LogExport.export(context)
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(
                                    context,
                                    if (path != null) context.getString(R.string.log_export_done, path) else context.getString(R.string.log_export_failed),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }.start()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun PageList(
        padding: PaddingValues,
        scrollBehavior: ScrollBehavior,
        content: LazyListScope.() -> Unit,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            content = content,
        )
    }

    private fun modulePreferences(context: Context): SharedPreferences = uiModulePreferences(context)

    private fun ensureFeatureDefaults() {
        val prefs = modulePreferences(this)
        val editor = prefs.edit()
        var changed = false
        val all = primaryFeatures() + chatFeatures() + featureGroups().flatMap { it.features }

        val baselineKey = "shanhai_config_baseline_v1"
        if (!prefs.contains(baselineKey)) {
            all.forEach { editor.putBoolean(it.key, it.default) }
            editor.putBoolean(Prefs.VERBOSE, false)
            editor.remove("theme_enabled")
            editor.remove("theme_current_id")
            editor.remove("bubble_skin_enabled")
            editor.putBoolean(baselineKey, true)
            changed = true
        } else {
            all.forEach { spec ->
                if (!prefs.contains(spec.key)) {
                    editor.putBoolean(spec.key, spec.default)
                    changed = true
                }
            }
        }
        if (changed) editor.apply()
    }

    private fun readAvatarMap(prefs: SharedPreferences): Map<String, String> =
        readJsonMap(prefs, Core.CUSTOM_AVATARS)

    private fun readAvatarNames(prefs: SharedPreferences): Map<String, String> =
        readJsonMap(prefs, Core.CUSTOM_AVATAR_NAMES)

    private fun readJsonMap(prefs: SharedPreferences, key: String): Map<String, String> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { name ->
                    val value = obj.optString(name)
                    if (name.isNotBlank() && value.isNotBlank()) put(name, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveCustomAvatar(
        context: Context,
        username: String,
        display: String,
        base64: String,
    ) {
        val prefs = modulePreferences(context)
        val avatars = readAvatarMap(prefs).toMutableMap().apply { put(username, base64) }
        val names = readAvatarNames(prefs).toMutableMap().apply { put(username, display) }
        writeAvatarConfig(prefs, avatars, names)
    }

    private fun removeCustomAvatar(context: Context, username: String) {
        val prefs = modulePreferences(context)
        val avatars = readAvatarMap(prefs).toMutableMap().apply { remove(username) }
        val names = readAvatarNames(prefs).toMutableMap().apply { remove(username) }
        writeAvatarConfig(prefs, avatars, names)
    }

    private fun writeAvatarConfig(
        prefs: SharedPreferences,
        avatars: Map<String, String>,
        names: Map<String, String>,
    ) {
        val avatarObj = JSONObject().apply { avatars.forEach { (k, v) -> put(k, v) } }
        val nameObj = JSONObject().apply { names.forEach { (k, v) -> put(k, v) } }
        prefs.edit()
            .putString(Core.CUSTOM_AVATARS, avatarObj.toString())
            .putString(Core.CUSTOM_AVATAR_NAMES, nameObj.toString())
            .putString(Core.CUSTOM_AVATAR_REVISION, System.currentTimeMillis().toString())
            .apply()
    }

    private fun encodeAvatar(context: Context, uri: Uri): String? {
        return try {
            val resolver = context.contentResolver
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("openInputStream returned null")
            if (bytes.isEmpty()) throw IllegalStateException("empty image stream")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                Log.e(
                    "ShanhaiAvatar",
                    "bounds decode failed: mime=${resolver.getType(uri)} size=${bytes.size}",
                )
                return null
            }

            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: throw IllegalStateException("full decode failed ${bounds.outWidth}x${bounds.outHeight}")

            val sourceWidth = source.width
            val sourceHeight = source.height
            val side = minOf(sourceWidth, sourceHeight).coerceAtLeast(1)
            val left = (sourceWidth - side) / 2
            val top = (sourceHeight - side) / 2
            val cropped = Bitmap.createBitmap(source, left, top, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, 256, 256, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            val jpeg = out.toByteArray()

            if (source !== cropped) source.recycle()
            if (cropped !== scaled) cropped.recycle()
            scaled.recycle()

            Log.i("ShanhaiAvatar", "encoded ${sourceWidth}x${sourceHeight} -> ${jpeg.size} bytes")
            Base64.encodeToString(jpeg, Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.e("ShanhaiAvatar", "encodeAvatar exception: $uri", t)
            null
        }
    }

    @Composable
    private fun MiuixChatPage(onBack: () -> Unit) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        val chat = remember { chatFeatures() }
        val states = remember(chat, prefs) {
            mutableStateMapOf<String, Boolean>().apply {
                chat.forEach { spec ->
                    put(spec.key, prefs.getBoolean(spec.key, spec.default))
                }
            }
        }
        var showDialog by remember { mutableStateOf(false) }
        var showSwipeDialog by remember { mutableStateOf(false) }
        fun setFeature(spec: FeatureSpec, checked: Boolean) {
            states[spec.key] = checked
            prefs.edit().putBoolean(spec.key, checked).apply()
        }
        MiuixSubPageScaffold(
            title = stringResource(R.string.section_chat),
            onBack = onBack,
        ) { padding, scrollBehavior ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    chat.forEachIndexed { index, spec ->
                        val checked = states[spec.key] ?: spec.default
                        if (spec.key == Prefs.MESSAGE_TIME_ENABLED) {
                            BasicComponent(
                                title = stringResource(spec.titleRes),
                                summary = stringResource(R.string.message_time_row_summary),
                                startAction = {
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                },
                                endActions = {
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                    )
                                },
                                onClick = { showDialog = true },
                            )
                        } else if (spec.key == Prefs.SWIPE_OPS_ENABLED) {
                            BasicComponent(
                                title = stringResource(spec.titleRes),
                                summary = stringResource(R.string.swipe_ops_row_summary),
                                startAction = {
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                },
                                endActions = {
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                    )
                                },
                                onClick = { showSwipeDialog = true },
                            )
                        } else {
                            FeatureSwitch(
                                titleRes = spec.titleRes,
                                icon = spec.icon,
                                checked = checked,
                            ) { setFeature(spec, it) }
                        }
                        if (index != chat.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        }
        MessageTimeDialog(
            show = showDialog,
            onDismiss = { showDialog = false },
        )
        SwipeOpsDialog(
            show = showSwipeDialog,
            onDismiss = { showSwipeDialog = false },
        )
    }

    @Composable
    private fun SwipeOpsDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var repeat by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_REPEAT, true))
        }
        var sticker by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_STICKER, true))
        }
        var image by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.SWIPE_OPS_IMAGE, true))
        }
        SuperDialog(
            show = show,
            title = stringResource(R.string.feature_swipe_ops),
            onDismissRequest = onDismiss,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.swipe_ops_usage),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                )
                SuperSwitch(
                    checked = repeat,
                    onCheckedChange = {
                        repeat = it
                        prefs.edit().putBoolean(Prefs.SWIPE_OPS_REPEAT, it).apply()
                    },
                    title = stringResource(R.string.swipe_ops_repeat),
                )
                SuperSwitch(
                    checked = sticker,
                    onCheckedChange = {
                        sticker = it
                        prefs.edit().putBoolean(Prefs.SWIPE_OPS_STICKER, it).apply()
                    },
                    title = stringResource(R.string.swipe_ops_sticker),
                )
                SuperSwitch(
                    checked = image,
                    onCheckedChange = {
                        image = it
                        prefs.edit().putBoolean(Prefs.SWIPE_OPS_IMAGE, it).apply()
                    },
                    title = stringResource(R.string.swipe_ops_image),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.swipe_ops_close),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun MessageTimeDialog(
        show: Boolean,
        onDismiss: () -> Unit,
    ) {
        val context = LocalContext.current
        val prefs = remember(context) { modulePreferences(context) }
        var expanded by remember(show) { mutableStateOf(false) }
        var template by remember(show) {
            val stored = prefs.getString(Prefs.MESSAGE_TIME_TEMPLATE, null)
            mutableStateOf(
                if (stored == null || stored == Prefs.LEGACY_MESSAGE_TIME_TEMPLATE) {
                    Prefs.DEFAULT_MESSAGE_TIME_TEMPLATE
                } else {
                    stored
                },
            )
        }
        var format by remember(show) {
            mutableStateOf(
                prefs.getString(Prefs.MESSAGE_TIME_FORMAT, Prefs.DEFAULT_MESSAGE_TIME_FORMAT)
                    ?: Prefs.DEFAULT_MESSAGE_TIME_FORMAT,
            )
        }
        var sizeText by remember(show) {
            mutableStateOf(
                prefs.getInt(Prefs.MESSAGE_TIME_SIZE, Prefs.DEFAULT_MESSAGE_TIME_SIZE).toString(),
            )
        }
        var colorLight by remember(show) {
            mutableStateOf(
                prefs.getString(Prefs.MESSAGE_TIME_COLOR_LIGHT, Prefs.DEFAULT_MESSAGE_TIME_COLOR)
                    ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR,
            )
        }
        var colorDark by remember(show) {
            mutableStateOf(
                prefs.getString(Prefs.MESSAGE_TIME_COLOR_DARK, Prefs.DEFAULT_MESSAGE_TIME_COLOR)
                    ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR,
            )
        }
        var centered by remember(show) {
            mutableStateOf(prefs.getBoolean(Prefs.MESSAGE_TIME_CENTERED, false))
        }
        SuperDialog(
            show = show,
            title = stringResource(R.string.message_time_title),
            onDismissRequest = onDismiss,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.message_time_expand_settings),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = MiuixIcons.ChevronForward,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 90f else 0f },
                    )
                }
                if (expanded) {
                    TextField(
                        value = template,
                        onValueChange = { template = it },
                        label = stringResource(R.string.message_time_template),
                        useLabelAsPlaceholder = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Text(
                        text = stringResource(R.string.message_time_placeholders),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MESSAGE_TIME_PLACEHOLDERS.forEach { (labelRes, token) ->
                            MiuixPlaceholderChip(stringResource(labelRes)) {
                                template += token
                            }
                        }
                    }
                }
                TextField(
                    value = format,
                    onValueChange = { format = it },
                    label = stringResource(R.string.message_time_format),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = sizeText,
                    onValueChange = { input -> sizeText = input.filter { it.isDigit() } },
                    label = stringResource(R.string.message_time_size),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = colorLight,
                    onValueChange = { colorLight = it },
                    label = stringResource(R.string.message_time_color_light),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                TextField(
                    value = colorDark,
                    onValueChange = { colorDark = it },
                    label = stringResource(R.string.message_time_color_dark),
                    useLabelAsPlaceholder = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                SuperSwitch(
                    checked = centered,
                    onCheckedChange = { centered = it },
                    title = stringResource(R.string.message_time_centered),
                    summary = stringResource(R.string.message_time_centered_summary),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.message_time_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.message_time_save),
                        onClick = {
                            val size = sizeText.toIntOrNull()
                            if (size == null || size <= 0) {
                                Toast.makeText(
                                    context,
                                    R.string.message_time_invalid_number,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@TextButton
                            }
                            prefs.edit()
                                .putString(Prefs.MESSAGE_TIME_TEMPLATE, template)
                                .putString(Prefs.MESSAGE_TIME_FORMAT, format)
                                .putInt(Prefs.MESSAGE_TIME_SIZE, size)
                                .putString(Prefs.MESSAGE_TIME_COLOR_LIGHT, colorLight)
                                .putString(Prefs.MESSAGE_TIME_COLOR_DARK, colorDark)
                                .putBoolean(Prefs.MESSAGE_TIME_CENTERED, centered)
                                .apply()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun MiuixPlaceholderChip(text: String, onClick: () -> Unit) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }

    @Composable
    private fun MiuixSubPageScaffold(
        title: String,
        onBack: () -> Unit,
        bottomBar: @Composable () -> Unit = {},
        content: @Composable (PaddingValues, ScrollBehavior) -> Unit,
    ) {
        val scrollBehavior = MiuixScrollBehavior()
        Scaffold(
            topBar = {
                SmallTopAppBar(
                    title = title,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Back,
                                contentDescription = stringResource(R.string.action_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = bottomBar,
        ) { padding -> content(padding, scrollBehavior) }
    }

    @Composable
    private fun MiuixUpdateSettingsPage(
        onBack: () -> Unit,
        onOpenAboutStay: () -> Unit,
    ) {
        val context = LocalContext.current
        var hidden by remember { mutableStateOf(LauncherIcon.isHidden(context)) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val versionName = UpdateCenter.currentVersionName(context)
        MiuixSubPageScaffold(
            title = stringResource(R.string.update_settings_title),
            onBack = onBack,
        ) { padding, scrollBehavior ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        checked = hidden,
                        onCheckedChange = { target ->
                            if (!busy) {
                                busy = true
                                failed = false
                                LauncherIcon.setHiddenAsync(context, target) { ok ->
                                    busy = false
                                    if (ok) {
                                        hidden = target
                                    } else {
                                        failed = true
                                    }
                                }
                            }
                        },
                        title = stringResource(R.string.hide_icon_title),
                        summary = when {
                            busy -> stringResource(R.string.hide_icon_busy_summary)
                            failed -> stringResource(R.string.hide_icon_failed_summary)
                            hidden -> stringResource(R.string.hide_icon_hidden_summary)
                            else -> stringResource(R.string.hide_icon_summary)
                        },
                        enabled = !busy,
                        startAction = {
                            Icon(
                                imageVector = MiuixIcons.Tune,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                            )
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = stringResource(R.string.about_stay_title),
                        endActions = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.about_stay_version_format, versionName),
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = MiuixIcons.ChevronForward,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                )
                            }
                        },
                        onClick = onOpenAboutStay,
                    )
                }
            }
        }
    }

    @Composable
    private fun MiuixAboutStayPage(
        onBack: () -> Unit,
        onOpenHistory: () -> Unit,
    ) {
        val context = LocalContext.current
        val versionName = UpdateCenter.currentVersionName(context)
        var showDialog by remember { mutableStateOf(false) }
        var dialogMessage by remember { mutableStateOf("") }
        var dialogUrl by remember { mutableStateOf<String?>(null) }
        MiuixSubPageScaffold(
            title = stringResource(R.string.about_stay_title),
            onBack = onBack,
            bottomBar = {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp)
                        .padding(top = 8.dp, bottom = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MiuixFooterText(stringResource(R.string.about_stay_tagline))
                        Spacer(Modifier.height(8.dp))
                        MiuixFooterText(stringResource(R.string.about_stay_license))
                        Spacer(Modifier.height(8.dp))
                        MiuixFooterText(stringResource(R.string.about_stay_disclaimer))
                        Spacer(Modifier.height(8.dp))
                        MiuixFooterText(stringResource(R.string.about_stay_copyright))
                        Spacer(Modifier.height(8.dp))
                        MiuixFooterText(stringResource(R.string.about_stay_affiliation))
                    }
                }
            },
        ) { padding, scrollBehavior ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.stay_foreground),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .aspectRatio(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.about_stay_version_format, versionName),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    MiuixAboutRow(
                        title = stringResource(R.string.update_history_title),
                        onClick = onOpenHistory,
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    MiuixAboutRow(
                        title = stringResource(R.string.about_stay_version_update),
                        onClick = {
                            if (!UpdateCenter.checking) {
                                dialogMessage = context.getString(R.string.update_checking)
                                dialogUrl = null
                                showDialog = true
                                UpdateCenter.checkManual(context) { result ->
                                    dialogMessage = when (result) {
                                        UpdateCheckResult.UPDATE_FOUND -> context.getString(
                                            R.string.update_found_message,
                                            UpdateCenter.latestRelease?.tag.orEmpty(),
                                        )
                                        UpdateCheckResult.UP_TO_DATE -> context.getString(R.string.update_latest)
                                        UpdateCheckResult.FAILED -> context.getString(R.string.update_failed)
                                    }
                                    dialogUrl = if (result == UpdateCheckResult.UPDATE_FOUND) {
                                        val release = UpdateCenter.latestRelease
                                        release?.htmlUrl?.takeIf { it.isNotBlank() }
                                            ?: "https://github.com/diyiqiuye/Stay/releases/tag/${release?.tag.orEmpty()}"
                                    } else {
                                        null
                                    }
                                }
                            }
                        },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    MiuixAboutRow(
                        title = stringResource(R.string.about_stay_join_group),
                        onClick = { UrlOpener.open(context, "https://t.me/QiuYestay") },
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    MiuixAboutRow(
                        title = stringResource(R.string.about_stay_project_title),
                        summary = stringResource(R.string.about_stay_project_summary),
                        onClick = { UrlOpener.open(context, "https://github.com/diyiqiuye/Stay") },
                    )
                }
            }
        }
        SuperDialog(
            show = showDialog,
            title = stringResource(R.string.update_dialog_title),
            onDismissRequest = { showDialog = false },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = dialogMessage,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Spacer(Modifier.height(8.dp))
                val url = dialogUrl
                if (url != null) {
                    TextButton(
                        text = stringResource(R.string.update_dialog_update),
                        onClick = {
                            showDialog = false
                            UrlOpener.open(context, url)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    text = stringResource(R.string.update_dialog_close),
                    onClick = { showDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun MiuixAboutRow(
        title: String,
        onClick: () -> Unit,
        summary: String? = null,
    ) {
        SuperArrow(
            title = title,
            summary = summary,
            onClick = onClick,
        )
    }

    @Composable
    private fun MiuixFooterText(text: String) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        )
    }

    @Composable
    private fun MiuixUpdateHistoryPage(onBack: () -> Unit) {
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            UpdateCenter.refreshHistory(context)
        }
        MiuixSubPageScaffold(
            title = stringResource(R.string.update_history_title),
            onBack = onBack,
        ) { padding, scrollBehavior ->
            when {
                UpdateCenter.history.isEmpty() && UpdateCenter.historyLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.update_history_loading),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
                UpdateCenter.history.isEmpty() && UpdateCenter.historyError -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .clickable { UpdateCenter.refreshHistory(context) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.update_history_failed),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
                UpdateCenter.history.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.update_history_empty),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(UpdateCenter.history, key = { it.tag }) { release ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                ) {
                                    Text(
                                        text = release.title,
                                        style = MiuixTheme.textStyles.title2,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = listOf(
                                            release.tag,
                                            UpdateCenter.formatDate(release.publishedAt),
                                        ).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                    )
                                    if (release.body.isNotBlank()) {
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = release.body.trim(),
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                        if (UpdateCenter.historyLoading) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.update_history_loading),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
