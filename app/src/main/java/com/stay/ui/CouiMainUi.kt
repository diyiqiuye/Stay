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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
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
import com.stay.core.Prefs
import com.stay.core.UpdateCenter
import com.stay.core.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

private enum class CouiSubPage {
    MAIN,
    UPDATE_SETTINGS,
    ABOUT_STAY,
    UPDATE_HISTORY,
}

@Composable
internal fun CouiModuleHome(
    moduleStatus: ModuleStatus,
    uiStyle: UiStyle,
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
                        1 -> CouiFeaturesPage(padding)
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
                            text = stringResource(
                                if (status.active) R.string.status_active else R.string.status_inactive,
                            ),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(
                                if (status.active) R.string.status_active_summary
                                else R.string.status_inactive_summary,
                            ),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
            }
        }
        item {
            Image(
                painter = painterResource(R.drawable.home_anime),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .aspectRatio(16f / 9f),
            )
        }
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
                    title = {
                        CouiText(
                            text = stringResource(R.string.label_wechat_version),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.wechatVersion,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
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
                    title = {
                        CouiText(
                            text = stringResource(R.string.label_activation_time),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.activatedAt ?: stringResource(R.string.value_unknown),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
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
                            text = stringResource(R.string.label_module_version),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = status.moduleVersion,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun CouiFeaturesPage(padding: PaddingValues) {
    val context = LocalContext.current
    val prefs = remember(context) { uiModulePreferences(context) }
    val colors = CouiPageDefaults.themeColors()
    val primary = remember { primaryFeatures() }
    val groups = remember { featureGroups() }

    val allFeatures = remember(primary, groups) {
        primary + groups.flatMap { it.features }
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
    val avatarSheet = remember { mutableStateOf(false) }
    CouiPageList(padding) {
        item {
            Group(title = stringResource(R.string.section_primary)) {
                primary.forEachIndexed { index, spec ->
                    CouiFeatureSwitchRow(
                        spec = spec,
                        checked = states[spec.key] ?: spec.default,
                        onCheckedChange = { setFeature(spec, it) },
                    )
                    if (index != primary.lastIndex) Divider()
                }
            }
        }
        item {
            Group(title = stringResource(R.string.section_more_settings)) {
                groups.forEachIndexed { index, group ->
                    Item(
                        icon = {
                            Icon(
                                modifier = Modifier.size(CouiPageDefaults.iconSize),
                                imageVector = couiGroupIcon(group.titleRes),
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        },
                        title = {
                            CouiText(
                                text = stringResource(group.titleRes),
                                kind = CouiTextKind.ItemTitle,
                                color = colors.title,
                            )
                        },
                        trailing = { CouiChevron() },
                        onClick = {
                            if (group.titleRes == R.string.section_beautify) {
                                beautifySheet.value = true
                            } else {
                                activeGroup = group
                                groupSheet.value = true
                            }
                        },
                    )
                    if (index != groups.lastIndex) Divider()
                }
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
                            text = stringResource(R.string.avatar_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { avatarSheet.value = true },
                )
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
                group.features.forEachIndexed { index, spec ->
                    CouiFeatureSwitchRow(
                        spec = spec,
                        checked = states[spec.key] ?: spec.default,
                        onCheckedChange = { setFeature(spec, it) },
                    )
                    if (index != group.features.lastIndex) {
                        Divider()
                    }
                }
            }
        }
    }

    var glassEnabled by remember {
        mutableStateOf(prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false))
    }
    LaunchedEffect(beautifySheet.value) {
        if (beautifySheet.value) {
            glassEnabled = prefs.getBoolean(Prefs.LIQUID_GLASS_ENABLED, false)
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
            CouiSwitchRow(
                title = stringResource(R.string.feature_liquid_glass),
                icon = CouiIcons.Filled.GridSliders,
                checked = glassEnabled,
                onCheckedChange = {
                    glassEnabled = it
                    prefs.edit().putBoolean(Prefs.LIQUID_GLASS_ENABLED, it).apply()
                },
            )
        }
    }

    CouiAvatarSheet(visible = avatarSheet)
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
private fun CouiSwitchRow(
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
private fun CouiChevron() {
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
    R.string.feature_grouping -> CouiIcons.Filled.ListFilter
    R.string.feature_group_unread -> CouiIcons.Filled.Bell
    R.string.feature_group_official -> CouiIcons.Filled.Users
    else -> CouiIcons.Filled.Info
}

@Composable
private fun couiGroupIcon(titleRes: Int): ImageVector = when (titleRes) {
    R.string.section_advanced -> CouiIcons.Filled.ShieldCheck
    R.string.section_moments -> CouiIcons.Filled.Photo
    R.string.section_beautify -> CouiIcons.Filled.GridSliders
    R.string.section_grouping -> CouiIcons.Filled.ListFilter
    R.string.section_other -> CouiIcons.Filled.Grid
    else -> CouiIcons.Filled.Info
}

@Composable
private fun CouiAvatarSheet(visible: androidx.compose.runtime.MutableState<Boolean>) {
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
            onClick = { visible.value = false },
        ),
        onDismissRequest = { visible.value = false },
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
                                        M3Text(stringResource(R.string.avatar_clear))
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
                                M3Text(stringResource(R.string.avatar_retry))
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
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }
    val windowBackdrop = rememberCouiWindowBackdrop()
    val dialogMaterial = rememberCouiDialogMaterial()

    CouiPageList(padding) {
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
                M3Text(
                    text = stringResource(R.string.developer_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.title,
                )
                M3Text(
                    text = stringResource(R.string.developer_role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.summary,
                )
            }
        }
        item {
            Group(title = stringResource(R.string.update_settings_title)) {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Filled.SettingDetail,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.update_settings_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(R.string.update_settings_summary),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = onOpenUpdateSettings,
                )
            }
        }
        item {
            Group(title = stringResource(R.string.section_appearance)) {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.DarkLight,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.theme_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = uiStyle.displayName,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { showThemeDialog = true },
                )
            }
        }
        item {
            Group(title = stringResource(R.string.log_title)) {
                Item(
                    icon = {
                        Icon(
                            modifier = Modifier.size(CouiPageDefaults.iconSize),
                            imageVector = CouiIcons.Outlined.Info,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                    title = {
                        CouiText(
                            text = stringResource(R.string.log_title),
                            kind = CouiTextKind.ItemTitle,
                            color = colors.title,
                        )
                    },
                    summary = {
                        CouiText(
                            text = stringResource(R.string.log_summary),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.summary,
                        )
                    },
                    trailing = { CouiChevron() },
                    onClick = { showLogDialog = true },
                )
            }
        }
    }

    SingleChoiceDialog(
        visible = showThemeDialog,
        title = stringResource(R.string.theme_title),
        items = UiStyle.entries.map { style ->
            CouiSingleChoiceItem(style.storageValue, style.displayName)
        },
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
        visible = showLogDialog,
        onDismissRequest = { showLogDialog = false },
        title = stringResource(R.string.log_title),
        confirmAction = CouiDialogAction(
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
        ),
        dismissAction = CouiDialogAction(stringResource(R.string.dialog_done), { showLogDialog = false }),
        backdrop = windowBackdrop,
        material = dialogMaterial,
    )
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
