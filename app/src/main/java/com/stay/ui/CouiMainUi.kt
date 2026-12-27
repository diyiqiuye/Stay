package com.stay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.shape.CouiShape
import com.itos.coui.sheet.BottomSheet
import com.itos.coui.sheet.CouiSheetButton
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.textfield.TextField as CouiTextField
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import com.stay.R
import com.stay.core.Core
import com.stay.core.DownloadRedirectConfig
import com.stay.core.Prefs
import com.stay.core.UpdateCenter
import com.stay.core.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.UUID

private enum class CouiSubPage {
    MAIN,
    CHAT,
    UPDATE_SETTINGS,
    ABOUT_STAY,
    UPDATE_HISTORY,
}

@Composable
internal fun CouiModuleHome(
    moduleStatus: ModuleStatus,
    uiStyle: UiStyle,
    openFakeLocation: Boolean,
    onOpenFakeLocationHandled: () -> Unit,
    onRestartWeChat: () -> Unit,
    onStyleSelected: (UiStyle) -> Unit,
) {
    val homeLabel = stringResource(R.string.tab_home)
    val featuresLabel = stringResource(R.string.tab_features)
    val aboutLabel = stringResource(R.string.tab_about)
    val homeIcon = CouiIcons.Filled.Grid
    val featuresIcon = CouiIcons.Outlined.Setting
    val featuresSelectedIcon = CouiIcons.Filled.Setting
    val aboutIcon = CouiIcons.Outlined.Info
    val aboutSelectedIcon = CouiIcons.Filled.Info
    val navigationItems = remember(
        homeLabel,
        featuresLabel,
        aboutLabel,
        homeIcon,
        featuresIcon,
        featuresSelectedIcon,
        aboutIcon,
        aboutSelectedIcon,
    ) {
        listOf(
            CouiNavigationItem(homeLabel, homeIcon),
            CouiNavigationItem(
                featuresLabel,
                featuresIcon,
                featuresSelectedIcon,
            ),
            CouiNavigationItem(
                aboutLabel,
                aboutIcon,
                aboutSelectedIcon,
            ),
        )
    }
    val pagerState = rememberPagerState(pageCount = { navigationItems.size })
    val scope = rememberCoroutineScope()
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)

    var subPage by remember { mutableStateOf(CouiSubPage.MAIN) }
    LaunchedEffect(openFakeLocation) {
        if (openFakeLocation && pagerState.currentPage != 1) {
            pagerState.animateScrollToPage(
                page = 1,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
    }
    BackHandler(enabled = subPage != CouiSubPage.MAIN) {
        subPage = when (subPage) {
            CouiSubPage.ABOUT_STAY -> CouiSubPage.UPDATE_SETTINGS
            CouiSubPage.UPDATE_HISTORY -> CouiSubPage.ABOUT_STAY
            else -> CouiSubPage.MAIN
        }
    }
    BackHandler(enabled = subPage == CouiSubPage.MAIN && pagerState.currentPage != 0) {
        scope.launch {
            pagerState.animateScrollToPage(
                page = 0,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
    }

    var restartTick by remember { mutableIntStateOf(0) }
    val restartRotation by animateFloatAsState(
        targetValue = restartTick * 360f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "coui-restart-rotation",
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

    val bottomRenderer = remember {
        if (Build.VERSION.SDK_INT >= 34) runCatching { CouiFloatingRenderer() }.getOrNull() else null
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
        label = "coui-page",
    ) { page ->
        when (page) {
            CouiSubPage.CHAT -> CouiChatPage(
                onBack = { subPage = CouiSubPage.MAIN },
            )
            CouiSubPage.UPDATE_SETTINGS -> CouiUpdateSettingsPage(
                onBack = { subPage = CouiSubPage.MAIN },
                onOpenAboutStay = { subPage = CouiSubPage.ABOUT_STAY },
            )
            CouiSubPage.ABOUT_STAY -> CouiAboutStayPage(
                onBack = { subPage = CouiSubPage.UPDATE_SETTINGS },
                onOpenHistory = { subPage = CouiSubPage.UPDATE_HISTORY },
            )
            CouiSubPage.UPDATE_HISTORY -> CouiUpdateHistoryPage(
                onBack = { subPage = CouiSubPage.ABOUT_STAY },
            )
            CouiSubPage.MAIN -> Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = colors.background,
                topBar = {
                    CouiTopBar(
                        title = navigationItems[pagerState.currentPage].title,
                        restartRotation = restartRotation,
                        onRestart = {
                            restartTick++
                            onRestartWeChat()
                        },
                    )
                },
                bottomBar = {
                    CouiBottomBar(
                        pagerState = pagerState,
                        navigationItems = navigationItems,
                        bottomRenderer = bottomRenderer,
                        onSelect = { index: Int -> switchTo(index) },
                    )
                },
            ) { padding ->
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.Top,
                    beyondViewportPageCount = navigationItems.size - 1,
                ) { pageIndex ->
                    when (pageIndex) {
                        0 -> CouiHomePage(
                            status = moduleStatus,
                            padding = padding,
                            onOpenUpdateSettings = { subPage = CouiSubPage.UPDATE_SETTINGS },
                        )
                        1 -> CouiFeaturesPage(
                            padding = padding,
                            openFakeLocation = openFakeLocation,
                            onOpenFakeLocationHandled = onOpenFakeLocationHandled,
                            onOpenChat = { subPage = CouiSubPage.CHAT },
                        )
                        else -> CouiAboutPage(
                            padding = padding,
                            uiStyle = uiStyle,
                            onStyleSelected = onStyleSelected,
                            onOpenUpdateSettings = { subPage = CouiSubPage.UPDATE_SETTINGS },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiTopBar(
    title: String,
    restartRotation: Float,
    onRestart: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    TopAppBar(
        title = {
            M3Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        actions = {
            CouiTopBarActionButton(
                onClick = onRestart,
                icon = CouiIcons.Filled.Transfer,
                contentDescription = stringResource(R.string.action_restart_wechat),
                modifier = Modifier.graphicsLayer { rotationZ = restartRotation },
            )
        },
        dark = dark,
        colors = CouiTopAppBarDefaults.colors(titleColor = colors.title, dark = dark),
    )
}

@Composable
private fun CouiTopBarActionButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    if (Build.VERSION.SDK_INT >= 34) {
        TopAppBarButton(
            onClick = onClick,
            style = CouiTopAppBarButtonDefaults.style(dark),
        ) {
            Icon(
                modifier = Modifier.size(24.dp).then(modifier),
                imageVector = icon,
                contentDescription = contentDescription,
            )
        }
    } else {
        val source = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(48.dp)
                .clip(CouiShape(24.dp, 2f))
                .couiButtonFeedback(dark, source, true)
                .clickable(source, indication = null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modifier = Modifier.size(24.dp).then(modifier),
                imageVector = icon,
                contentDescription = contentDescription,
            )
        }
    }
}

@Composable
private fun CouiBottomBar(
    pagerState: androidx.compose.foundation.pager.PagerState,
    navigationItems: List<CouiNavigationItem>,
    bottomRenderer: CouiFloatingRenderer?,
    onSelect: (Int) -> Unit,
) {
    val selectedIndex = pagerState.currentPage
    if (bottomRenderer != null) {
        val dark = CouiTheme.isDark
        val baseMaterial = CouiNavigationBarDefaults.material(dark = dark)
        val navMaterial = remember(baseMaterial) { baseMaterial.copy(blurRadius = 0f) }
        NavigationBar(
            renderer = bottomRenderer,
            items = navigationItems,
            selectedIndex = selectedIndex,
            material = navMaterial,
            onSelection = onSelect,
        )
    } else {
        CouiPlainBottomBar(
            items = navigationItems,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun CouiPlainBottomBar(
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val source = remember { MutableInteractionSource() }
            val selected = index == selectedIndex
            val tint = if (selected) colors.accent else colors.summary
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .clip(CouiShape(20.dp, 2f))
                    .couiButtonFeedback(dark, source, true)
                    .clickable(source, indication = null, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    modifier = Modifier.size(24.dp),
                    imageVector = if (selected) item.selectedIcon else item.icon,
                    contentDescription = null,
                    tint = tint,
                )
                CouiText(text = item.title, kind = CouiTextKind.ItemSummary, color = tint)
            }
        }
    }
}

@Composable
private fun CouiPageList(
    padding: PaddingValues,
    content: LazyListScope.() -> Unit,
) {
    val overscroll = rememberCouiOverscrollEffect()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        overscrollEffect = overscroll,
        content = content,
    )
}

@Composable
private fun CouiHomePage(
    status: ModuleStatus,
    padding: PaddingValues,
    onOpenUpdateSettings: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors()
    val context = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    val pillVisible = UpdateCenter.hasUpdate
    val pillMotion = rememberCouiScaleVisibility(pillVisible)
    val pillSource = remember { MutableInteractionSource() }
    CouiPageList(padding) {
        if (pillMotion.isPresent) {
            item(key = "update-pill") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .couiScaleVisibility(pillMotion)
                            .clip(CouiShape(20.dp, 2f))
                            .background(colors.accent)
                            .couiButtonFeedback(dark, pillSource, pillVisible, list = true)
                            .clickable(
                                pillSource,
                                null,
                                pillVisible,
                                role = Role.Button,
                                onClick = onOpenUpdateSettings,
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CouiText(
                            text = stringResource(R.string.update_new_version_pill),
                            kind = CouiTextKind.ItemTitle,
                            color = Color.White,
                        )
                    }
                }
            }
        }
        item {
            Group {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = if (status.active) CouiIcons.Filled.ShieldCheck else CouiIcons.Filled.Close,
                            contentDescription = null,
                            tint = if (status.active) colors.accent else MaterialTheme.colorScheme.error,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(if (status.active) R.string.status_active else R.string.status_inactive),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(if (status.active) R.string.home_status_running else R.string.home_status_inactive),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
            }
        }
        item { CouiText(text = stringResource(R.string.home_section_actions), kind = CouiTextKind.ItemSummary, color = colors.summary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CouiHomeActionTile(
                        title = stringResource(R.string.home_action_join_group),
                        icon = CouiIcons.Filled.Users,
                        modifier = Modifier.weight(1f),
                        onClick = { UrlOpener.open(context, "https://t.me/QiuYestay") },
                    )
                    CouiHomeActionTile(
                        title = stringResource(R.string.home_action_restart_wechat),
                        icon = CouiIcons.Filled.SettingDetail,
                        modifier = Modifier.weight(1f),
                        onClick = { uiRestartWeChat(context) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CouiHomeActionTile(
                        title = stringResource(R.string.home_action_repository),
                        icon = CouiIcons.Filled.Grid,
                        modifier = Modifier.weight(1f),
                        onClick = { UrlOpener.open(context, "https://github.com/diyiqiuye/Stay") },
                    )
                    CouiHomeActionTile(
                        title = if (checking) "检查中…" else stringResource(R.string.home_action_check_update),
                        icon = CouiIcons.Filled.Certificate,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!checking) {
                                checking = true
                                UpdateCenter.checkManual(context) { result ->
                                    checking = false
                                    val msg = when (result) {
                                        UpdateCheckResult.UPDATE_FOUND -> "发现新版本 ${UpdateCenter.latestRelease?.tag.orEmpty()}"
                                        UpdateCheckResult.UP_TO_DATE -> "已是最新版本"
                                        UpdateCheckResult.FAILED -> "检查失败"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    )
                }
            }
        }
        item { CouiText(text = stringResource(R.string.home_section_device), kind = CouiTextKind.ItemSummary, color = colors.summary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        item {
            Group {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Phone,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = { CouiText(text = "手机型号", kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = "${Build.MANUFACTURER} ${Build.MODEL}", kind = CouiTextKind.ItemSummary, color = colors.summary) },
                )
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Certificate,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = { CouiText(text = "系统指纹", kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = Build.FINGERPRINT, kind = CouiTextKind.ItemSummary, color = colors.summary) },
                )
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.BookOpen,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = { CouiText(text = stringResource(R.string.home_action_support_dev), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = stringResource(R.string.home_support_dev_summary), kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = { UrlOpener.open(context, "https://afdian.com/a/QiuYeStay") },
                )
            }
        }
    }
}

@Composable
private fun CouiHomeActionTile(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CouiButton(
        onClick = onClick,
        modifier = modifier.height(92.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = CouiPageDefaults.themeColors().accent)
            CouiText(text = title, kind = CouiTextKind.ItemTitle, color = CouiPageDefaults.themeColors().title, maxLines = 1)
        }
    }
}

@Composable
private fun CouiFeaturesPage(
    padding: PaddingValues,
    openFakeLocation: Boolean,
    onOpenFakeLocationHandled: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    val secretFriendsIcon = CouiIcons.Filled.ShieldCheck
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

    val groupSheet = remember { mutableStateOf(false) }
    var activeGroup by remember { mutableStateOf<FeatureGroup?>(null) }
    val beautifySheet = remember { mutableStateOf(false) }
    val centerProfileSheet = remember { mutableStateOf(false) }
    val hideMeSheet = remember { mutableStateOf(false) }
    val liquidGlassSheet = remember { mutableStateOf(false) }
    val homeQuickPanelSheet = remember { mutableStateOf(false) }
    val fakeLocationSheet = remember { mutableStateOf(false) }
    val roundAvatarSheet = remember { mutableStateOf(false) }
    val groupingSheet = remember { mutableStateOf(false) }
    val hideContactsSheet = remember { mutableStateOf(false) }
    val conversationFoldersSheet = remember { mutableStateOf(false) }
    val modifyFriendsCountSheet = remember { mutableStateOf(false) }
    val noticeSheet = remember { mutableStateOf(false) }
    var returnToGroupAfterFakeLocation by remember { mutableStateOf(false) }
    var returnToGroupAfterNotice by remember { mutableStateOf(false) }
    LaunchedEffect(openFakeLocation) {
        if (openFakeLocation) {
            fakeLocationSheet.value = true
            onOpenFakeLocationHandled()
        }
    }
    var featureQuery by remember { mutableStateOf("") }
    val categories = remember { featureCategories() }
    val searchResults = remember(featureQuery, context) {
        if (featureQuery.isBlank()) emptyList() else searchFeatureSpecs(featureQuery, context)
    }
    CouiPageList(padding) {
        item {
            CouiTextField(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                value = featureQuery,
                onValueChange = { featureQuery = it },
                title = stringResource(R.string.feature_search_hint),
            )
        }
        if (featureQuery.isNotBlank()) {
            if (searchResults.isEmpty()) {
                item {
                    Group {
                        Item(title = { CouiText(text = stringResource(R.string.feature_search_empty), kind = CouiTextKind.ItemTitle, color = colors.title) })
                    }
                }
            } else {
                item {
                    Group {
                        searchResults.forEachIndexed { index, (spec, category) ->
                            val checked = states[spec.key] ?: spec.default
                            Item(
                                icon = {
                                    Icon(
                                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                                        imageVector = couiFeatureIcon(spec.titleRes),
                                        contentDescription = null,
                                        tint = colors.accent,
                                    )
                                },
                                title = { CouiText(text = stringResource(spec.titleRes), kind = CouiTextKind.ItemTitle, color = colors.title) },
                                summary = {
                                    CouiText(
                                        text = stringResource(featureDescriptionRes(spec)) + " · " + stringResource(category.titleRes),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    Switch(
                                        modifier = Modifier.padding(start = 16.dp),
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                        dark = CouiTheme.isDark,
                                    )
                                },
                                onClick = { setFeature(spec, !checked) },
                            )
                            if (index != searchResults.lastIndex) Divider()
                        }
                    }
                }
            }
        } else {
            item {
                Group(title = stringResource(R.string.section_more_settings)) {
                    categories.forEachIndexed { index, category ->
                        Item(
                            icon = {
                                Icon(
                                    modifier = Modifier.size(CouiPageDefaults.iconSize),
                                    imageVector = couiGroupIcon(category.titleRes),
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            },
                            title = {
                                CouiText(
                                    text = stringResource(category.titleRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            },
                            trailing = { CouiChevron() },
                            onClick = {
                                when (category.id) {
                                    CATEGORY_CHAT -> onOpenChat()
                                    CATEGORY_BEAUTIFY -> beautifySheet.value = true
                                    else -> {
                                        val groupSpec = when (category.id) {
                                            CATEGORY_RECALL -> FeatureGroup(category.titleRes, category.icon, category.features)
                                            CATEGORY_CONTACTS -> groups.firstOrNull { it.titleRes == R.string.section_contacts }
                                            CATEGORY_MOMENTS -> groups.firstOrNull { it.titleRes == R.string.section_moments }
                                            CATEGORY_OTHER -> groups.firstOrNull { it.titleRes == R.string.section_other }
                                            else -> null
                                        }
                                        if (groupSpec != null) {
                                            activeGroup = groupSpec
                                            groupSheet.value = true
                                        }
                                    }
                                }
                            },
                        )
                        if (index != categories.lastIndex) Divider()
                    }
                }
            }
        }
    }

    BottomSheet(
        visible = groupSheet,
        titleContent = {
            activeGroup?.let { group ->
                CouiText(
                    text = stringResource(group.titleRes),
                    kind = CouiTextKind.SheetTitle,
                )
            }
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { groupSheet.value = false },
        ),
        onDismissRequest = { groupSheet.value = false },
    ) {
        val group = activeGroup
        if (group != null) {
            Group {
                if (group.titleRes == R.string.section_contacts) {
                    group.features.forEachIndexed { index, spec ->
                        val checked = states[spec.key] ?: spec.default
                        val isGroupingRow = spec.key == Prefs.GROUPING_ENABLED ||
                            spec.key == Prefs.CONVERSATION_AGGREGATION_ENABLED
                        val isModifyCountRow = spec.key == Prefs.MODIFY_FRIENDS_COUNT_ENABLED
                        if (isGroupingRow || isModifyCountRow) {
                            val summaryRes = when (spec.key) {
                                Prefs.CONVERSATION_AGGREGATION_ENABLED -> R.string.conversation_aggregation_summary
                                Prefs.GROUPING_ENABLED -> R.string.feature_grouping_summary
                                else -> null
                            }
                            Item(
                                icon = {
                                    Icon(
                                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                                        imageVector = couiFeatureIcon(spec.titleRes),
                                        contentDescription = null,
                                        tint = colors.accent,
                                    )
                                },
                                title = {
                                    CouiText(
                                        text = stringResource(spec.titleRes),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = summaryRes?.let {
                                    {
                                        CouiText(
                                            text = stringResource(it),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    }
                                },
                                trailing = {
                                    Switch(
                                        modifier = Modifier.padding(start = 16.dp),
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                        dark = CouiTheme.isDark,
                                    )
                                },
                                onClick = {
                                    groupSheet.value = false
                                    when (spec.key) {
                                        Prefs.CONVERSATION_AGGREGATION_ENABLED -> conversationFoldersSheet.value = true
                                        Prefs.GROUPING_ENABLED -> groupingSheet.value = true
                                        Prefs.MODIFY_FRIENDS_COUNT_ENABLED -> modifyFriendsCountSheet.value = true
                                    }
                                },
                            )
                        } else {
                            CouiFeatureSwitchRow(
                                spec = spec,
                                checked = checked,
                                onCheckedChange = { setFeature(spec, it) },
                            )
                        }
                        if (index != group.features.lastIndex) {
                            Divider()
                        }
                    }
                } else {
                    group.features.forEachIndexed { index, spec ->
                        val checked = states[spec.key] ?: spec.default
                        if (spec.key == Prefs.NOTICE_ENABLED) {
                            Item(
                                icon = {
                                    Icon(
                                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                                        imageVector = couiFeatureIcon(spec.titleRes),
                                        contentDescription = null,
                                        tint = colors.accent,
                                    )
                                },
                                title = {
                                    CouiText(
                                        text = stringResource(spec.titleRes),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = stringResource(R.string.notice_row_summary),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    Switch(
                                        modifier = Modifier.padding(start = 16.dp),
                                        checked = checked,
                                        onCheckedChange = { setFeature(spec, it) },
                                        dark = CouiTheme.isDark,
                                    )
                                },
                                onClick = {
                                    returnToGroupAfterNotice = true
                                    groupSheet.value = false
                                    noticeSheet.value = true
                                },
                            )
                        } else if (spec.key == Prefs.HIDE_CONTACTS_MANAGE) {
                            val count = prefs.getStringSet(Prefs.HIDDEN_CONTACTS, emptySet())?.size ?: 0
                            Item(
                                icon = {
                                    Icon(
                                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                                        imageVector = couiFeatureIcon(spec.titleRes),
                                        contentDescription = null,
                                        tint = colors.accent,
                                    )
                                },
                                title = {
                                    CouiText(
                                        text = stringResource(spec.titleRes),
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = stringResource(R.string.hide_contacts_saved_count, count),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = { CouiChevron() },
                                onClick = {
                                    groupSheet.value = false
                                    hideContactsSheet.value = true
                                },
                            )
                        } else {
                            val summaryRes = hideContactsSummaryRes(spec.key)
                            if (summaryRes != null) {
                                Item(
                                    icon = {
                                        Icon(
                                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                                            imageVector = couiFeatureIcon(spec.titleRes),
                                            contentDescription = null,
                                            tint = colors.accent,
                                        )
                                    },
                                    title = {
                                        CouiText(
                                            text = stringResource(spec.titleRes),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.title,
                                        )
                                    },
                                    summary = {
                                        CouiText(
                                            text = stringResource(summaryRes),
                                            kind = CouiTextKind.ItemSummary,
                                            color = colors.summary,
                                        )
                                    },
                                    trailing = {
                                        Switch(
                                            modifier = Modifier.padding(start = 16.dp),
                                            checked = checked,
                                            onCheckedChange = { setFeature(spec, it) },
                                            dark = CouiTheme.isDark,
                                        )
                                    },
                                    onClick = { setFeature(spec, !checked) },
                                )
                            } else {
                                CouiFeatureSwitchRow(
                                    spec = spec,
                                    checked = checked,
                                    onCheckedChange = { setFeature(spec, it) },
                                )
                            }
                        }
                        if (index != group.features.lastIndex) {
                            Divider()
                        }
                    }
                }
                if (group.titleRes == R.string.section_other) {
                    Divider()
                    Item(
                        icon = {
                            Icon(
                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                                imageVector = CouiIcons.Filled.ShieldCheck,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        },
                        title = {
                            CouiText(
                                text = stringResource(R.string.feature_hide_contacts),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        },
                        summary = {
                            CouiText(
                                text = stringResource(R.string.feature_hide_contacts_entry_summary),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        },
                        trailing = { CouiChevron() },
                        onClick = {
                            activeGroup = FeatureGroup(
                                R.string.section_secret_friends,
                                secretFriendsIcon,
                                secretFriendsFeatures(),
                            )
                        },
                    )
                    Divider()
                    Item(
                        icon = {
                            Icon(
                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                                imageVector = CouiIcons.Filled.Location,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        },
                        title = {
                            CouiText(
                                text = stringResource(R.string.feature_fake_location),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        },
                        summary = {
                            CouiText(
                                text = stringResource(R.string.message_time_row_summary),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        },
                        trailing = { CouiChevron() },
                        onClick = {
                            returnToGroupAfterFakeLocation = true
                            groupSheet.value = false
                            fakeLocationSheet.value = true
                        },
                    )
                }
            }
        }
    }

    var glassEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false))
    }
    var homePanelEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, false))
    }
    var centerEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.CENTER_PROFILE_CARD_ENABLED, false))
    }
    var hideMeEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.HIDE_ME_TAB_ENABLED, false))
    }
    var roundAvatarEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false))
    }
    LaunchedEffect(beautifySheet.value) {
        if (beautifySheet.value) {
            glassEnabled = prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false)
            homePanelEnabled = prefs.getBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, false)
            centerEnabled = prefs.getBoolean(Prefs.CENTER_PROFILE_CARD_ENABLED, false)
            hideMeEnabled = prefs.getBoolean(Prefs.HIDE_ME_TAB_ENABLED, false)
            roundAvatarEnabled = prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false)
        }
    }
    BottomSheet(
        visible = beautifySheet,
        titleContent = {
            CouiText(text = stringResource(R.string.section_beautify), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { beautifySheet.value = false },
        ),
        onDismissRequest = { beautifySheet.value = false },
    ) {
        Group {
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.GridSliders,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.feature_liquid_glass),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.message_time_row_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    Switch(
                        modifier = Modifier.padding(start = 16.dp),
                        checked = glassEnabled,
                        onCheckedChange = {
                            glassEnabled = it
                            prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, it).apply()
                        },
                        dark = CouiTheme.isDark,
                    )
                },
                onClick = {
                    beautifySheet.value = false
                    liquidGlassSheet.value = true
                },
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.UserCircle,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.feature_center_profile_card),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.message_time_row_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    Switch(
                        modifier = Modifier.padding(start = 16.dp),
                        checked = centerEnabled,
                        onCheckedChange = {
                            centerEnabled = it
                            prefs.edit().putBoolean(Prefs.CENTER_PROFILE_CARD_ENABLED, it).apply()
                        },
                        dark = CouiTheme.isDark,
                    )
                },
                onClick = {
                    beautifySheet.value = false
                    centerProfileSheet.value = true
                },
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.BookOpen,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.feature_hide_me_tab),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.message_time_row_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    Switch(
                        modifier = Modifier.padding(start = 16.dp),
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
                        dark = CouiTheme.isDark,
                    )
                },
                onClick = {
                    beautifySheet.value = false
                    hideMeSheet.value = true
                },
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.UserCircle,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.feature_round_avatar),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.message_time_row_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    Switch(
                        modifier = Modifier.padding(start = 16.dp),
                        checked = roundAvatarEnabled,
                        onCheckedChange = {
                            roundAvatarEnabled = it
                            prefs.edit().putBoolean(Prefs.ROUND_AVATAR_ENABLED, it).apply()
                        },
                        dark = CouiTheme.isDark,
                    )
                },
                onClick = {
                    beautifySheet.value = false
                    roundAvatarSheet.value = true
                },
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.Grid,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.feature_home_quick_panel),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.home_quick_panel_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = {
                    Switch(
                        modifier = Modifier.padding(start = 16.dp),
                        checked = homePanelEnabled,
                        onCheckedChange = {
                            homePanelEnabled = it
                            prefs.edit().putBoolean(Prefs.HOME_QUICK_PANEL_ENABLED, it).apply()
                        },
                        dark = CouiTheme.isDark,
                    )
                },
                onClick = {
                    beautifySheet.value = false
                    homeQuickPanelSheet.value = true
                },
            )
        }
    }

    CouiLiquidGlassSheet(visible = liquidGlassSheet, onClosed = { beautifySheet.value = true })
    CouiHomeQuickPanelSheet(visible = homeQuickPanelSheet, onClosed = { beautifySheet.value = true })
    CouiCenterProfileSheet(visible = centerProfileSheet, onClosed = { beautifySheet.value = true })
    CouiHideMeSheet(visible = hideMeSheet, onClosed = { beautifySheet.value = true })
    CouiFakeLocationSheet(
        visible = fakeLocationSheet,
        onClosed = {
            if (returnToGroupAfterFakeLocation) {
                returnToGroupAfterFakeLocation = false
                groupSheet.value = true
            }
        },
    )
    CouiNoticeSheet(
        visible = noticeSheet,
        onClosed = {
            if (returnToGroupAfterNotice) {
                returnToGroupAfterNotice = false
                groupSheet.value = true
            }
        },
    )
    CouiRoundAvatarSheet(
        visible = roundAvatarSheet,
        onClosed = { beautifySheet.value = true },
    )
    CouiModifyFriendsCountSheet(visible = modifyFriendsCountSheet)
    CouiGroupingDetailSheet(visible = groupingSheet)
    CouiConversationFoldersSheet(visible = conversationFoldersSheet)
    CouiHideContactsSheet(visible = hideContactsSheet)
}

@Composable
private fun CouiNoticeSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var label by remember { mutableStateOf("") }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            label = prefs.getString(Prefs.NOTICE_LABEL, "").orEmpty()
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.feature_notice), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                prefs.edit().putString(Prefs.NOTICE_LABEL, label.trim()).apply()
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = label,
                onValueChange = { label = it },
                title = stringResource(R.string.notice_custom_label),
            )
            Divider()
            Item(
                title = {
                    CouiText(
                        text = stringResource(R.string.notice_custom_label_hint, Prefs.DEFAULT_LABEL),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CouiButton(
                onClick = { label = "" },
                style = CouiButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
            ) {
                CouiText(
                    text = stringResource(R.string.notice_restore_default),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            CouiButton(
                onClick = {
                    visible.value = false
                    onClosed()
                },
                style = CouiButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
            ) {
                CouiText(
                    text = stringResource(R.string.message_time_cancel),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CouiFakeLocationSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var enabled by remember { mutableStateOf(false) }
    var latitude by remember { mutableStateOf(Prefs.DEFAULT_FAKE_LOCATION_LAT) }
    var longitude by remember { mutableStateOf(Prefs.DEFAULT_FAKE_LOCATION_LNG) }
    var latText by remember { mutableStateOf("") }
    var lngText by remember { mutableStateOf("") }
    var randomEnabled by remember { mutableStateOf(false) }
    var radiusText by remember { mutableStateOf("100") }
    var intervalText by remember { mutableStateOf("30") }
    var showOsmPicker by remember { mutableStateOf(false) }

    LaunchedEffect(visible.value) {
        if (visible.value) {
            val settings = loadFakeLocationSettings(prefs)
            enabled = settings.enabled
            latitude = settings.latitude
            longitude = settings.longitude
            latText = formatFakeCoordinate(settings.latitude)
            lngText = formatFakeCoordinate(settings.longitude)
            randomEnabled = settings.randomEnabled
            radiusText = settings.randomRadiusM.toString()
            intervalText = settings.randomIntervalSec.toString()
        }
    }

    fun updateCoordinates(lat: Float, lng: Float) {
        latitude = lat
        longitude = lng
        latText = formatFakeCoordinate(lat)
        lngText = formatFakeCoordinate(lng)
        saveFakeLocationCoordinates(prefs, lat, lng)
        Toast.makeText(context, R.string.fake_location_selected, Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(visible.value) {
        if (!visible.value) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val result = uiReadFakeLocationResult(intent) ?: return
                updateCoordinates(result.first, result.second)
            }
        }
        uiRegisterFakeLocationResultReceiver(context, receiver)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.feature_fake_location), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = {
                saveFakeLocationEnabled(prefs, enabled)
                saveFakeLocationRandom(
                    prefs, randomEnabled,
                    radiusText.trim().toIntOrNull()?.coerceIn(10, 2000) ?: 100,
                    intervalText.trim().toIntOrNull()?.coerceIn(1, 3600) ?: 30,
                )
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.fake_location_enabled),
                summary = stringResource(R.string.fake_location_enabled_summary),
                icon = CouiIcons.Filled.Location,
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    saveFakeLocationEnabled(prefs, it)
                },
            )
        }
        Group(title = stringResource(R.string.fake_location_current)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = latText,
                onValueChange = { latText = it },
                title = stringResource(R.string.fake_location_latitude),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = lngText,
                onValueChange = { lngText = it },
                title = stringResource(R.string.fake_location_longitude),
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.Location,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.fake_location_apply),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                trailing = { CouiChevron() },
                onClick = {
                    val parsed = parseFakeCoordinatePair(latText, lngText)
                    if (parsed == null) {
                        Toast.makeText(context, R.string.fake_location_invalid, Toast.LENGTH_SHORT).show()
                    } else {
                        updateCoordinates(parsed.first, parsed.second)
                    }
                },
            )
        }
        Group(title = stringResource(R.string.fake_location_random_title)) {
            CouiSwitchRow(
                title = stringResource(R.string.fake_location_random_enabled),
                summary = stringResource(R.string.fake_location_random_enabled_summary),
                icon = CouiIcons.Filled.Location,
                checked = randomEnabled,
                onCheckedChange = {
                    randomEnabled = it
                    if (it && !enabled) {
                        enabled = true
                        saveFakeLocationEnabled(prefs, true)
                    }
                    saveFakeLocationRandom(
                        prefs, it,
                        radiusText.trim().toIntOrNull()?.coerceIn(10, 2000) ?: 100,
                        intervalText.trim().toIntOrNull()?.coerceIn(1, 3600) ?: 30,
                    )
                },
            )
            Divider()
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = radiusText,
                onValueChange = {
                    radiusText = it
                    val v = it.trim().toIntOrNull()
                    if (v != null && v in 10..2000) {
                        saveFakeLocationRandom(
                            prefs, randomEnabled, v,
                            intervalText.trim().toIntOrNull()?.coerceIn(1, 3600) ?: 30,
                        )
                    }
                },
                title = stringResource(R.string.fake_location_random_radius),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = intervalText,
                onValueChange = {
                    intervalText = it
                    val v = it.trim().toIntOrNull()
                    if (v != null && v in 1..3600) {
                        saveFakeLocationRandom(
                            prefs, randomEnabled,
                            radiusText.trim().toIntOrNull()?.coerceIn(10, 2000) ?: 100,
                            v,
                        )
                    }
                },
                title = stringResource(R.string.fake_location_random_interval),
            )
        }
        Group(title = stringResource(R.string.fake_location_pick_title)) {
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.Send,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.fake_location_pick_wechat),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.fake_location_wechat_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = { CouiChevron() },
                onClick = { uiLaunchWechatLocationPicker(context) },
            )
            Divider()
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.Photo,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.fake_location_pick_osm),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.fake_location_osm_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
                trailing = { CouiChevron() },
                onClick = { showOsmPicker = true },
            )
        }
        Spacer(Modifier.size(12.dp))
    }

    if (visible.value && showOsmPicker) {
        FakeLocationOsmPickerDialog(
            initialLatitude = latitude.toDouble(),
            initialLongitude = longitude.toDouble(),
            onDismiss = { showOsmPicker = false },
            onLocationSelected = { lat, lng ->
                showOsmPicker = false
                updateCoordinates(lat.toFloat(), lng.toFloat())
            },
        )
    }
}

@Composable
private fun CouiRoundAvatarSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var enabled by remember { mutableStateOf(false) }
    var radius by remember { mutableStateOf(Prefs.DEFAULT_ROUND_AVATAR_RADIUS) }

    LaunchedEffect(visible.value) {
        if (visible.value) {
            enabled = prefs.getBoolean(Prefs.ROUND_AVATAR_ENABLED, false)
            radius = prefs.getFloat(Prefs.ROUND_AVATAR_RADIUS, Prefs.DEFAULT_ROUND_AVATAR_RADIUS)
                .coerceIn(0.1f, 0.5f)
        }
    }

    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.feature_round_avatar), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = {
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.round_avatar_enabled),
                summary = stringResource(R.string.round_avatar_enabled_summary),
                icon = CouiIcons.Filled.UserCircle,
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    prefs.edit().putBoolean(Prefs.ROUND_AVATAR_ENABLED, it).apply()
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.round_avatar_radius_section)) {
            CouiGlassSlider(
                label = stringResource(R.string.round_avatar_radius),
                summary = stringResource(R.string.round_avatar_radius_summary),
                value = radius,
                valueText = formatGlassPercent(radius),
                range = 0.1f..0.5f,
                onChange = {
                    radius = it
                    prefs.edit().putFloat(Prefs.ROUND_AVATAR_RADIUS, it).apply()
                },
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CouiFeatureSwitchRow(
    spec: FeatureSpec,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    CouiSwitchRow(
        title = stringResource(spec.titleRes),
        icon = couiFeatureIcon(spec.titleRes),
        checked = checked,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
internal fun CouiSwitchRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingDescription: String? = null,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val interactive = enabled && !loading
    Item(
        modifier = modifier
            .couiButtonFeedback(dark, source, interactive, list = true)
            .toggleable(checked, source, null, interactive, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        icon = {
            Icon(
                modifier = Modifier.size(CouiPageDefaults.iconSize),
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) colors.accent else colors.disabled,
            )
        },
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.disabled,
            )
        },
        summary = summary?.let {
            {
                CouiText(
                    text = it,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.summary else colors.disabled,
                )
            }
        },
        enabled = enabled,
        trailing = {
            Switch(
                modifier = Modifier.padding(start = 16.dp),
                checked = checked,
                onCheckedChange = null,
                dark = dark,
                enabled = enabled,
                interactionSource = source,
                onDragCheckedChange = onCheckedChange,
                loading = loading,
                loadingDescription = loadingDescription,
            )
        },
    )
}

@Composable
internal fun CouiChevron() {
    val dark = CouiTheme.isDark
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = CouiIcons.Filled.Next,
        contentDescription = null,
        tint = if (dark) androidx.compose.ui.graphics.Color(0x66FFFFFF)
        else androidx.compose.ui.graphics.Color(0x66000000),
    )
}

@Composable
private fun couiFeatureIcon(titleRes: Int): ImageVector = when (titleRes) {
    R.string.feature_recall_master -> CouiIcons.Filled.ShieldCheck
    R.string.feature_notice -> CouiIcons.Filled.Bell
    R.string.feature_outgoing -> CouiIcons.Filled.Send
    R.string.feature_moments -> CouiIcons.Filled.Photo
    R.string.feature_moments_ads -> CouiIcons.Filled.Close
    R.string.feature_moments_original -> CouiIcons.Filled.Photo
    R.string.feature_moments_fake_likes -> CouiIcons.Filled.Favorite
    R.string.feature_moments_comments -> CouiIcons.Filled.BookOpen
    R.string.feature_liquid_glass -> CouiIcons.Filled.GridSliders
    R.string.feature_biz_message_list -> CouiIcons.Filled.BookOpen
    R.string.feature_voice_forward -> CouiIcons.Filled.Send
    R.string.feature_auto_raw_image -> CouiIcons.Filled.Photo
    R.string.feature_auto_view_original -> CouiIcons.Filled.Photo
    R.string.feature_force_notify_unlimited -> CouiIcons.Filled.Bell
    R.string.feature_message_time -> CouiIcons.Filled.Bell
    R.string.feature_swipe_ops -> CouiIcons.Filled.Send
    R.string.feature_forward_messages -> CouiIcons.Filled.Send
    R.string.feature_auto_speech_to_text -> CouiIcons.Filled.BookOpen
    R.string.feature_disable_typing_status_uploading -> CouiIcons.Filled.ShieldCheck
    R.string.feature_redirect_download_path -> CouiIcons.Filled.BookOpen
    R.string.feature_wx_id -> CouiIcons.Filled.UserCircle
    R.string.feature_friend_added_time -> CouiIcons.Filled.Certificate
    R.string.feature_custom_avatar -> CouiIcons.Filled.UserCircle
    R.string.feature_modify_friends_count -> CouiIcons.Filled.Users
    R.string.feature_home_quick_panel -> CouiIcons.Filled.Grid
    R.string.feature_center_profile_card -> CouiIcons.Filled.UserCircle
    R.string.feature_hide_me_tab -> CouiIcons.Filled.BookOpen
    R.string.feature_grouping -> CouiIcons.Filled.ListFilter
    R.string.feature_group_unread -> CouiIcons.Filled.Bell
    R.string.feature_group_official -> CouiIcons.Filled.Users
    R.string.feature_disable_pat -> CouiIcons.Filled.ShieldUser
    R.string.feature_remove_official_account_ads -> CouiIcons.Filled.BookOpen
    R.string.feature_remove_article_ads -> CouiIcons.Filled.Close
    R.string.feature_disable_host_hot_updates -> CouiIcons.Filled.Close
    R.string.feature_conversation_aggregation -> CouiIcons.Filled.ListFilter
    R.string.feature_conversation_add_to_folder -> CouiIcons.Filled.Send
    else -> CouiIcons.Filled.Info
}

@Composable
private fun couiGroupIcon(titleRes: Int): ImageVector = when (titleRes) {
    R.string.section_contacts -> CouiIcons.Filled.Users
    R.string.section_advanced -> CouiIcons.Filled.ShieldCheck
    R.string.section_moments -> CouiIcons.Filled.Photo
    R.string.section_beautify -> CouiIcons.Filled.GridSliders
    R.string.section_grouping -> CouiIcons.Filled.ListFilter
    R.string.section_other -> CouiIcons.Filled.Grid
    R.string.section_secret_friends -> CouiIcons.Filled.ShieldCheck
    else -> CouiIcons.Filled.Info
}

@Composable
private fun CouiModifyFriendsCountSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var countText by remember { mutableStateOf("") }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            countText = prefs.getInt(Prefs.MODIFY_FRIENDS_COUNT, Prefs.DEFAULT_MODIFY_FRIENDS_COUNT).toString()
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.feature_modify_friends_count),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                val value = countText.toIntOrNull() ?: 0
                prefs.edit()
                    .putInt(Prefs.MODIFY_FRIENDS_COUNT, value.coerceIn(0, 9_999_999))
                    .apply()
                visible.value = false
            },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        Group {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = countText,
                onValueChange = { input -> countText = input.filter { it.isDigit() }.take(7) },
                title = stringResource(R.string.modify_friends_count_hint),
            )
        }
    }
}

private fun hideContactsSummaryRes(key: String): Int? = when (key) {
    Prefs.HIDE_CONTACTS_ENABLED -> R.string.hide_contacts_master_summary
    Prefs.HIDE_CONTACTS_SURFACE_CONVERSATIONS -> R.string.hide_contacts_surface_conversations_summary
    Prefs.HIDE_CONTACTS_SURFACE_CONTACTS -> R.string.hide_contacts_surface_contacts_summary
    Prefs.HIDE_CONTACTS_SURFACE_GROUP_MEMBERS -> R.string.hide_contacts_surface_group_members_summary
    Prefs.HIDE_CONTACTS_SURFACE_FAVORITES -> R.string.hide_contacts_surface_favorites_summary
    Prefs.HIDE_CONTACTS_SURFACE_SEARCH -> R.string.hide_contacts_surface_search_summary
    Prefs.HIDE_CONTACTS_SURFACE_MOMENTS -> R.string.hide_contacts_surface_moments_summary
    Prefs.HIDE_CONTACTS_SURFACE_MOMENTS_INLINE -> R.string.hide_contacts_surface_moments_inline_summary
    Prefs.HIDE_CONTACTS_SURFACE_NEW_FRIENDS -> R.string.hide_contacts_surface_new_friends_summary
    Prefs.HIDE_CONTACTS_SURFACE_UNREAD -> R.string.hide_contacts_surface_unread_summary
    Prefs.HIDE_CONTACTS_SURFACE_BLOCK_CHAT -> R.string.hide_contacts_surface_block_chat_summary
    Prefs.HIDE_CONTACTS_SURFACE_BLOCK_PROFILE -> R.string.hide_contacts_surface_block_profile_summary
    Prefs.HIDE_CONTACTS_TRIPLE_CLICK_TITLE -> R.string.hide_contacts_triple_click_summary
    else -> null
}

@Composable
private fun CouiHideContactsSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var requestNonce by remember { mutableIntStateOf(0) }

    fun persist(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(Prefs.HIDDEN_CONTACTS, next).apply()
    }

    DisposableEffect(visible.value, requestNonce) {
        if (!visible.value) return@DisposableEffect onDispose {}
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

    LaunchedEffect(visible.value) {
        if (visible.value) {
            selected = prefs.getStringSet(Prefs.HIDDEN_CONTACTS, emptySet())?.toSet() ?: emptySet()
            query = ""
            requestNonce++
        }
    }

    val filtered = remember(query, contacts, selected) {
        val matched = if (query.isBlank()) contacts
        else contacts.filter {
            it.display.contains(query, ignoreCase = true) || it.username.contains(query, ignoreCase = true)
        }
        sortedContactList(matched, selected)
    }

    BottomSheet(
        visible = visible,
        sheetHeight = 640.dp,
        scrollableContent = false,
        titleContent = {
            CouiText(text = stringResource(R.string.hide_contacts_selector_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { visible.value = false },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Group {
                CouiTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.avatar_search),
                    leading = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = CouiPageDefaults.horizontalMargin)
                    .clip(CouiPageDefaults.shape)
                    .background(colors.card),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    overscrollEffect = rememberCouiOverscrollEffect(),
                ) {
                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.avatar_no_contacts),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                    } else {
                        items(filtered, key = { it.username }) { contact ->
                            val checked = contact.username in selected
                            Item(
                                title = {
                                    CouiText(
                                        text = contact.display,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = contact.username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    Switch(
                                        modifier = Modifier.padding(start = 16.dp),
                                        checked = checked,
                                        onCheckedChange = { next ->
                                            persist(if (next) selected + contact.username else selected - contact.username)
                                        },
                                        dark = CouiTheme.isDark,
                                    )
                                },
                                onClick = {
                                    persist(if (checked) selected - contact.username else selected + contact.username)
                                },
                            )
                            Divider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiAvatarSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var avatars by remember { mutableStateOf(uiReadAvatarMap(prefs)) }
    var names by remember { mutableStateOf(uiReadAvatarNames(prefs)) }
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var requestNonce by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<AvatarContact?>(null) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = pending
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val base64 = withContext(Dispatchers.IO) { uiEncodeAvatar(context, uri) }
            if (base64.isNullOrBlank()) {
                Log.e("ShanhaiAvatar", "encode failed, uri=$uri")
                Toast.makeText(context, R.string.avatar_encode_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            withContext(Dispatchers.IO) {
                uiSaveCustomAvatar(context, target.username, target.display, base64)
            }
            Log.i("ShanhaiAvatar", "avatar saved for ${target.username}, base64=${base64.length}")
            avatars = uiReadAvatarMap(prefs)
            names = uiReadAvatarNames(prefs)
            Toast.makeText(context, R.string.avatar_saved, Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(visible.value, requestNonce) {
        if (!visible.value) return@DisposableEffect onDispose {}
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

    LaunchedEffect(visible.value) {
        if (visible.value) {
            avatars = uiReadAvatarMap(prefs)
            names = uiReadAvatarNames(prefs)
            query = ""
            requestNonce++
        }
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

    BottomSheet(
        visible = visible,
        sheetHeight = 640.dp,
        scrollableContent = false,
        titleContent = {
            CouiText(text = stringResource(R.string.avatar_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = {
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        val colors = CouiPageDefaults.themeColors()
        Column(modifier = Modifier.fillMaxSize()) {
            Group {
                CouiTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.avatar_search),
                    leading = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = CouiPageDefaults.horizontalMargin)
                    .clip(CouiPageDefaults.shape)
                    .background(colors.card),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    overscrollEffect = rememberCouiOverscrollEffect(),
                ) {
                    if (avatars.isNotEmpty()) {
                        items(avatars.keys.toList(), key = { "configured-$it" }) { username ->
                            Item(
                                title = {
                                    CouiText(
                                        text = names[username] ?: username,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    CouiButton(
                                        onClick = {
                                            uiRemoveCustomAvatar(context, username)
                                            avatars = uiReadAvatarMap(prefs)
                                            names = uiReadAvatarNames(prefs)
                                        },
                                        style = CouiButtonStyle.Transparent,
                                    ) {
                                        CouiText(
                                            text = stringResource(R.string.avatar_clear),
                                            kind = CouiTextKind.ItemTitle,
                                            color = colors.accent,
                                        )
                                    }
                                },
                            )
                            Divider()
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.avatar_no_contacts),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                        item(key = "retry") {
                            CouiButton(
                                onClick = { requestNonce++ },
                                style = CouiButtonStyle.Secondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                CouiText(
                                    text = stringResource(R.string.avatar_retry),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.accent,
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { "contact-${it.username}" }) { contact ->
                            Item(
                                title = {
                                    CouiText(
                                        text = contact.display,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = contact.username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    if (avatars.containsKey(contact.username)) {
                                        CouiText(
                                            text = stringResource(R.string.avatar_set),
                                            kind = CouiTextKind.ItemValue,
                                            color = colors.accent,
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
                            Divider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CouiAboutPage(
    padding: PaddingValues,
    uiStyle: UiStyle,
    onStyleSelected: (UiStyle) -> Unit,
    onOpenUpdateSettings: () -> Unit,
) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = rememberCouiDialogMaterial()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showEasterDialog by remember { mutableStateOf(false) }
    var showAboutStayDialog by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val status = uiReadModuleStatus(context)
    fun onWordmarkTap() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastTap > 1200L) taps = 0
        taps++
        lastTap = now
        if (taps >= 3) {
            taps = 0
            showEasterDialog = true
        }
    }
    CouiPageList(padding) {
        item {
            CouiButton(
                onClick = ::onWordmarkTap,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(120.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CouiText(text = "Stay", kind = CouiTextKind.SheetTitle, color = colors.title)
                    CouiText(text = stringResource(R.string.about_wordmark_slogan), kind = CouiTextKind.ItemSummary, color = colors.summary)
                    CouiText(text = UpdateCenter.currentVersionName(context), kind = CouiTextKind.ItemSummary, color = colors.summary)
                }
            }
        }
        item {
            Group {
                Item(
                    icon = { Icon(modifier = Modifier.size(CouiPageDefaults.iconSize), imageVector = CouiIcons.Outlined.DarkLight, contentDescription = null, tint = colors.accent) },
                    title = { CouiText(text = stringResource(R.string.theme_title), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = uiStyle.displayName, kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = { showThemeDialog = true },
                )
                Divider()
                Item(
                    icon = { Icon(modifier = Modifier.size(CouiPageDefaults.iconSize), imageVector = CouiIcons.Outlined.Info, contentDescription = null, tint = colors.accent) },
                    title = { CouiText(text = stringResource(R.string.log_title), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = stringResource(R.string.about_log_desc), kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = { LogExport.startCaptureAndOpenWeChat(context) },
                )
                Divider()
                Item(
                    icon = { Icon(modifier = Modifier.size(CouiPageDefaults.iconSize), imageVector = CouiIcons.Filled.SettingDetail, contentDescription = null, tint = colors.accent) },
                    title = { CouiText(text = stringResource(R.string.update_settings_title), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = stringResource(R.string.about_update_desc), kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = onOpenUpdateSettings,
                )
                Divider()
                Item(
                    icon = { Icon(modifier = Modifier.size(CouiPageDefaults.iconSize), imageVector = CouiIcons.Filled.Info, contentDescription = null, tint = colors.accent) },
                    title = { CouiText(text = stringResource(R.string.about_stay_title), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = stringResource(R.string.about_stay_desc), kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = { showAboutStayDialog = true },
                )
            }
        }
        item { CouiText(text = "致谢", kind = CouiTextKind.ItemSummary, color = colors.summary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        item {
            val credits = listOf(
                Triple("Stay", "GPL-3.0 · WeChat, Beyond the Ordinary", "https://github.com/diyiqiuye/Stay"),
                Triple("Glasmio", "Liquid Glass UI 框架", "https://github.com/NEORUAA/Glasmio"),
                Triple("Miuix", "Compose Miuix 组件库", "https://github.com/compose-miuix-ui/miuix"),
            )
            androidx.compose.foundation.lazy.LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                items(credits, key = { it.first }) { (name, desc, url) ->
                    CouiButton(
                        onClick = { UrlOpener.open(context, url) },
                        modifier = Modifier.width(200.dp).height(96.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CouiText(text = name, kind = CouiTextKind.ItemTitle, color = colors.title)
                            CouiText(text = desc, kind = CouiTextKind.ItemSummary, color = colors.summary, maxLines = 2)
                        }
                    }
                }
            }
        }
    }

    SingleChoiceDialog(
        visible = showThemeDialog,
        title = stringResource(R.string.theme_title),
        items = UiStyle.entries.map { CouiSingleChoiceItem(it.storageValue, it.displayName) },
        selectedValue = uiStyle.storageValue,
        onItemSelected = { value ->
            showThemeDialog = false
            val style = UiStyle.fromStored(value)
            if (style != uiStyle) onStyleSelected(style)
        },
        onDismissRequest = { showThemeDialog = false },
        backdrop = windowBackdrop,
        material = dialogMaterial,
    )
    Dialog(
        visible = showEasterDialog,
        onDismissRequest = { showEasterDialog = false },
        title = stringResource(R.string.about_easter_title),
        confirmAction = CouiDialogAction(stringResource(R.string.dialog_done), { showEasterDialog = false }),
        backdrop = windowBackdrop,
        material = dialogMaterial,
    ) {
        Column {
            listOf(
                stringResource(R.string.label_module_version) to status.moduleVersion,
                stringResource(R.string.label_wechat_version) to status.wechatVersion,
                stringResource(R.string.label_activation_time) to (status.activatedAt ?: stringResource(R.string.value_unknown)),
                stringResource(R.string.theme_title) to uiStyle.displayName,
                "系统指纹" to Build.FINGERPRINT,
                stringResource(R.string.about_easter_note) to "Glasmio 0.1.7",
            ).forEachIndexed { index, (label, value) ->
                Item(
                    title = { CouiText(text = label, kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = value, kind = CouiTextKind.ItemSummary, color = colors.summary) },
                )
                if (index != 5) Divider()
            }
        }
    }
    Dialog(
        visible = showAboutStayDialog,
        onDismissRequest = { showAboutStayDialog = false },
        title = stringResource(R.string.about_stay_title),
        confirmAction = CouiDialogAction(stringResource(R.string.dialog_done), { showAboutStayDialog = false }),
        backdrop = windowBackdrop,
        material = dialogMaterial,
    ) {
        Column {
            listOf(
                stringResource(R.string.about_stay_join_group) to "https://t.me/QiuYestay",
                stringResource(R.string.about_stay_project_title) to "https://github.com/diyiqiuye/Stay",
                stringResource(R.string.about_stay_license) to "https://www.gnu.org/licenses/gpl-3.0.html",
            ).forEachIndexed { index, (label, url) ->
                Item(
                    title = { CouiText(text = label, kind = CouiTextKind.ItemTitle, color = colors.title) },
                    trailing = { CouiChevron() },
                    onClick = { UrlOpener.open(context, url) },
                )
                if (index != 2) Divider()
            }
        }
    }
}


@Composable
private fun CouiGlassSlider(
    label: String,
    summary: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val colors = CouiPageDefaults.themeColors()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CouiText(
                    text = label,
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
                CouiText(
                    text = summary,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
            Spacer(Modifier.width(12.dp))
            CouiText(
                text = valueText,
                kind = CouiTextKind.ItemSummary,
                color = colors.accent,
            )
        }
        Spacer(Modifier.height(4.dp))
        CouiSlider(
            modifier = Modifier.fillMaxWidth(),
            value = value,
            onValueChange = onChange,
            valueRange = range,
        )
    }
}

@Composable
private fun CouiHomeQuickPanelSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var settings by remember { mutableStateOf(HomeQuickPanelSettings()) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            settings = loadHomeQuickPanelSettings(prefs)
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.feature_home_quick_panel),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                saveHomeQuickPanelSettings(prefs, settings)
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.feature_home_quick_panel),
                summary = stringResource(R.string.home_quick_panel_summary),
                icon = CouiIcons.Filled.Grid,
                checked = settings.enabled,
                onCheckedChange = { settings = settings.copy(enabled = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.home_quick_panel_section_cards)) {
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_card_time),
                summary = stringResource(R.string.home_quick_panel_card_time_summary),
                icon = CouiIcons.Filled.Info,
                checked = settings.cardTime,
                onCheckedChange = { settings = settings.copy(cardTime = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_card_wallet),
                summary = stringResource(R.string.home_quick_panel_card_wallet_summary),
                icon = CouiIcons.Filled.Info,
                checked = settings.cardWallet,
                onCheckedChange = { settings = settings.copy(cardWallet = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_card_hitokoto),
                summary = stringResource(R.string.home_quick_panel_card_hitokoto_summary),
                icon = CouiIcons.Filled.Info,
                checked = settings.cardHitokoto,
                onCheckedChange = { settings = settings.copy(cardHitokoto = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.home_quick_panel_section_actions)) {
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_act_mark_read),
                icon = CouiIcons.Filled.BookOpen,
                checked = settings.actMarkRead,
                onCheckedChange = { settings = settings.copy(actMarkRead = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_act_scan),
                icon = CouiIcons.Filled.Info,
                checked = settings.actScan,
                onCheckedChange = { settings = settings.copy(actScan = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_act_pay),
                icon = CouiIcons.Filled.Wallet,
                checked = settings.actPay,
                onCheckedChange = { settings = settings.copy(actPay = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_act_add_friend),
                icon = CouiIcons.Filled.UserCircle,
                checked = settings.actAddFriend,
                onCheckedChange = { settings = settings.copy(actAddFriend = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_act_moments),
                icon = CouiIcons.Filled.Photo,
                checked = settings.actMoments,
                onCheckedChange = { settings = settings.copy(actMoments = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.home_quick_panel_section_gestures)) {
            CouiSwitchRow(
                title = stringResource(R.string.home_quick_panel_long_press_fold),
                summary = stringResource(R.string.home_quick_panel_long_press_fold_summary),
                icon = CouiIcons.Filled.Grid,
                checked = settings.longPressFold,
                onCheckedChange = { settings = settings.copy(longPressFold = it) },
            )
        }
    }
}

@Composable
private fun CouiLiquidGlassSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var settings by remember { mutableStateOf(LiquidGlassSettings()) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            settings = loadLiquidGlassSettings(prefs)
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.feature_liquid_glass),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                saveLiquidGlassSettings(prefs, settings)
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group(title = stringResource(R.string.glass_section_basic)) {
            CouiSwitchRow(
                title = stringResource(R.string.glass_solid_bar),
                summary = stringResource(R.string.glass_solid_bar_summary),
                icon = CouiIcons.Filled.GridSliders,
                checked = settings.solidBar,
                onCheckedChange = { settings = settings.copy(solidBar = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.glass_outline),
                summary = stringResource(R.string.glass_outline_summary),
                icon = CouiIcons.Filled.Info,
                checked = settings.outline,
                onCheckedChange = { settings = settings.copy(outline = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.glass_classic_navigation),
                summary = stringResource(R.string.glass_classic_navigation_summary),
                icon = CouiIcons.Filled.Info,
                checked = settings.classicNavigation,
                onCheckedChange = { settings = settings.copy(classicNavigation = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.glass_section_wechat)) {
            CouiSwitchRow(
                title = stringResource(R.string.glass_wechat_rebuild_menu),
                summary = stringResource(R.string.glass_wechat_rebuild_menu_summary),
                icon = CouiIcons.Filled.GridSliders,
                checked = settings.wechatRebuildMenu,
                onCheckedChange = { settings = settings.copy(wechatRebuildMenu = it) },
            )
            Divider()
            Item(
                title = {
                    CouiText(
                        text = stringResource(R.string.glass_message_menu_title),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.title,
                    )
                },
                summary = {
                    CouiText(
                        text = stringResource(R.string.glass_message_menu_summary),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.glass_section_appearance)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                CouiText(
                    text = stringResource(R.string.glass_theme_mode),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
                Spacer(Modifier.height(8.dp))
                val themeOptions = listOf(
                    LiquidGlassSettings.THEME_SYSTEM to R.string.glass_theme_system,
                    LiquidGlassSettings.THEME_LIGHT to R.string.glass_theme_light,
                    LiquidGlassSettings.THEME_DARK to R.string.glass_theme_dark,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    themeOptions.forEach { (mode, labelRes) ->
                        val selected = settings.themeMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) colors.accent
                                    else colors.summary.copy(alpha = 0.15f)
                                )
                                .clickable { settings = settings.copy(themeMode = mode) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CouiText(
                                text = stringResource(labelRes),
                                kind = CouiTextKind.ItemTitle,
                                color = if (selected) Color.White else colors.title,
                            )
                        }
                    }
                }
            }
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.glass_icon_only),
                summary = stringResource(R.string.glass_icon_only_summary),
                icon = CouiIcons.Filled.GridSliders,
                checked = settings.iconOnly,
                onCheckedChange = { settings = settings.copy(iconOnly = it) },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.glass_selected_accent),
                summary = stringResource(R.string.glass_selected_accent_summary),
                icon = CouiIcons.Filled.Favorite,
                checked = settings.selectedAccent,
                onCheckedChange = { settings = settings.copy(selectedAccent = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_icon_scale),
                summary = stringResource(R.string.glass_icon_scale_summary),
                value = settings.iconScale,
                valueText = formatGlassPercent(settings.iconScale),
                range = 0.8f..1.2f,
                onChange = { settings = settings.copy(iconScale = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_text_size),
                summary = stringResource(R.string.glass_text_size_summary),
                value = settings.textSize,
                valueText = "${formatGlassSp(settings.textSize)} sp",
                range = 9f..14f,
                onChange = { settings = settings.copy(textSize = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.glass_section_size)) {
            CouiGlassSlider(
                label = stringResource(R.string.glass_bar_height),
                summary = stringResource(R.string.glass_bar_height_summary),
                value = settings.barHeight,
                valueText = "${formatGlassInt(settings.barHeight)} dp",
                range = 56f..64f,
                onChange = { settings = settings.copy(barHeight = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_tab_width),
                summary = stringResource(R.string.glass_tab_width_summary),
                value = settings.tabWidth,
                valueText = "${formatGlassInt(settings.tabWidth)} dp",
                range = 64f..92f,
                onChange = { settings = settings.copy(tabWidth = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_bottom_padding),
                summary = stringResource(R.string.glass_bottom_padding_summary),
                value = settings.bottomPadding,
                valueText = "${formatGlassInt(settings.bottomPadding)} dp",
                range = 4f..28f,
                onChange = { settings = settings.copy(bottomPadding = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_full_bar_side_margin),
                summary = stringResource(R.string.glass_full_bar_side_margin_summary),
                value = settings.fullBarSideMarginPercent,
                valueText = formatGlassPercent(settings.fullBarSideMarginPercent / 100f),
                range = 50f..200f,
                onChange = { settings = settings.copy(fullBarSideMarginPercent = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_bottom_bar_margin),
                summary = stringResource(R.string.glass_bottom_bar_margin_summary),
                value = settings.bottomBarMarginPercent,
                valueText = formatGlassPercent(settings.bottomBarMarginPercent / 100f),
                range = 50f..200f,
                onChange = { settings = settings.copy(bottomBarMarginPercent = it) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Group(title = stringResource(R.string.glass_section_effect)) {
            CouiGlassSlider(
                label = stringResource(R.string.glass_blur_radius),
                summary = stringResource(R.string.glass_blur_radius_summary),
                value = settings.blurRadius,
                valueText = formatGlassDecimal(settings.blurRadius),
                range = 0f..16f,
                onChange = { settings = settings.copy(blurRadius = it) },
            )
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.glass_dark_highlight),
                summary = stringResource(R.string.glass_dark_highlight_summary),
                value = settings.darkHighlightStrength,
                valueText = formatGlassPercent(settings.darkHighlightStrength),
                range = 0.5f..1.7f,
                onChange = { settings = settings.copy(darkHighlightStrength = it) },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CouiCenterProfileSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var showName by remember { mutableStateOf(true) }
    var showAlias by remember { mutableStateOf(true) }
    var showSignature by remember { mutableStateOf(true) }
    var nameText by remember { mutableStateOf("") }
    var aliasText by remember { mutableStateOf("") }
    var signatureText by remember { mutableStateOf("") }
    var avatarTopMargin by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_AVATAR_TOP_MARGIN.toString()) }
    var avatarSize by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_AVATAR_SIZE.toString()) }
    var nameTopMargin by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_NAME_TOP_MARGIN.toString()) }
    var aliasTopMargin by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_ALIAS_TOP_MARGIN.toString()) }
    var signatureTopMargin by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN.toString()) }
    var lightBg by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_LIGHT_BG) }
    var darkBg by remember { mutableStateOf(Prefs.DEFAULT_PROFILE_DARK_BG) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            showName = prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_NAME, true)
            showAlias = prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_ALIAS, true)
            showSignature = prefs.getBoolean(Prefs.CENTER_PROFILE_SHOW_SIGNATURE, true)
            nameText = prefs.getString(Prefs.CENTER_PROFILE_NAME_TEXT, "").orEmpty()
            aliasText = prefs.getString(Prefs.CENTER_PROFILE_ALIAS_TEXT, "").orEmpty()
            signatureText = prefs.getString(Prefs.CENTER_PROFILE_SIGNATURE_TEXT, "").orEmpty()
            avatarTopMargin = prefs.getInt(
                Prefs.CENTER_PROFILE_AVATAR_TOP_MARGIN,
                Prefs.DEFAULT_PROFILE_AVATAR_TOP_MARGIN,
            ).toString()
            avatarSize = prefs.getInt(
                Prefs.CENTER_PROFILE_AVATAR_SIZE,
                Prefs.DEFAULT_PROFILE_AVATAR_SIZE,
            ).toString()
            nameTopMargin = prefs.getInt(
                Prefs.CENTER_PROFILE_NAME_TOP_MARGIN,
                Prefs.DEFAULT_PROFILE_NAME_TOP_MARGIN,
            ).toString()
            aliasTopMargin = prefs.getInt(
                Prefs.CENTER_PROFILE_ALIAS_TOP_MARGIN,
                Prefs.DEFAULT_PROFILE_ALIAS_TOP_MARGIN,
            ).toString()
            signatureTopMargin = prefs.getInt(
                Prefs.CENTER_PROFILE_SIGNATURE_TOP_MARGIN,
                Prefs.DEFAULT_PROFILE_SIGNATURE_TOP_MARGIN,
            ).toString()
            lightBg = prefs.getString(Prefs.CENTER_PROFILE_LIGHT_BG, Prefs.DEFAULT_PROFILE_LIGHT_BG)
                ?: Prefs.DEFAULT_PROFILE_LIGHT_BG
            darkBg = prefs.getString(Prefs.CENTER_PROFILE_DARK_BG, Prefs.DEFAULT_PROFILE_DARK_BG)
                ?: Prefs.DEFAULT_PROFILE_DARK_BG
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.center_profile_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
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
                    return@CouiSheetButton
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
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group(title = stringResource(R.string.center_profile_visibility)) {
            CouiSwitchRow(
                title = stringResource(R.string.center_profile_show_name),
                icon = CouiIcons.Filled.UserCircle,
                checked = showName,
                onCheckedChange = { showName = it },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.center_profile_show_alias),
                icon = CouiIcons.Filled.Info,
                checked = showAlias,
                onCheckedChange = { showAlias = it },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.center_profile_show_signature),
                icon = CouiIcons.Filled.Pen,
                checked = showSignature,
                onCheckedChange = { showSignature = it },
            )
        }
        Group(title = stringResource(R.string.center_profile_replacements)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = nameText,
                onValueChange = { nameText = it },
                title = stringResource(R.string.center_profile_custom_name),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = aliasText,
                onValueChange = { aliasText = it },
                title = stringResource(R.string.center_profile_custom_alias),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = signatureText,
                onValueChange = { signatureText = it },
                title = stringResource(R.string.center_profile_custom_signature),
            )
        }
        Group(title = stringResource(R.string.center_profile_layout)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = avatarTopMargin,
                onValueChange = { input -> avatarTopMargin = input.filter { it.isDigit() } },
                title = stringResource(R.string.center_profile_avatar_top_margin),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = avatarSize,
                onValueChange = { input -> avatarSize = input.filter { it.isDigit() } },
                title = stringResource(R.string.center_profile_avatar_size),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = nameTopMargin,
                onValueChange = { input -> nameTopMargin = input.filter { it.isDigit() } },
                title = stringResource(R.string.center_profile_name_top_margin),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = aliasTopMargin,
                onValueChange = { input -> aliasTopMargin = input.filter { it.isDigit() } },
                title = stringResource(R.string.center_profile_alias_top_margin),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = signatureTopMargin,
                onValueChange = { input -> signatureTopMargin = input.filter { it.isDigit() } },
                title = stringResource(R.string.center_profile_signature_top_margin),
            )
        }
        Group(title = stringResource(R.string.center_profile_colors)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = lightBg,
                onValueChange = { lightBg = it },
                title = stringResource(R.string.center_profile_light_bg),
            )
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = darkBg,
                onValueChange = { darkBg = it },
                title = stringResource(R.string.center_profile_dark_bg),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CouiHideMeSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
    onClosed: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var hideMoments by remember { mutableStateOf(false) }
    var hideFinder by remember { mutableStateOf(false) }
    var hideCards by remember { mutableStateOf(false) }
    var hideEmoji by remember { mutableStateOf(false) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            hideMoments = prefs.getBoolean(Prefs.HIDE_ME_MOMENTS, false)
            hideFinder = prefs.getBoolean(Prefs.HIDE_ME_FINDER, false)
            hideCards = prefs.getBoolean(Prefs.HIDE_ME_CARDS, false)
            hideEmoji = prefs.getBoolean(Prefs.HIDE_ME_EMOJI, false)
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(text = stringResource(R.string.hide_me_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = {
                visible.value = false
                onClosed()
            },
        ),
        onDismissRequest = {
            visible.value = false
            onClosed()
        },
    ) {
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.hide_me_moments),
                icon = CouiIcons.Filled.Photo,
                checked = hideMoments,
                onCheckedChange = {
                    hideMoments = it
                    val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_MOMENTS, it)
                    if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                    editor.apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.hide_me_works),
                summary = stringResource(R.string.hide_me_works_summary),
                icon = CouiIcons.Filled.Album,
                checked = hideFinder,
                onCheckedChange = {
                    hideFinder = it
                    val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_FINDER, it)
                    if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                    editor.apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.hide_me_cards),
                summary = stringResource(R.string.hide_me_cards_summary),
                icon = CouiIcons.Filled.Wallet,
                checked = hideCards,
                onCheckedChange = {
                    hideCards = it
                    val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_CARDS, it)
                    if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                    editor.apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.hide_me_stickers),
                icon = CouiIcons.Filled.Favorite,
                checked = hideEmoji,
                onCheckedChange = {
                    hideEmoji = it
                    val editor = prefs.edit().putBoolean(Prefs.HIDE_ME_EMOJI, it)
                    if (it) editor.putBoolean(Prefs.HIDE_ME_TAB_ENABLED, true)
                    editor.apply()
                },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CouiChatPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    val chat = remember { chatFeatures() }
    val states = remember(chat, prefs) {
        mutableStateMapOf<String, Boolean>().apply {
            chat.forEach { spec ->
                put(spec.key, prefs.getBoolean(spec.key, spec.default))
            }
        }
    }
    fun setFeature(spec: FeatureSpec, checked: Boolean) {
        states[spec.key] = checked
        prefs.edit().putBoolean(spec.key, checked).apply()
    }
    val sheetVisible = remember { mutableStateOf(false) }
    val swipeSheetVisible = remember { mutableStateOf(false) }
    val redirectSheetVisible = remember { mutableStateOf(false) }
    val messageBlockSheet = remember { mutableStateOf(false) }
    val chatLayoutSheet = remember { mutableStateOf(false) }
    CouiSubPageScaffold(
        title = stringResource(R.string.section_chat),
        onBack = onBack,
    ) {
        item {
            Group {
                chat.forEachIndexed { index, spec ->
                    val checked = states[spec.key] ?: spec.default
                    if (spec.key == Prefs.MESSAGE_TIME_ENABLED) {
                        Item(
                            icon = {
                                Icon(
                                    modifier = Modifier.size(CouiPageDefaults.iconSize),
                                    imageVector = couiFeatureIcon(spec.titleRes),
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            },
                            title = {
                                CouiText(
                                    text = stringResource(spec.titleRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            },
                            summary = {
                                CouiText(
                                    text = stringResource(R.string.message_time_row_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    modifier = Modifier.padding(start = 16.dp),
                                    checked = checked,
                                    onCheckedChange = { setFeature(spec, it) },
                                    dark = CouiTheme.isDark,
                                )
                            },
                            onClick = { sheetVisible.value = true },
                        )
                    } else if (spec.key == Prefs.SWIPE_OPS_ENABLED) {
                        Item(
                            icon = {
                                Icon(
                                    modifier = Modifier.size(CouiPageDefaults.iconSize),
                                    imageVector = couiFeatureIcon(spec.titleRes),
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            },
                            title = {
                                CouiText(
                                    text = stringResource(spec.titleRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            },
                            summary = {
                                CouiText(
                                    text = stringResource(R.string.swipe_ops_row_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    modifier = Modifier.padding(start = 16.dp),
                                    checked = checked,
                                    onCheckedChange = { setFeature(spec, it) },
                                    dark = CouiTheme.isDark,
                                )
                            },
                            onClick = { swipeSheetVisible.value = true },
                        )
                    } else if (spec.key == Prefs.REDIRECT_DOWNLOAD_PATH_ENABLED) {
                        Item(
                            icon = {
                                Icon(
                                    modifier = Modifier.size(CouiPageDefaults.iconSize),
                                    imageVector = couiFeatureIcon(spec.titleRes),
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            },
                            title = {
                                CouiText(
                                    text = stringResource(spec.titleRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            },
                            summary = {
                                CouiText(
                                    text = stringResource(R.string.redirect_download_path_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    modifier = Modifier.padding(start = 16.dp),
                                    checked = checked,
                                    onCheckedChange = { setFeature(spec, it) },
                                    dark = CouiTheme.isDark,
                                )
                            },
                            onClick = { redirectSheetVisible.value = true },
                        )
                    } else if (spec.key == Prefs.MESSAGE_BLOCK_ENABLED) {
                        Item(
                            icon = {
                                Icon(
                                    modifier = Modifier.size(CouiPageDefaults.iconSize),
                                    imageVector = couiFeatureIcon(spec.titleRes),
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            },
                            title = {
                                CouiText(
                                    text = stringResource(spec.titleRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.title,
                                )
                            },
                            summary = {
                                CouiText(
                                    text = stringResource(R.string.message_block_summary),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.summary,
                                )
                            },
                            trailing = {
                                Switch(
                                    modifier = Modifier.padding(start = 16.dp),
                                    checked = checked,
                                    onCheckedChange = { setFeature(spec, it) },
                                    dark = CouiTheme.isDark,
                                )
                            },
                            onClick = { messageBlockSheet.value = true },
                        )
                    } else {
                        CouiFeatureSwitchRow(
                            spec = spec,
                            checked = checked,
                            onCheckedChange = { setFeature(spec, it) },
                        )
                    }
                    if (index != chat.lastIndex) Divider()
                }
            }
        }
        item {
            Group {
                Item(
                    icon = {
                        Icon(modifier = Modifier.size(CouiPageDefaults.iconSize), imageVector = CouiIcons.Filled.Grid, contentDescription = null, tint = colors.accent)
                    },
                    title = { CouiText(text = stringResource(R.string.chat_layout_title), kind = CouiTextKind.ItemTitle, color = colors.title) },
                    summary = { CouiText(text = stringResource(R.string.chat_layout_desc), kind = CouiTextKind.ItemSummary, color = colors.summary) },
                    trailing = { CouiChevron() },
                    onClick = { chatLayoutSheet.value = true },
                )
            }
        }
    }
    CouiMessageTimeSheet(visible = sheetVisible)
    CouiSwipeOpsSheet(visible = swipeSheetVisible)
    CouiRedirectDownloadSheet(visible = redirectSheetVisible)
    CouiMessageBlockSheet(visible = messageBlockSheet)
    CouiChatLayoutSheet(visible = chatLayoutSheet)
}

@Composable
private fun CouiChatLayoutSheet(visible: androidx.compose.runtime.MutableState<Boolean>) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    var topMargin by remember(visible.value) { mutableStateOf(prefs.getFloat(Prefs.CHAT_TOP_BAR_SIDE_MARGIN_DP, 8f)) }
    var bottomMargin by remember(visible.value) { mutableStateOf(prefs.getFloat(Prefs.CHAT_BOTTOM_BAR_SIDE_MARGIN_DP, 8f)) }
    BottomSheet(
        visible = visible,
        titleContent = { CouiText(text = stringResource(R.string.chat_layout_title), kind = CouiTextKind.SheetTitle) },
        trailingButton = CouiSheetButton(label = stringResource(R.string.dialog_done), onClick = { visible.value = false }),
        onDismissRequest = { visible.value = false },
    ) {
        Group {
            CouiGlassSlider(
                label = stringResource(R.string.chat_top_bar_side_margin),
                summary = stringResource(R.string.chat_layout_desc),
                value = topMargin,
                valueText = "${topMargin.toInt()} dp",
                range = 0f..24f,
            ) {
                topMargin = it
                prefs.edit().putFloat(Prefs.CHAT_TOP_BAR_SIDE_MARGIN_DP, it).apply()
            }
            Divider()
            CouiGlassSlider(
                label = stringResource(R.string.chat_bottom_bar_side_margin),
                summary = stringResource(R.string.chat_layout_desc),
                value = bottomMargin,
                valueText = "${bottomMargin.toInt()} dp",
                range = 0f..24f,
            ) {
                bottomMargin = it
                prefs.edit().putFloat(Prefs.CHAT_BOTTOM_BAR_SIDE_MARGIN_DP, it).apply()
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CouiMessageBlockSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var contacts by remember { mutableStateOf<List<AvatarContact>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var requestNonce by remember { mutableIntStateOf(0) }

    fun persist(next: Set<String>) {
        selected = next
        prefs.edit().putStringSet(Prefs.MESSAGE_BLOCK_TALKERS, next).apply()
    }

    DisposableEffect(visible.value, requestNonce) {
        if (!visible.value) return@DisposableEffect onDispose {}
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
                .putExtra(Core.EXTRA_REQUEST_ID, requestId)
                .putExtra(Core.EXTRA_CONTACTS_INCLUDE_GROUPS, true),
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(visible.value) {
        if (visible.value) {
            selected = prefs.getStringSet(Prefs.MESSAGE_BLOCK_TALKERS, emptySet())?.toSet() ?: emptySet()
            query = ""
            requestNonce++
        }
    }

    val filtered = remember(query, contacts) {
        if (query.isBlank()) contacts
        else contacts.filter {
            it.display.contains(query, ignoreCase = true) || it.username.contains(query, ignoreCase = true)
        }
    }

    BottomSheet(
        visible = visible,
        sheetHeight = 640.dp,
        scrollableContent = false,
        titleContent = {
            CouiText(text = stringResource(R.string.message_block_selector_title), kind = CouiTextKind.SheetTitle)
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.dialog_done),
            onClick = { visible.value = false },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Group {
                CouiTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.avatar_search),
                    leading = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = CouiPageDefaults.horizontalMargin)
                    .clip(CouiPageDefaults.shape)
                    .background(colors.card),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    overscrollEffect = rememberCouiOverscrollEffect(),
                ) {
                    if (filtered.isEmpty()) {
                        item(key = "no-contacts") {
                            Item(
                                title = {
                                    CouiText(
                                        text = stringResource(R.string.avatar_no_contacts),
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                            )
                        }
                    } else {
                        items(filtered, key = { it.username }) { contact ->
                            val checked = contact.username in selected
                            Item(
                                title = {
                                    CouiText(
                                        text = contact.display,
                                        kind = CouiTextKind.ItemTitle,
                                        color = colors.title,
                                    )
                                },
                                summary = {
                                    CouiText(
                                        text = contact.username,
                                        kind = CouiTextKind.ItemSummary,
                                        color = colors.summary,
                                    )
                                },
                                trailing = {
                                    Switch(
                                        modifier = Modifier.padding(start = 16.dp),
                                        checked = checked,
                                        onCheckedChange = { next ->
                                            persist(if (next) selected + contact.username else selected - contact.username)
                                        },
                                        dark = CouiTheme.isDark,
                                    )
                                },
                                onClick = {
                                    persist(if (checked) selected - contact.username else selected + contact.username)
                                },
                            )
                            Divider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CouiRedirectDownloadSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var pathInput by remember { mutableStateOf("") }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            val stored = prefs.getString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, null).orEmpty()
            pathInput = if (stored.isBlank()) DownloadRedirectConfig.defaultDir() else stored
        }
    }
    val normalized = DownloadRedirectConfig.normalize(pathInput)
    val dir = File(normalized)
    val statusRes = when {
        dir.isDirectory -> R.string.redirect_download_path_exists
        dir.exists() -> R.string.redirect_download_path_not_directory
        else -> R.string.redirect_download_path_will_create
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.feature_redirect_download_path),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                val saveDir = DownloadRedirectConfig.normalize(pathInput)
                prefs.edit()
                    .putString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, saveDir)
                    .apply()
                runCatching { File(saveDir).mkdirs() }
                Toast.makeText(context, R.string.redirect_download_path_saved, Toast.LENGTH_SHORT).show()
                visible.value = false
            },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        Group {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = pathInput,
                onValueChange = { pathInput = it },
                title = stringResource(R.string.redirect_download_path_save_directory),
            )
            Divider()
            Item(
                title = {
                    CouiText(
                        text = stringResource(R.string.redirect_download_path_actual, normalized),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            )
            Divider()
            Item(
                title = {
                    CouiText(
                        text = stringResource(statusRes),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            )
            Divider()
            Item(
                title = {
                    CouiText(
                        text = stringResource(
                            R.string.redirect_download_path_default_hint,
                            DownloadRedirectConfig.defaultDir(),
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CouiButton(
                onClick = {
                    val def = DownloadRedirectConfig.defaultDir()
                    pathInput = def
                    prefs.edit()
                        .putString(Prefs.REDIRECT_DOWNLOAD_PATH_SAVE_DIR, def)
                        .apply()
                    runCatching { File(def).mkdirs() }
                    Toast.makeText(
                        context,
                        R.string.redirect_download_path_restored,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                style = CouiButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
            ) {
                CouiText(
                    text = stringResource(R.string.redirect_download_path_restore_default),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
            CouiButton(
                onClick = { visible.value = false },
                style = CouiButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
            ) {
                CouiText(
                    text = stringResource(R.string.message_time_cancel),
                    kind = CouiTextKind.ItemTitle,
                    color = colors.title,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CouiSwipeOpsSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var repeat by remember { mutableStateOf(true) }
    var sticker by remember { mutableStateOf(true) }
    var image by remember { mutableStateOf(true) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            repeat = prefs.getBoolean(Prefs.SWIPE_OPS_REPEAT, true)
            sticker = prefs.getBoolean(Prefs.SWIPE_OPS_STICKER, true)
            image = prefs.getBoolean(Prefs.SWIPE_OPS_IMAGE, true)
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.feature_swipe_ops),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.swipe_ops_close),
            onClick = { visible.value = false },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        CouiText(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            text = stringResource(R.string.swipe_ops_usage),
            kind = CouiTextKind.ItemSummary,
            color = colors.summary,
        )
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.swipe_ops_repeat),
                icon = CouiIcons.Filled.Send,
                checked = repeat,
                onCheckedChange = {
                    repeat = it
                    prefs.edit().putBoolean(Prefs.SWIPE_OPS_REPEAT, it).apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.swipe_ops_sticker),
                icon = CouiIcons.Filled.GridSliders,
                checked = sticker,
                onCheckedChange = {
                    sticker = it
                    prefs.edit().putBoolean(Prefs.SWIPE_OPS_STICKER, it).apply()
                },
            )
            Divider()
            CouiSwitchRow(
                title = stringResource(R.string.swipe_ops_image),
                icon = CouiIcons.Filled.ListFilter,
                checked = image,
                onCheckedChange = {
                    image = it
                    prefs.edit().putBoolean(Prefs.SWIPE_OPS_IMAGE, it).apply()
                },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CouiMessageTimeSheet(
    visible: androidx.compose.runtime.MutableState<Boolean>,
) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    var expanded by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf(Prefs.DEFAULT_MESSAGE_TIME_TEMPLATE) }
    var format by remember { mutableStateOf(Prefs.DEFAULT_MESSAGE_TIME_FORMAT) }
    var sizeText by remember { mutableStateOf(Prefs.DEFAULT_MESSAGE_TIME_SIZE.toString()) }
    var colorLight by remember { mutableStateOf(Prefs.DEFAULT_MESSAGE_TIME_COLOR) }
    var colorDark by remember { mutableStateOf(Prefs.DEFAULT_MESSAGE_TIME_COLOR) }
    var centered by remember { mutableStateOf(false) }
    LaunchedEffect(visible.value) {
        if (visible.value) {
            expanded = false
            val stored = prefs.getString(Prefs.MESSAGE_TIME_TEMPLATE, null)
            template = if (stored == null || stored == Prefs.LEGACY_MESSAGE_TIME_TEMPLATE) {
                Prefs.DEFAULT_MESSAGE_TIME_TEMPLATE
            } else {
                stored
            }
            format = prefs.getString(Prefs.MESSAGE_TIME_FORMAT, Prefs.DEFAULT_MESSAGE_TIME_FORMAT)
                ?: Prefs.DEFAULT_MESSAGE_TIME_FORMAT
            sizeText = prefs.getInt(Prefs.MESSAGE_TIME_SIZE, Prefs.DEFAULT_MESSAGE_TIME_SIZE).toString()
            colorLight = prefs.getString(Prefs.MESSAGE_TIME_COLOR_LIGHT, Prefs.DEFAULT_MESSAGE_TIME_COLOR)
                ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR
            colorDark = prefs.getString(Prefs.MESSAGE_TIME_COLOR_DARK, Prefs.DEFAULT_MESSAGE_TIME_COLOR)
                ?: Prefs.DEFAULT_MESSAGE_TIME_COLOR
            centered = prefs.getBoolean(Prefs.MESSAGE_TIME_CENTERED, false)
        }
    }
    BottomSheet(
        visible = visible,
        titleContent = {
            CouiText(
                text = stringResource(R.string.message_time_title),
                kind = CouiTextKind.SheetTitle,
            )
        },
        trailingButton = CouiSheetButton(
            label = stringResource(R.string.message_time_save),
            onClick = {
                val size = sizeText.toIntOrNull()
                if (size == null || size <= 0) {
                    Toast.makeText(
                        context,
                        R.string.message_time_invalid_number,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@CouiSheetButton
                }
                prefs.edit()
                    .putString(Prefs.MESSAGE_TIME_TEMPLATE, template)
                    .putString(Prefs.MESSAGE_TIME_FORMAT, format)
                    .putInt(Prefs.MESSAGE_TIME_SIZE, size)
                    .putString(Prefs.MESSAGE_TIME_COLOR_LIGHT, colorLight)
                    .putString(Prefs.MESSAGE_TIME_COLOR_DARK, colorDark)
                    .putBoolean(Prefs.MESSAGE_TIME_CENTERED, centered)
                    .apply()
                visible.value = false
            },
        ),
        onDismissRequest = { visible.value = false },
    ) {
        Group {
            Item(
                icon = {
                    Icon(
                        modifier = Modifier.size(CouiPageDefaults.iconSize),
                        imageVector = CouiIcons.Filled.GridSliders,
                        contentDescription = null,
                        tint = colors.accent,
                    )
                },
                title = {
                    CouiText(
                        text = stringResource(R.string.message_time_expand_settings),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.accent,
                    )
                },
                trailing = { CouiChevron() },
                onClick = { expanded = !expanded },
            )
            if (expanded) {
                Divider()
                Column(modifier = Modifier.fillMaxWidth()) {
                    CouiTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        value = template,
                        onValueChange = { template = it },
                    )
                    Spacer(Modifier.height(4.dp))
                    CouiText(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        text = stringResource(R.string.message_time_placeholders),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MESSAGE_TIME_PLACEHOLDERS.forEach { (labelRes, token) ->
                            Box(
                                modifier = Modifier
                                    .clip(CouiShape(14.dp, 2f))
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .clickable { template += token }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                CouiText(
                                    text = stringResource(labelRes),
                                    kind = CouiTextKind.ItemTitle,
                                    color = colors.accent,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        Group(title = stringResource(R.string.message_time_format)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = format,
                onValueChange = { format = it },
            )
        }
        Group(title = stringResource(R.string.message_time_size)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = sizeText,
                onValueChange = { input -> sizeText = input.filter { it.isDigit() } },
            )
        }
        Group(title = stringResource(R.string.message_time_color_light)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = colorLight,
                onValueChange = { colorLight = it },
                placeholder = stringResource(R.string.message_time_color_hint),
            )
        }
        Group(title = stringResource(R.string.message_time_color_dark)) {
            CouiTextField(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                value = colorDark,
                onValueChange = { colorDark = it },
                placeholder = stringResource(R.string.message_time_color_hint),
            )
        }
        Group {
            CouiSwitchRow(
                title = stringResource(R.string.message_time_centered),
                summary = stringResource(R.string.message_time_centered_summary),
                icon = CouiIcons.Filled.GridSliders,
                checked = centered,
                onCheckedChange = { centered = it },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun CouiSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val listState = rememberLazyListState()
    val overscroll = rememberCouiOverscrollEffect()
    val imeInsets = rememberCouiImeInsets()
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(imeInsets),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CouiText(
                            text = title,
                            kind = CouiTextKind.TopBar,
                            color = colors.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = { CouiBackButton(onBack = onBack) },
                actions = { Spacer(Modifier.width(48.dp)) },
                dark = dark,
                colors = CouiTopAppBarDefaults.colors(titleColor = colors.title, dark = dark),
            )
        },
        bottomBar = bottomBar,
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(bottom = 24.dp),
            overscrollEffect = overscroll,
            content = content,
        )
    }
}

@Composable
private fun CouiBackButton(onBack: () -> Unit) {
    val dark = CouiTheme.isDark
    if (Build.VERSION.SDK_INT >= 34) {
        TopAppBarButton(
            onClick = onBack,
            style = CouiTopAppBarButtonDefaults.style(dark),
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = CouiIcons.Filled.Back,
                contentDescription = stringResource(R.string.action_back),
            )
        }
    } else {
        val source = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CouiShape(24.dp, 2f))
                .couiButtonFeedback(dark, source, true)
                .clickable(source, indication = null, role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = CouiIcons.Filled.Back,
                contentDescription = stringResource(R.string.action_back),
            )
        }
    }
}

@Composable
private fun CouiUpdateSettingsPage(
    onBack: () -> Unit,
    onOpenAboutStay: () -> Unit,
) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    var hidden by remember { mutableStateOf(LauncherIcon.isHidden(context)) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val versionName = UpdateCenter.currentVersionName(context)
    CouiSubPageScaffold(
        title = stringResource(R.string.update_settings_title),
        onBack = onBack,
    ) {
        item {
            Group {
                CouiSwitchRow(
                    title = stringResource(R.string.hide_icon_title),
                    summary = when {
                        busy -> stringResource(R.string.hide_icon_busy_summary)
                        failed -> stringResource(R.string.hide_icon_failed_summary)
                        hidden -> stringResource(R.string.hide_icon_hidden_summary)
                        else -> stringResource(R.string.hide_icon_summary)
                    },
                    icon = CouiIcons.Filled.SquareEyeClosed,
                    checked = hidden,
                    loading = busy,
                    loadingDescription = stringResource(R.string.hide_icon_busy_summary),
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
                )
                Divider()
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.Info,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.about_stay_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    trailing = {
                        Row(
                            modifier = Modifier.padding(start = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CouiText(
                                text = stringResource(R.string.about_stay_version_format, versionName),
                                kind = CouiTextKind.ItemValue,
                                color = colors.summary,
                            )
                            CouiChevron()
                        }
                    },
                    onClick = onOpenAboutStay,
                )
            }
        }
    }
}

@Composable
private fun CouiAboutStayPage(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    val versionName = UpdateCenter.currentVersionName(context)
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = rememberCouiDialogMaterial()
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("") }
    var updateUrl by remember { mutableStateOf<String?>(null) }
    val checkUpdate: () -> Unit = {
        if (!UpdateCenter.checking) {
            updateMessage = context.getString(R.string.update_checking)
            updateUrl = null
            showUpdateDialog = true
            UpdateCenter.checkManual(context) { result ->
                updateMessage = when (result) {
                    UpdateCheckResult.UPDATE_FOUND -> context.getString(
                        R.string.update_found_message,
                        UpdateCenter.latestRelease?.tag.orEmpty(),
                    )
                    UpdateCheckResult.UP_TO_DATE -> context.getString(R.string.update_latest)
                    UpdateCheckResult.FAILED -> context.getString(R.string.update_failed)
                }
                updateUrl = if (result == UpdateCheckResult.UPDATE_FOUND) {
                    val release = UpdateCenter.latestRelease
                    release?.htmlUrl?.takeIf { it.isNotBlank() }
                        ?: "https://github.com/diyiqiuye/Stay/releases/tag/${release?.tag.orEmpty()}"
                } else {
                    null
                }
            }
        }
    }
    CouiSubPageScaffold(
        title = stringResource(R.string.about_stay_title),
        onBack = onBack,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CouiFooterLine(text = stringResource(R.string.about_stay_tagline))
                Spacer(Modifier.height(8.dp))
                CouiFooterLine(text = stringResource(R.string.about_stay_license))
                Spacer(Modifier.height(8.dp))
                CouiFooterLine(text = stringResource(R.string.about_stay_disclaimer))
                Spacer(Modifier.height(8.dp))
                CouiFooterLine(text = stringResource(R.string.about_stay_copyright))
                Spacer(Modifier.height(8.dp))
                CouiFooterLine(text = stringResource(R.string.about_stay_affiliation))
            }
        },
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CouiShape(22.dp, 2f))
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
                CouiText(
                    text = stringResource(R.string.app_name),
                    kind = CouiTextKind.SheetTitle,
                    color = colors.title,
                )
                Spacer(Modifier.height(2.dp))
                CouiText(
                    text = stringResource(R.string.about_stay_version_format, versionName),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.summary,
                )
            }
        }
        item {
            Group {
                CouiAboutRow(
                    title = stringResource(R.string.update_history_title),
                    icon = CouiIcons.Filled.BookOpen,
                    onClick = onOpenHistory,
                )
                Divider()
                CouiAboutRow(
                    title = stringResource(R.string.about_stay_version_update),
                    icon = CouiIcons.Filled.Transfer,
                    onClick = checkUpdate,
                )
                Divider()
                CouiAboutRow(
                    title = stringResource(R.string.about_stay_join_group),
                    icon = CouiIcons.Filled.Users,
                    onClick = { UrlOpener.open(context, "https://t.me/QiuYestay") },
                )
                Divider()
                CouiAboutRow(
                    title = stringResource(R.string.about_stay_project_title),
                    icon = CouiIcons.Filled.CloudLink,
                    value = stringResource(R.string.about_stay_project_summary),
                    onClick = { UrlOpener.open(context, "https://github.com/diyiqiuye/Stay") },
                )
            }
        }
    }

    Dialog(
        visible = showUpdateDialog,
        onDismissRequest = { showUpdateDialog = false },
        title = stringResource(R.string.update_dialog_title),
        message = updateMessage,
        confirmAction = if (updateUrl != null) {
            CouiDialogAction(
                text = stringResource(R.string.update_dialog_update),
                onClick = {
                    val url = updateUrl
                    showUpdateDialog = false
                    if (url != null) UrlOpener.open(context, url)
                },
                style = CouiButtonStyle.Primary,
            )
        } else {
            CouiDialogAction(
                text = stringResource(R.string.update_dialog_close),
                onClick = { showUpdateDialog = false },
            )
        },
        dismissAction = if (updateUrl != null) {
            CouiDialogAction(
                text = stringResource(R.string.update_dialog_close),
                onClick = { showUpdateDialog = false },
            )
        } else {
            null
        },
        backdrop = windowBackdrop,
        material = dialogMaterial,
    )

}

@Composable
private fun CouiAboutRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    value: String? = null,
) {
    val colors = CouiPageDefaults.themeColors()
    Item(
        icon = {
            Icon(
                modifier = Modifier.size(CouiPageDefaults.iconSize),
                imageVector = icon,
                contentDescription = null,
                tint = colors.accent,
            )
        },
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = colors.title,
            )
        },
        trailing = {
            Row(
                modifier = Modifier.padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!value.isNullOrEmpty()) {
                    CouiText(
                        text = value,
                        kind = CouiTextKind.ItemValue,
                        color = colors.summary,
                    )
                }
                CouiChevron()
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun CouiFooterLine(text: String) {
    val colors = CouiPageDefaults.themeColors()
    CouiText(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        text = text,
        kind = CouiTextKind.GroupFooter,
        color = colors.summary.copy(alpha = 0.65f),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun CouiUpdateHistoryPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = CouiPageDefaults.themeColors()
    LaunchedEffect(Unit) {
        UpdateCenter.refreshHistory(context)
    }
    CouiSubPageScaffold(
        title = stringResource(R.string.update_history_title),
        onBack = onBack,
    ) {
        when {
            UpdateCenter.history.isEmpty() && UpdateCenter.historyLoading -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CouiText(
                        text = stringResource(R.string.update_history_loading),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
            UpdateCenter.history.isEmpty() && UpdateCenter.historyError -> item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CouiButton(
                        onClick = { UpdateCenter.refreshHistory(context) },
                        style = CouiButtonStyle.Secondary,
                    ) {
                        M3Text(stringResource(R.string.update_history_failed))
                    }
                }
            }
            UpdateCenter.history.isEmpty() -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CouiText(
                        text = stringResource(R.string.update_history_empty),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.summary,
                    )
                }
            }
            else -> {
                items(UpdateCenter.history, key = { it.tag }) { release ->
                    Group {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        ) {
                            CouiText(
                                text = release.title,
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                            Spacer(Modifier.height(4.dp))
                            CouiText(
                                text = listOf(
                                    release.tag,
                                    UpdateCenter.formatDate(release.publishedAt),
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                            if (release.body.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                CouiText(
                                    text = release.body.trim(),
                                    kind = CouiTextKind.ItemSummary,
                                    color = colors.title,
                                )
                            }
                        }
                    }
                }
                if (UpdateCenter.historyLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CouiText(
                                text = stringResource(R.string.update_history_loading),
                                kind = CouiTextKind.ItemSummary,
                                color = colors.summary,
                            )
                        }
                    }
                }
            }
        }
    }
}
